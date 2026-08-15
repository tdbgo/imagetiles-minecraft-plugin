package kr.playcity.imagetiles.display;

import com.bergerkiller.bukkit.common.Common;
import com.bergerkiller.bukkit.common.inventory.CommonItemStack;
import com.bergerkiller.bukkit.common.utils.EntityUtil;
import com.bergerkiller.bukkit.common.utils.PacketUtil;
import com.bergerkiller.bukkit.common.wrappers.DataWatcher;
import com.bergerkiller.generated.net.minecraft.network.protocol.game.ClientboundAddEntityPacketHandle;
import com.bergerkiller.generated.net.minecraft.network.protocol.game.ClientboundMapItemDataPacketHandle;
import com.bergerkiller.generated.net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacketHandle;
import com.bergerkiller.generated.net.minecraft.network.protocol.game.ClientboundSetEntityDataPacketHandle;
import com.bergerkiller.generated.net.minecraft.world.entity.EntityHandle;
import com.bergerkiller.generated.net.minecraft.world.entity.decoration.ItemFrameHandle;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.UUID;
import kr.playcity.imagetiles.model.DisplayFacing;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Sends item-frame-shaped display packets without adding an entity to a world. */
public final class VirtualFramePacketAdapter {
    private static final int MAP_PIXELS = 128 * 128;

    private final boolean legacyDirection;
    private final boolean invisibleFramesSupported;
    private final Material mapMaterial;
    private final DataWatcher.Key<Integer> rotationKey;

    public VirtualFramePacketAdapter() {
        this.legacyDirection = Common.evaluateMCVersion("<", "1.13");
        this.invisibleFramesSupported = Common.evaluateMCVersion(">=", "1.16");
        this.rotationKey = findRotationKey();
        Material modern = Material.matchMaterial("FILLED_MAP");
        this.mapMaterial = modern != null ? modern : Material.matchMaterial("MAP");
        if (mapMaterial == null) {
            throw new IllegalStateException("This server exposes neither FILLED_MAP nor MAP");
        }
        verifyPacketFactories();
    }

    public int spawn(
            Player player,
            int mapId,
            int x,
            int y,
            int z,
            DisplayFacing facing,
            int rotation
    ) {
        if (facing.isHorizontal() && legacyDirection) {
            throw new IllegalArgumentException("horizontal item frames require Minecraft 1.13 or newer");
        }
        int entityId = EntityUtil.getUniqueEntityId();
        ClientboundAddEntityPacketHandle spawn = ClientboundAddEntityPacketHandle.createNew();
        spawn.setEntityId(entityId);
        spawn.setEntityUUID(UUID.randomUUID());
        spawn.setEntityType(EntityType.ITEM_FRAME);
        spawn.setPosX(x);
        spawn.setPosY(y);
        spawn.setPosZ(z);
        spawn.setMotX(0.0D);
        spawn.setMotY(0.0D);
        spawn.setMotZ(0.0D);
        spawn.setYaw(0.0F);
        spawn.setPitch(0.0F);
        spawn.setExtraData(facing.packetDirection(legacyDirection));
        PacketUtil.sendPacket(player, spawn);

        DataWatcher metadata = createMetadata(mapId, rotation);
        PacketUtil.sendPacket(
                player,
                ClientboundSetEntityDataPacketHandle.createForSpawn(entityId, metadata),
                false
        );

        return entityId;
    }

    public void sendPixels(Player player, int mapId, byte[] pixels) {
        if (pixels == null || pixels.length != MAP_PIXELS) {
            throw new IllegalArgumentException("map tile must contain exactly 16384 pixels");
        }
        PacketUtil.sendPacket(
                player,
                ClientboundMapItemDataPacketHandle.build()
                        .mapId(mapId)
                        .scale((byte) 3)
                        .locked(true)
                        .no_cursors()
                        .data(0, 0, 128, 128, pixels)
                        .create(),
                false
        );
    }

    public void destroy(Player player, int[] entityIds) {
        if (entityIds != null && entityIds.length > 0) {
            PacketUtil.sendPacket(player, ClientboundRemoveEntitiesPacketHandle.createNewMultiple(entityIds));
        }
    }

    public boolean supportsInvisibleFrames() {
        return invisibleFramesSupported;
    }

    public boolean supportsHorizontalFrames() {
        return !legacyDirection;
    }

    /** Fails plugin startup early if BKCommonLib cannot construct our packets. */
    private void verifyPacketFactories() {
        int entityId = 1;
        ClientboundAddEntityPacketHandle spawn = ClientboundAddEntityPacketHandle.createNew();
        spawn.setEntityId(entityId);
        spawn.setEntityUUID(new UUID(0L, 1L));
        spawn.setEntityType(EntityType.ITEM_FRAME);
        spawn.setPosX(0.0D);
        spawn.setPosY(0.0D);
        spawn.setPosZ(0.0D);
        spawn.setMotX(0.0D);
        spawn.setMotY(0.0D);
        spawn.setMotZ(0.0D);
        spawn.setYaw(0.0F);
        spawn.setPitch(0.0F);
        spawn.setExtraData(DisplayFacing.NORTH.packetDirection(legacyDirection));

        ClientboundSetEntityDataPacketHandle.createForSpawn(entityId, createMetadata(0, 0));
        ClientboundMapItemDataPacketHandle.build()
                .mapId(0)
                .scale((byte) 3)
                .locked(true)
                .no_cursors()
                .data(0, 0, 128, 128, new byte[MAP_PIXELS])
                .create();
        ClientboundRemoveEntitiesPacketHandle.createNewMultiple(new int[] {entityId});
    }

    private DataWatcher createMetadata(int mapId, int rotation) {
        ItemStack item = CommonItemStack.create(mapMaterial, 1)
                .setFilledMapId(mapId)
                .toBukkit();
        DataWatcher metadata = new DataWatcher();
        metadata.setByte(EntityHandle.DATA_FLAGS, 0);
        if (invisibleFramesSupported) {
            metadata.setFlag(EntityHandle.DATA_FLAGS, EntityHandle.DATA_FLAG_INVISIBLE, true);
        }
        metadata.set(ItemFrameHandle.DATA_ITEM, item);
        metadata.set(rotationKey, Integer.valueOf(DisplayFacing.normalizeRotation(rotation)));
        return metadata;
    }

    @SuppressWarnings("unchecked")
    private static DataWatcher.Key<Integer> findRotationKey() {
        int expectedId = ItemFrameHandle.DATA_ITEM.getId() + 1;
        Class<?> itemFrameType = ItemFrameHandle.T.getType();
        for (Field field : itemFrameType.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers())) {
                continue;
            }
            try {
                field.setAccessible(true);
                Object value = field.get(null);
                if (value == null) {
                    continue;
                }
                DataWatcher.Key<?> key = new DataWatcher.Key<Object>(value);
                if (key.getId() == expectedId && key.getInternalType() == Integer.class) {
                    return (DataWatcher.Key<Integer>) key;
                }
            } catch (IllegalAccessException ignored) {
                // Continue searching other static fields; startup fails below if none match.
            } catch (RuntimeException ignored) {
                // Non-data-watcher static fields cannot be wrapped and are intentionally skipped.
            }
        }
        throw new IllegalStateException("Unable to discover the item-frame rotation metadata key");
    }
}
