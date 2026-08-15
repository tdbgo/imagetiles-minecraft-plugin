package kr.playcity.imagetiles.command;

import java.util.ArrayList;
import java.util.List;
import kr.playcity.imagetiles.core.FitMode;

public final class CreateArguments {
    private final String source;
    private final Integer width;
    private final Integer height;
    private final FitMode fitMode;

    private CreateArguments(String source, Integer width, Integer height, FitMode fitMode) {
        this.source = source;
        this.width = width;
        this.height = height;
        this.fitMode = fitMode;
    }

    public static CreateArguments parse(String[] args, int startIndex, FitMode defaultFit) {
        if (args == null || startIndex < 0 || startIndex >= args.length) {
            throw new IllegalArgumentException("source file is required");
        }

        List<String> sourceParts = new ArrayList<String>();
        Integer width = null;
        Integer height = null;
        FitMode fit = defaultFit;
        int index = startIndex;
        while (index < args.length) {
            String token = args[index];
            if ("--size".equalsIgnoreCase(token)) {
                GridDimensions dimensions = parseSize(requireValue(args, ++index, token));
                width = dimensions.width;
                height = dimensions.height;
            } else if ("--width".equalsIgnoreCase(token)) {
                width = parsePositiveInt(requireValue(args, ++index, token), token);
            } else if ("--height".equalsIgnoreCase(token)) {
                height = parsePositiveInt(requireValue(args, ++index, token), token);
            } else if ("--fit".equalsIgnoreCase(token)) {
                String value = requireValue(args, ++index, token);
                try {
                    fit = FitMode.parse(value);
                } catch (IllegalArgumentException exception) {
                    throw new IllegalArgumentException("invalid fit mode: " + value);
                }
            } else if (token.startsWith("--")) {
                throw new IllegalArgumentException("unknown option: " + token);
            } else {
                sourceParts.add(token);
            }
            index++;
        }

        if (sourceParts.isEmpty()) {
            throw new IllegalArgumentException("source file is required");
        }
        if ((width == null) != (height == null)) {
            throw new IllegalArgumentException("width and height must be supplied together");
        }
        return new CreateArguments(join(sourceParts), width, height, fit);
    }

    private static GridDimensions parseSize(String value) {
        if ("auto".equalsIgnoreCase(value)) {
            return new GridDimensions(null, null);
        }
        int separator = Math.max(value.indexOf('x'), value.indexOf('X'));
        if (separator < 1 || separator == value.length() - 1
                || value.indexOf('x', separator + 1) >= 0
                || value.indexOf('X', separator + 1) >= 0) {
            throw new IllegalArgumentException("invalid size; use auto or WIDTHxHEIGHT (for example 6x3)");
        }
        Integer width = Integer.valueOf(parsePositiveInt(value.substring(0, separator), "--size"));
        Integer height = Integer.valueOf(parsePositiveInt(value.substring(separator + 1), "--size"));
        return new GridDimensions(width, height);
    }

    private static String requireValue(String[] args, int index, String option) {
        if (index >= args.length || args[index].startsWith("--")) {
            throw new IllegalArgumentException("missing value for " + option);
        }
        return args[index];
    }

    private static int parsePositiveInt(String value, String option) {
        try {
            int parsed = Integer.parseInt(value);
            if (parsed < 1) {
                throw new NumberFormatException("not positive");
            }
            return parsed;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("invalid positive integer for " + option + ": " + value);
        }
    }

    private static String join(List<String> parts) {
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            if (builder.length() > 0) {
                builder.append(' ');
            }
            builder.append(part);
        }
        return builder.toString();
    }

    public String getSource() {
        return source;
    }

    public Integer getWidth() {
        return width;
    }

    public Integer getHeight() {
        return height;
    }

    public FitMode getFitMode() {
        return fitMode;
    }

    private static final class GridDimensions {
        private final Integer width;
        private final Integer height;

        private GridDimensions(Integer width, Integer height) {
            this.width = width;
            this.height = height;
        }
    }
}
