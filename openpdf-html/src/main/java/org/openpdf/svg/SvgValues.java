package org.openpdf.svg;

import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.openpdf.css.parser.FSRGBColor;
import org.openpdf.css.parser.property.Conversions;

/**
 * Parses the values of SVG attributes and properties: lengths, colors, transforms and number lists.
 */
final class SvgValues {

    /** CSS pixels per unit, for the absolute units. A user unit of SVG is one CSS pixel. */
    private static final double PX_PER_IN = 96;
    private static final Pattern LENGTH = Pattern.compile(
            "\\s*([-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?)(px|pt|pc|mm|cm|in|em|ex|%)?\\s*",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern RGB = Pattern.compile(
            "rgba?\\(\\s*([^,\\s)]+)\\s*,?\\s*([^,\\s)]+)\\s*,?\\s*([^,\\s)/]+)\\s*(?:[,/]\\s*([^)\\s]+)\\s*)?\\)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TRANSFORM = Pattern.compile(
            "(matrix|translate|scale|rotate|skewX|skewY)\\s*\\(([^)]*)\\)");

    private SvgValues() {
    }

    /**
     * Parses a length in user units.
     *
     * @param value     the length, such as {@code 10}, {@code 2.5mm} or {@code 50%}
     * @param reference the length that a percentage is relative to
     * @param fontSize  the font size, for {@code em} and {@code ex}
     * @return the length, or {@code NaN} if the value is missing or invalid
     */
    static double length(@Nullable String value, double reference, double fontSize) {
        if (value == null) {
            return Double.NaN;
        }
        Matcher m = LENGTH.matcher(value);
        if (!m.matches()) {
            return Double.NaN;
        }
        double number = Double.parseDouble(m.group(1));
        String unit = m.group(2) == null ? "" : m.group(2).toLowerCase(Locale.ROOT);
        double result = switch (unit) {
            case "pt" -> number * PX_PER_IN / 72;
            case "pc" -> number * PX_PER_IN / 6;
            case "mm" -> number * PX_PER_IN / 25.4;
            case "cm" -> number * PX_PER_IN / 2.54;
            case "in" -> number * PX_PER_IN;
            case "em" -> number * fontSize;
            case "ex" -> number * fontSize / 2;
            case "%" -> number * reference / 100;
            default -> number;
        };
        return Double.isFinite(result) ? result : Double.NaN;
    }

    /** Tells whether a length is given in percent. */
    static boolean isPercentage(@Nullable String value) {
        return value != null && value.strip().endsWith("%");
    }

    /**
     * Parses a color.
     *
     * @param value        a color: a name, {@code #rgb}, {@code #rrggbb}, {@code rgb(...)} or {@code currentColor}
     * @param currentColor the value of {@code currentColor}
     * @return the color as {@code {red, green, blue}}, or {@code null} if the value is not a color
     */
    static int @Nullable [] color(String value, int[] currentColor) {
        String v = value.strip();
        if (v.equalsIgnoreCase("currentColor")) {
            return currentColor;
        }
        if (v.startsWith("#")) {
            return hexColor(v.substring(1));
        }
        Matcher m = RGB.matcher(v);
        if (m.matches()) {
            int[] rgb = new int[3];
            for (int i = 0; i < 3; i++) {
                String part = m.group(i + 1);
                double number = length(part, 255, 0);
                if (Double.isNaN(number)) {
                    return null;
                }
                rgb[i] = (int) Math.round(Math.clamp(number, 0, 255));
            }
            return rgb;
        }
        FSRGBColor named = Conversions.getColor(v.toLowerCase(Locale.ROOT));
        return named == null ? null : new int[] {named.getRed(), named.getGreen(), named.getBlue()};
    }

    private static int @Nullable [] hexColor(String hex) {
        if (!hex.chars().allMatch(c -> Character.digit(c, 16) >= 0)) {
            return null;
        }
        return switch (hex.length()) {
            case 3, 4 -> new int[] {
                    Character.digit(hex.charAt(0), 16) * 17,
                    Character.digit(hex.charAt(1), 16) * 17,
                    Character.digit(hex.charAt(2), 16) * 17};
            case 6, 8 -> new int[] {
                    Integer.parseInt(hex, 0, 2, 16),
                    Integer.parseInt(hex, 2, 4, 16),
                    Integer.parseInt(hex, 4, 6, 16)};
            default -> null;
        };
    }

    /**
     * Parses a {@code transform} attribute.
     *
     * @return the matrix {@code {a, b, c, d, e, f}}, the identity if the value is invalid
     */
    static double[] transform(String value) {
        double[] result = Matrix.IDENTITY.clone();
        Matcher m = TRANSFORM.matcher(value);
        while (m.find()) {
            double[] args;
            try {
                args = numbers(m.group(2));
            } catch (IllegalArgumentException e) {
                return Matrix.IDENTITY.clone();
            }
            double[] step = switch (m.group(1)) {
                case "matrix" -> args.length == 6 ? args : null;
                case "translate" -> args.length == 1 || args.length == 2
                        ? Matrix.translate(args[0], args.length == 2 ? args[1] : 0) : null;
                case "scale" -> args.length == 1 || args.length == 2
                        ? new double[] {args[0], 0, 0, args.length == 2 ? args[1] : args[0], 0, 0} : null;
                case "rotate" -> rotate(args);
                case "skewX" -> args.length == 1
                        ? new double[] {1, 0, Math.tan(Math.toRadians(args[0])), 1, 0, 0} : null;
                case "skewY" -> args.length == 1
                        ? new double[] {1, Math.tan(Math.toRadians(args[0])), 0, 1, 0, 0} : null;
                default -> null;
            };
            if (step == null) {
                return Matrix.IDENTITY.clone();
            }
            result = Matrix.multiply(result, step);
        }
        return result;
    }

    private static double @Nullable [] rotate(double[] args) {
        if (args.length != 1 && args.length != 3) {
            return null;
        }
        double radians = Math.toRadians(args[0]);
        double[] rotation = {Math.cos(radians), Math.sin(radians), -Math.sin(radians), Math.cos(radians), 0, 0};
        if (args.length == 1) {
            return rotation;
        }
        double[] around = Matrix.multiply(Matrix.translate(args[1], args[2]), rotation);
        return Matrix.multiply(around, Matrix.translate(-args[1], -args[2]));
    }

    /**
     * Parses a list of numbers, such as the {@code points} or {@code viewBox} attribute.
     *
     * @throws IllegalArgumentException if the list holds something else than numbers
     */
    static double[] numbers(String value) {
        NumberScanner in = new NumberScanner(value);
        double[] result = new double[8];
        int count = 0;
        while (in.hasMore()) {
            if (count == result.length) {
                result = Arrays.copyOf(result, count * 2);
            }
            result[count++] = in.next();
        }
        return Arrays.copyOf(result, count);
    }

    /**
     * Affine matrices as {@code {a, b, c, d, e, f}}, as in PDF and SVG.
     */
    static final class Matrix {

        static final double[] IDENTITY = {1, 0, 0, 1, 0, 0};

        private Matrix() {
        }

        static double[] translate(double tx, double ty) {
            return new double[] {1, 0, 0, 1, tx, ty};
        }

        /**
         * Returns {@code m * n}: the transform {@code n} applied first, then {@code m}.
         */
        static double[] multiply(double[] m, double[] n) {
            return new double[] {
                    m[0] * n[0] + m[2] * n[1],
                    m[1] * n[0] + m[3] * n[1],
                    m[0] * n[2] + m[2] * n[3],
                    m[1] * n[2] + m[3] * n[3],
                    m[0] * n[4] + m[2] * n[5] + m[4],
                    m[1] * n[4] + m[3] * n[5] + m[5]};
        }
    }
}
