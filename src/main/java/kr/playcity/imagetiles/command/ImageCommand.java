package kr.playcity.imagetiles.command;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.io.IOException;
import kr.playcity.imagetiles.config.PluginSettings;
import kr.playcity.imagetiles.core.ImageNames;
import kr.playcity.imagetiles.core.ImageTiler;
import kr.playcity.imagetiles.image.UrlImportPolicy;
import kr.playcity.imagetiles.lang.LanguageManager;
import kr.playcity.imagetiles.model.DisplayFacing;
import kr.playcity.imagetiles.model.ImageRecord;
import kr.playcity.imagetiles.model.PlacementRecord;
import kr.playcity.imagetiles.service.ImageService;
import kr.playcity.imagetiles.service.ImageService.CreateRequest;
import kr.playcity.imagetiles.service.PlacementService;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

public final class ImageCommand implements TabExecutor {
    private static final List<String> SUBCOMMANDS = Collections.unmodifiableList(Arrays.asList(
            "create", "list", "info", "give", "place", "placements", "unplace", "delete", "language", "help"
    ));

    private final ImageService service;
    private final LanguageManager languages;
    private final PluginSettings settings;
    private final PlacementService placements;

    public ImageCommand(
            ImageService service,
            PlacementService placements,
            LanguageManager languages,
            PluginSettings settings
    ) {
        this.service = service;
        this.placements = placements;
        this.languages = languages;
        this.settings = settings;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || "help".equalsIgnoreCase(args[0])) {
            return showHelp(sender);
        }
        String subcommand = args[0].toLowerCase(Locale.ROOT);
        switch (subcommand) {
            case "create":
                return create(sender, args);
            case "list":
                return list(sender);
            case "info":
                return info(sender, args);
            case "give":
                return give(sender, args);
            case "place":
                return place(sender, args);
            case "placements":
                return placements(sender);
            case "unplace":
                return unplace(sender, args);
            case "delete":
                return delete(sender, args);
            case "language":
                return language(sender);
            default:
                return showHelp(sender);
        }
    }

    private boolean showHelp(CommandSender sender) {
        if (!requirePermission(sender, "imagetiles.use")) {
            return true;
        }
        languages.sendList(sender, "help.lines-v3", Collections.<String, String>emptyMap());
        return true;
    }

    private boolean create(CommandSender sender, String[] args) {
        if (!requirePermission(sender, "imagetiles.create")) {
            return true;
        }
        if (!(sender instanceof Player)) {
            languages.send(sender, "error.player-only");
            return true;
        }
        if (args.length < 2 || !ImageNames.isValid(args[1])) {
            languages.send(sender, "error.invalid-name");
            return true;
        }
        if (args.length < 3) {
            languages.send(sender, "error.invalid-create", placeholders("reason", "missing source file"));
            return true;
        }

        final Player player = (Player) sender;
        final CreateArguments parsed;
        try {
            parsed = CreateArguments.parse(args, 2, settings.getDefaultFit());
            validateRequestedGrid(parsed);
        } catch (IllegalArgumentException exception) {
            languages.send(sender, "error.invalid-create", placeholders("reason", safeMessage(exception)));
            return true;
        }
        if (UrlImportPolicy.isRemoteSource(parsed.getSource())
                && !requirePermission(sender, "imagetiles.create.url")) {
            return true;
        }

        final UUID playerId = player.getUniqueId();
        final String imageName = args[1];
        CreateRequest request = new CreateRequest(
                imageName,
                parsed.getSource(),
                parsed.getWidth(),
                parsed.getHeight(),
                parsed.getFitMode(),
                playerId.toString()
        );
        ImageService.Submission submission = service.create(request, new ImageService.CreateCallback() {
            @Override
            public void success(ImageRecord record) {
                Player online = Bukkit.getPlayer(playerId);
                if (online == null) {
                    return;
                }
                languages.send(online, "create.success-v2", recordPlaceholders(record));
            }

            @Override
            public void failure(ImageService.Failure failure, String reason) {
                Player online = Bukkit.getPlayer(playerId);
                if (online == null) {
                    return;
                }
                if (failure == ImageService.Failure.PERSISTENCE) {
                    languages.send(online, "error.persistence-failed");
                } else if (failure == ImageService.Failure.INTERNAL || failure == ImageService.Failure.DISABLED) {
                    languages.send(online, "error.internal");
                } else {
                    languages.send(online, "error.generation-failed", placeholders("reason", reason));
                }
            }
        });

        if (submission == ImageService.Submission.ACCEPTED) {
            languages.send(sender, "create.queued", placeholders(
                    "name", imageName,
                    "source", sourceDisplay(parsed.getSource())
            ));
        } else if (submission == ImageService.Submission.DUPLICATE) {
            languages.send(sender, "error.duplicate", placeholders("name", imageName));
        } else if (submission == ImageService.Submission.QUEUE_FULL) {
            languages.send(sender, "error.queue-full");
        } else {
            languages.send(sender, "error.internal");
        }
        return true;
    }

    private boolean list(CommandSender sender) {
        if (!requirePermission(sender, "imagetiles.use")) {
            return true;
        }
        List<ImageRecord> records = service.getRegistry().list();
        if (records.isEmpty()) {
            languages.send(sender, "list.empty");
            return true;
        }
        languages.send(sender, "list.header", placeholders("count", Integer.toString(records.size())));
        for (ImageRecord record : records) {
            Map<String, String> values = recordPlaceholders(record);
            values.put("state", state(sender, record));
            languages.send(sender, "list.entry", values);
        }
        return true;
    }

    private boolean info(CommandSender sender, String[] args) {
        if (!requirePermission(sender, "imagetiles.use")) {
            return true;
        }
        ImageRecord record = requireRecord(sender, args);
        if (record == null) {
            return true;
        }
        Map<String, String> values = recordPlaceholders(record);
        values.put("state", state(sender, record));
        languages.sendList(sender, "info.lines-v2", values);
        return true;
    }

    private boolean give(CommandSender sender, String[] args) {
        if (!requirePermission(sender, "imagetiles.give")) {
            return true;
        }
        ImageRecord record = requireRecord(sender, args);
        if (record == null) {
            return true;
        }
        languages.send(sender, "give.virtual-only", placeholders("name", record.getName()));
        return true;
    }

    private boolean delete(final CommandSender sender, String[] args) {
        if (!requirePermission(sender, "imagetiles.delete")) {
            return true;
        }
        final ImageRecord record = requireRecord(sender, args);
        if (record == null) {
            return true;
        }
        if (placements.hasPlacementsFor(record.getKey())) {
            languages.send(sender, "error.image-in-use", placeholders("name", record.getName()));
            return true;
        }
        ImageService.Submission submission = service.delete(record, new ImageService.DeleteCallback() {
            @Override
            public void success() {
                languages.send(sender, "delete.success-v2", placeholders("name", record.getName()));
            }

            @Override
            public void failure() {
                languages.send(sender, "error.persistence-failed");
            }
        });
        if (submission == ImageService.Submission.ACCEPTED) {
            languages.send(sender, "delete.queued", placeholders("name", record.getName()));
        } else if (submission == ImageService.Submission.QUEUE_FULL) {
            languages.send(sender, "error.queue-full");
        } else {
            languages.send(sender, "error.internal");
        }
        return true;
    }

    private boolean place(final CommandSender sender, String[] args) {
        if (!requirePermission(sender, "imagetiles.place")) {
            return true;
        }
        if (!(sender instanceof Player)) {
            languages.send(sender, "error.player-only");
            return true;
        }
        final ImageRecord image = requireRecord(sender, args);
        if (image == null) {
            return true;
        }
        if (!service.isReady(image) || service.isBusy(image)) {
            languages.send(sender, "error.not-ready", placeholders("name", image.getName()));
            return true;
        }

        if (args.length > 4) {
            languages.send(sender, "error.invalid-facing");
            return true;
        }

        int parsedDistance = settings.getDefaultPlacementDistance();
        String facingArgument = "auto";
        if (args.length >= 3) {
            try {
                parsedDistance = Integer.parseInt(args[2]);
            } catch (NumberFormatException exception) {
                facingArgument = args[2];
            }
        }
        if (args.length >= 4) {
            try {
                parsedDistance = Integer.parseInt(args[2]);
            } catch (NumberFormatException exception) {
                languages.send(sender, "error.invalid-distance", placeholders(
                        "max", Integer.toString(settings.getMaxPlacementDistance())
                ));
                return true;
            }
            facingArgument = args[3];
        }
        final int distance = parsedDistance;
        if (distance < 1 || distance > settings.getMaxPlacementDistance()) {
            languages.send(sender, "error.invalid-distance", placeholders(
                    "max", Integer.toString(settings.getMaxPlacementDistance())
            ));
            return true;
        }

        final Player player = (Player) sender;
        DisplayFacing viewFacing = DisplayFacing.fromPlayerYaw(player.getLocation().getYaw());
        final DisplayFacing facing;
        try {
            facing = "auto".equalsIgnoreCase(facingArgument)
                    ? viewFacing
                    : DisplayFacing.parse(facingArgument);
        } catch (IllegalArgumentException exception) {
            languages.send(sender, "error.invalid-facing");
            return true;
        }
        if (facing.isHorizontal() && !service.getCompatibility().supportsHorizontalItemFrames()) {
            languages.send(sender, "error.horizontal-unsupported");
            return true;
        }
        int rotation = facing.isHorizontal() ? facing.horizontalRotation(viewFacing) : 0;

        double centerX = player.getEyeLocation().getX() + facing.placementOffsetX() * distance;
        double centerY = player.getEyeLocation().getY() + facing.placementOffsetY() * distance;
        double centerZ = player.getEyeLocation().getZ() + facing.placementOffsetZ() * distance;
        final PlacementRecord placement = new PlacementRecord(
                UUID.randomUUID(),
                image.getKey(),
                player.getWorld().getUID(),
                player.getWorld().getName(),
                facing.anchorX(
                        centerX,
                        image.getGrid().getColumns(),
                        image.getGrid().getRows(),
                        rotation
                ),
                facing.anchorY(
                        centerY,
                        image.getGrid().getColumns(),
                        image.getGrid().getRows(),
                        rotation
                ),
                facing.anchorZ(
                        centerZ,
                        image.getGrid().getColumns(),
                        image.getGrid().getRows(),
                        rotation
                ),
                facing,
                rotation,
                player.getUniqueId().toString(),
                System.currentTimeMillis()
        );

        PlacementService.Submission submission = placements.place(placement, new PlacementService.Callback() {
            @Override
            public void success(PlacementRecord committed) {
                languages.send(sender, "place.success", placementPlaceholders(committed, image));
            }

            @Override
            public void failure() {
                languages.send(sender, "error.persistence-failed");
            }
        });
        if (submission == PlacementService.Submission.ACCEPTED) {
            languages.send(sender, "place.queued", placementPlaceholders(placement, image));
        } else if (submission == PlacementService.Submission.QUEUE_FULL) {
            languages.send(sender, "error.queue-full");
        } else {
            languages.send(sender, "error.internal");
        }
        return true;
    }

    private boolean placements(CommandSender sender) {
        if (!requirePermission(sender, "imagetiles.place")) {
            return true;
        }
        List<PlacementRecord> records = placements.getRegistry().list();
        if (records.isEmpty()) {
            languages.send(sender, "placements.empty");
            return true;
        }
        languages.send(sender, "placements.header", placeholders("count", Integer.toString(records.size())));
        for (PlacementRecord placement : records) {
            ImageRecord image = service.getRegistry().get(placement.getImageKey());
            String imageName = image == null ? placement.getImageKey() : image.getName();
            languages.send(sender, "placements.entry", placementPlaceholders(placement, imageName));
        }
        return true;
    }

    private boolean unplace(final CommandSender sender, String[] args) {
        if (!requirePermission(sender, "imagetiles.unplace")) {
            return true;
        }
        final PlacementRecord placement = args.length < 2
                ? null
                : placements.getRegistry().find(args[1]);
        if (placement == null) {
            languages.send(sender, "error.placement-not-found", placeholders(
                    "id", args.length < 2 ? "?" : args[1]
            ));
            return true;
        }
        final ImageRecord image = service.getRegistry().get(placement.getImageKey());
        final String imageName = image == null ? placement.getImageKey() : image.getName();
        PlacementService.Submission submission = placements.remove(placement, new PlacementService.Callback() {
            @Override
            public void success(PlacementRecord removed) {
                languages.send(sender, "unplace.success", placementPlaceholders(removed, imageName));
            }

            @Override
            public void failure() {
                languages.send(sender, "error.persistence-failed");
            }
        });
        if (submission == PlacementService.Submission.ACCEPTED) {
            languages.send(sender, "unplace.queued", placementPlaceholders(placement, imageName));
        } else if (submission == PlacementService.Submission.QUEUE_FULL) {
            languages.send(sender, "error.queue-full");
        } else {
            languages.send(sender, "error.internal");
        }
        return true;
    }

    private boolean language(CommandSender sender) {
        if (!requirePermission(sender, "imagetiles.use")) {
            return true;
        }
        List<String> available = new ArrayList<String>(languages.availableLocales());
        Collections.sort(available);
        languages.send(sender, "language.current", placeholders(
                "locale", languages.localeFor(sender),
                "available", join(available)
        ));
        return true;
    }

    private ImageRecord requireRecord(CommandSender sender, String[] args) {
        if (args.length < 2) {
            languages.send(sender, "error.not-found", placeholders("name", "?"));
            return null;
        }
        ImageRecord record = service.getRegistry().get(args[1]);
        if (record == null) {
            languages.send(sender, "error.not-found", placeholders("name", args[1]));
        }
        return record;
    }

    private boolean requirePermission(CommandSender sender, String permission) {
        if (sender.hasPermission(permission)) {
            return true;
        }
        languages.send(sender, "error.no-permission");
        return false;
    }

    private void validateRequestedGrid(CreateArguments arguments) {
        if (arguments.getWidth() == null) {
            return;
        }
        int width = arguments.getWidth().intValue();
        int height = arguments.getHeight().intValue();
        if (width > settings.getMaxColumns()
                || height > settings.getMaxRows()
                || (long) width * height > settings.getMaxTiles()) {
            throw new IllegalArgumentException("requested grid exceeds configured limits");
        }
    }

    private String state(CommandSender sender, ImageRecord record) {
        return languages.text(
                sender,
                service.isReady(record) ? "list.ready" : "list.loading",
                Collections.<String, String>emptyMap()
        );
    }

    private static Map<String, String> recordPlaceholders(ImageRecord record) {
        return placeholders(
                "name", record.getName(),
                "source", record.getSource(),
                "width", Integer.toString(record.getGrid().getColumns()),
                "height", Integer.toString(record.getGrid().getRows()),
                "tiles", Integer.toString(record.getGrid().getTileCount()),
                "pixel-width", Integer.toString(record.getGrid().getColumns() * ImageTiler.TILE_SIZE),
                "pixel-height", Integer.toString(record.getGrid().getRows() * ImageTiler.TILE_SIZE),
                "fit", record.getFitMode().id(),
                "creator", record.getCreatedBy()
        );
    }

    private static Map<String, String> placementPlaceholders(
            PlacementRecord placement,
            ImageRecord image
    ) {
        return placementPlaceholders(placement, image.getName());
    }

    private static Map<String, String> placementPlaceholders(
            PlacementRecord placement,
            String imageName
    ) {
        return placeholders(
                "id", placement.getShortId(),
                "uuid", placement.getId().toString(),
                "name", imageName,
                "world", placement.getWorldName(),
                "x", Integer.toString(placement.getAnchorX()),
                "y", Integer.toString(placement.getAnchorY()),
                "z", Integer.toString(placement.getAnchorZ()),
                "facing", placement.getFacing().id(),
                "rotation", Integer.toString(placement.getRotation())
        );
    }

    private static Map<String, String> placeholders(String... entries) {
        if (entries.length % 2 != 0) {
            throw new IllegalArgumentException("placeholder entries must be key-value pairs");
        }
        Map<String, String> values = new LinkedHashMap<String, String>();
        for (int index = 0; index < entries.length; index += 2) {
            values.put(entries[index], entries[index + 1]);
        }
        return values;
    }

    private static String safeMessage(IllegalArgumentException exception) {
        String message = exception.getMessage();
        return message == null ? "invalid arguments" : message;
    }

    private static String join(List<String> values) {
        StringBuilder builder = new StringBuilder();
        for (String value : values) {
            if (builder.length() > 0) {
                builder.append(", ");
            }
            builder.append(value);
        }
        return builder.toString();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return prefixMatches(SUBCOMMANDS, args[0]);
        }
        if (args.length == 2 && ("info".equalsIgnoreCase(args[0])
                || "give".equalsIgnoreCase(args[0])
                || "delete".equalsIgnoreCase(args[0])
                || "place".equalsIgnoreCase(args[0]))) {
            return prefixMatches(new ArrayList<String>(service.getRegistry().keys()), args[1]);
        }
        if (args.length == 2 && "unplace".equalsIgnoreCase(args[0])) {
            return prefixMatches(new ArrayList<String>(placements.getRegistry().shortIds()), args[1]);
        }
        if ("place".equalsIgnoreCase(args[0]) && (args.length == 3 || args.length == 4)) {
            List<String> choices = args.length == 3
                    ? Arrays.asList("auto", "north", "south", "east", "west", "up", "down", "3", "5", "8")
                    : Arrays.asList("auto", "north", "south", "east", "west", "up", "down");
            return prefixMatches(choices, args[args.length - 1]);
        }
        if ("create".equalsIgnoreCase(args[0])) {
            if (args.length >= 2 && "--fit".equalsIgnoreCase(args[args.length - 2])) {
                return prefixMatches(Arrays.asList("contain", "cover", "stretch"), args[args.length - 1]);
            }
            if (args.length >= 2 && "--size".equalsIgnoreCase(args[args.length - 2])) {
                return prefixMatches(
                        Arrays.asList("auto", "1x1", "2x1", "2x2", "4x3", "8x4"),
                        args[args.length - 1]
                );
            }
            return prefixMatches(Arrays.asList("--size", "--fit"), args[args.length - 1]);
        }
        return Collections.emptyList();
    }

    private static List<String> prefixMatches(List<String> candidates, String prefix) {
        String normalized = prefix.toLowerCase(Locale.ROOT);
        List<String> matches = new ArrayList<String>();
        for (String candidate : candidates) {
            if (candidate.toLowerCase(Locale.ROOT).startsWith(normalized)) {
                matches.add(candidate);
            }
        }
        Collections.sort(matches, new Comparator<String>() {
            @Override
            public int compare(String left, String right) {
                return left.compareToIgnoreCase(right);
            }
        });
        return matches;
    }

    private String sourceDisplay(String source) {
        if (!UrlImportPolicy.isRemoteSource(source)) {
            return source;
        }
        UrlImportPolicy policy = new UrlImportPolicy(settings.isAllowHttpImports(), settings.getMaxUrlLength());
        try {
            return policy.safeDisplay(policy.parse(source));
        } catch (IOException exception) {
            return "remote URL";
        }
    }
}
