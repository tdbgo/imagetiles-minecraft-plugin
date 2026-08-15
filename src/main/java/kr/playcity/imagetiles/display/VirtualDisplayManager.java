package kr.playcity.imagetiles.display;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import kr.playcity.imagetiles.config.PluginSettings;
import kr.playcity.imagetiles.model.ImageRecord;
import kr.playcity.imagetiles.model.PlacementRecord;
import kr.playcity.imagetiles.service.ImageService;
import kr.playcity.imagetiles.storage.PlacementRegistry;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * Materializes nearby placements only in each player's network session.
 * There are no Bukkit entities, chunk records, block entities, or entity ticks.
 */
public final class VirtualDisplayManager implements Listener, Runnable {
    private static final long FAILED_RETRY_DELAY_MILLIS = 5_000L;

    private final JavaPlugin plugin;
    private final PluginSettings settings;
    private final PlacementRegistry placements;
    private final ImageService images;
    private final VirtualFramePacketAdapter packets;
    private final VisibilityHysteresis visibility;
    private final Map<UUID, PlayerViewState> playerStates;
    private BukkitTask task;
    private int ticksUntilRefresh;

    public VirtualDisplayManager(
            JavaPlugin plugin,
            PluginSettings settings,
            PlacementRegistry placements,
            ImageService images,
            VirtualFramePacketAdapter packets
    ) {
        this.plugin = plugin;
        this.settings = settings;
        this.placements = placements;
        this.images = images;
        this.packets = packets;
        this.visibility = new VisibilityHysteresis(settings.getShowDistance(), settings.getHideDistance());
        this.playerStates = new HashMap<UUID, PlayerViewState>();
        this.ticksUntilRefresh = 0;
    }

    public void start() {
        if (task != null) {
            return;
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        task = Bukkit.getScheduler().runTaskTimer(
                plugin,
                this,
                1L,
                1L
        );
        if (!packets.supportsInvisibleFrames()) {
            plugin.getLogger().warning(
                    "Minecraft versions before 1.16 cannot hide the client-side item-frame border; "
                            + "placements are still virtual and are never added to the server world"
            );
        }
        if (!packets.supportsHorizontalFrames()) {
            plugin.getLogger().warning(
                    "Minecraft versions before 1.13 cannot display floor or ceiling placements; "
                            + "they remain stored and become visible after upgrading"
            );
        }
    }

    public void shutdown() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        HandlerList.unregisterAll(this);
        for (Player player : Bukkit.getOnlinePlayers()) {
            destroyAll(player);
        }
        playerStates.clear();
    }

    @Override
    public void run() {
        boolean refreshVisibility = ticksUntilRefresh <= 0;
        if (refreshVisibility) {
            ticksUntilRefresh = settings.getRefreshIntervalTicks() - 1;
        } else {
            ticksUntilRefresh--;
        }
        if (!refreshVisibility && !hasPendingPixels()) {
            return;
        }

        Set<UUID> online = refreshVisibility ? new HashSet<UUID>() : null;
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (refreshVisibility) {
                online.add(player.getUniqueId());
                update(player);
            }
            drainPixels(player, now);
        }
        if (refreshVisibility) {
            Iterator<UUID> states = playerStates.keySet().iterator();
            while (states.hasNext()) {
                if (!online.contains(states.next())) {
                    states.remove();
                }
            }
        }
    }

    private boolean hasPendingPixels() {
        for (PlayerViewState state : playerStates.values()) {
            if (state.pixelSession.pendingCount() > 0) {
                return true;
            }
        }
        return false;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        update(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        playerStates.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        forget(event.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        forget(event.getPlayer());
    }

    private void update(Player player) {
        PlayerViewState state = playerStates.get(player.getUniqueId());
        if (state == null) {
            state = new PlayerViewState();
            playerStates.put(player.getUniqueId(), state);
        }
        Location location = player.getLocation();
        UUID worldId = player.getWorld().getUID();

        Iterator<Map.Entry<UUID, VisiblePlacement>> visible = state.visible.entrySet().iterator();
        while (visible.hasNext()) {
            Map.Entry<UUID, VisiblePlacement> shown = visible.next();
            PlacementRecord placement = placements.get(shown.getKey());
            ImageRecord image = placement == null ? null : images.getRegistry().get(placement.getImageKey());
            if (placement == null
                    || image == null
                    || !images.isReady(image)
                    || !placement.getWorldId().equals(worldId)
                    || !visibility.shouldBeVisible(true, distanceSquared(location, placement, image))) {
                destroySafely(player, shown.getValue().entityIds);
                visible.remove();
                state.pixelSession.release(shown.getValue().mapIds);
            }
        }

        double searchRadius = settings.getShowDistance() + settings.getMaxColumns();
        List<PlacementRecord> candidates = placements.nearby(
                worldId,
                location.getX(),
                location.getZ(),
                searchRadius
        );
        long now = System.currentTimeMillis();
        for (PlacementRecord placement : candidates) {
            if (state.visible.containsKey(placement.getId())) {
                continue;
            }
            if (placement.getFacing().isHorizontal() && !packets.supportsHorizontalFrames()) {
                continue;
            }
            Long retryAfter = state.retryAfter.get(placement.getId());
            if (retryAfter != null && retryAfter.longValue() > now) {
                continue;
            }
            ImageRecord image = images.getRegistry().get(placement.getImageKey());
            if (image == null
                    || !images.isReady(image)
                    || !visibility.shouldBeVisible(false, distanceSquared(location, placement, image))) {
                continue;
            }
            show(player, state, placement, image, now);
        }
    }

    private void show(
            Player player,
            PlayerViewState state,
            PlacementRecord placement,
            ImageRecord image,
            long now
    ) {
        List<byte[]> tiles = images.getTiles(image);
        if (tiles.size() != image.getMapIds().size()) {
            return;
        }
        int[] entityIds = new int[tiles.size()];
        int created = 0;
        try {
            int columns = image.getGrid().getColumns();
            for (int index = 0; index < tiles.size(); index++) {
                int column = index % columns;
                int row = index / columns;
                int mapId = image.getMapIds().get(index).intValue();
                entityIds[index] = packets.spawn(
                        player,
                        mapId,
                        placement.tileX(image.getGrid(), column, row),
                        placement.tileY(image.getGrid(), row),
                        placement.tileZ(image.getGrid(), column, row),
                        placement.getFacing(),
                        placement.getRotation()
                );
                created++;
            }
            state.pixelSession.retain(image.getMapIds(), tiles);
            state.visible.put(placement.getId(), new VisiblePlacement(entityIds, image.getMapIds()));
            state.retryAfter.remove(placement.getId());
        } catch (RuntimeException exception) {
            if (created > 0) {
                int[] partial = new int[created];
                System.arraycopy(entityIds, 0, partial, 0, created);
                destroySafely(player, partial);
            }
            state.retryAfter.put(placement.getId(), Long.valueOf(now + FAILED_RETRY_DELAY_MILLIS));
            plugin.getLogger().log(
                    Level.WARNING,
                    "Unable to show virtual image placement " + placement.getId() + " to " + player.getName(),
                    exception
            );
        }
    }

    private void drainPixels(final Player player, long now) {
        final PlayerViewState state = playerStates.get(player.getUniqueId());
        if (state == null
                || state.pixelSession.pendingCount() == 0
                || state.pixelRetryAfter > now) {
            return;
        }
        try {
            state.pixelSession.drain(
                    settings.getMapPacketsPerTick(),
                    new MapPixelQueue.Sender() {
                        @Override
                        public void send(int mapId, byte[] pixels) {
                            packets.sendPixels(player, mapId, pixels);
                        }
                    }
            );
            state.pixelRetryAfter = 0L;
        } catch (RuntimeException exception) {
            state.pixelRetryAfter = now + FAILED_RETRY_DELAY_MILLIS;
            plugin.getLogger().log(
                    Level.WARNING,
                    "Unable to send queued virtual map pixels to " + player.getName(),
                    exception
            );
        }
    }

    private void forget(Player player) {
        PlayerViewState state = playerStates.remove(player.getUniqueId());
        if (state != null) {
            state.visible.clear();
            state.pixelSession.reset();
            state.retryAfter.clear();
        }
    }

    private void destroyAll(Player player) {
        PlayerViewState state = playerStates.remove(player.getUniqueId());
        if (state == null) {
            return;
        }
        Collection<VisiblePlacement> visible = new ArrayList<VisiblePlacement>(state.visible.values());
        for (VisiblePlacement placement : visible) {
            destroySafely(player, placement.entityIds);
        }
    }

    private void destroySafely(Player player, int[] entityIds) {
        try {
            packets.destroy(player, entityIds);
        } catch (RuntimeException exception) {
            plugin.getLogger().log(Level.FINE, "Unable to destroy virtual image entities", exception);
        }
    }

    private static double distanceSquared(
            Location location,
            PlacementRecord placement,
            ImageRecord image
    ) {
        double x = location.getX() - placement.centerX(image.getGrid());
        double y = location.getY() - placement.centerY(image.getGrid());
        double z = location.getZ() - placement.centerZ(image.getGrid());
        return x * x + y * y + z * z;
    }

    private static final class PlayerViewState {
        private final Map<UUID, VisiblePlacement> visible = new HashMap<UUID, VisiblePlacement>();
        private final MapPixelSession pixelSession = new MapPixelSession();
        private final Map<UUID, Long> retryAfter = new HashMap<UUID, Long>();
        private long pixelRetryAfter;
    }

    private static final class VisiblePlacement {
        private final int[] entityIds;
        private final List<Integer> mapIds;

        private VisiblePlacement(int[] entityIds, List<Integer> mapIds) {
            this.entityIds = entityIds;
            this.mapIds = mapIds;
        }
    }
}
