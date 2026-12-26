package com.crossplaysmp.core.bedrock.menu;

import com.crossplaysmp.core.CrossplayCorePlugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.text.DecimalFormat;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class BedrockTextUtil {
    private static final DecimalFormat MONEY_INT_FMT = new DecimalFormat("#,##0");
    private static final DecimalFormat MONEY_DEC_FMT = new DecimalFormat("#,##0.00");
    private static final DecimalFormat NUM_FMT = new DecimalFormat("#,##0.##");

    private static final Pattern MINI_HEX_PATTERN = Pattern.compile("<#([0-9a-fA-F]{6})>");
    private static final Pattern AMP_HEX_PATTERN = Pattern.compile("&#([0-9a-fA-F]{6})");
    private static final Pattern SEC_HEX_PATTERN = Pattern.compile("\u00A7x(?:\u00A7[0-9a-fA-F]){6}");
    private static final Pattern MINI_TAG_PATTERN = Pattern.compile("<[!/]?[a-zA-Z_#][^>]*>");

    private static final Pattern ANY_COLOR_PATTERN = Pattern.compile(
            "(?i)(?:[\u00A7&]x(?:[\u00A7&][0-9a-f]){6}|&#[0-9a-f]{6}|[\u00A7&][0-9a-fk-or])"
    );

    private static final Map<String, String> MINI_TO_LEGACY = Map.ofEntries(
            Map.entry("<black>", "\u00A70"),
            Map.entry("<dark_blue>", "\u00A71"),
            Map.entry("<dark_green>", "\u00A72"),
            Map.entry("<dark_aqua>", "\u00A73"),
            Map.entry("<dark_red>", "\u00A74"),
            Map.entry("<dark_purple>", "\u00A75"),
            Map.entry("<gold>", "\u00A76"),
            Map.entry("<gray>", "\u00A77"),
            Map.entry("<dark_gray>", "\u00A78"),
            Map.entry("<blue>", "\u00A79"),
            Map.entry("<green>", "\u00A7a"),
            Map.entry("<aqua>", "\u00A7b"),
            Map.entry("<red>", "\u00A7c"),
            Map.entry("<light_purple>", "\u00A7d"),
            Map.entry("<yellow>", "\u00A7e"),
            Map.entry("<white>", "\u00A7f"),
            Map.entry("<bold>", "\u00A7l"),
            Map.entry("<b>", "\u00A7l"),
            Map.entry("<italic>", "\u00A7o"),
            Map.entry("<i>", "\u00A7o"),
            Map.entry("<underlined>", "\u00A7n"),
            Map.entry("<u>", "\u00A7n"),
            Map.entry("<strikethrough>", "\u00A7m"),
            Map.entry("<st>", "\u00A7m"),
            Map.entry("<obfuscated>", "\u00A7k"),
            Map.entry("<reset>", "\u00A7r"),
            Map.entry("</bold>", "\u00A7r"),
            Map.entry("</b>", "\u00A7r"),
            Map.entry("</italic>", "\u00A7r"),
            Map.entry("</i>", "\u00A7r")
    );

    private static final int[][] LEGACY_PALETTE = {
            {0x00, 0x00, 0x00},
            {0x00, 0x00, 0xAA},
            {0x00, 0xAA, 0x00},
            {0x00, 0xAA, 0xAA},
            {0xAA, 0x00, 0x00},
            {0xAA, 0x00, 0xAA},
            {0xFF, 0xAA, 0x00},
            {0xAA, 0xAA, 0xAA},
            {0x55, 0x55, 0x55},
            {0x55, 0x55, 0xFF},
            {0x55, 0xFF, 0x55},
            {0x55, 0xFF, 0xFF},
            {0xFF, 0x55, 0x55},
            {0xFF, 0x55, 0xFF},
            {0xFF, 0xFF, 0x55},
            {0xFF, 0xFF, 0xFF}
    };
    private static final char[] LEGACY_CODES = "0123456789abcdef".toCharArray();

    private BedrockTextUtil() {}

    public static String cleanText(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }

        String s = raw;
        if (MINI_TAG_PATTERN.matcher(s).find() && s.indexOf('\u00A7') == -1) {
            try {
                Component parsed = CrossplayCorePlugin.MM.deserialize(s);
                s = LegacyComponentSerializer.legacySection().serialize(parsed);
            } catch (RuntimeException ignored) {
                // Fall back to regex stripping below.
            }
        }

        Matcher secHex = SEC_HEX_PATTERN.matcher(s);
        StringBuffer sb1 = new StringBuffer();
        while (secHex.find()) {
            String hex = secHex.group().replace("\u00A7x", "").replace("\u00A7", "");
            secHex.appendReplacement(sb1, nearestLegacyCode(hex));
        }
        secHex.appendTail(sb1);
        s = sb1.toString();

        s = replaceHexPattern(s, MINI_HEX_PATTERN);
        s = replaceHexPattern(s, AMP_HEX_PATTERN);

        for (Map.Entry<String, String> e : MINI_TO_LEGACY.entrySet()) {
            s = s.replace(e.getKey(), e.getValue());
        }

        s = s.replaceAll("&([0-9a-fA-Fk-oK-OrR])", "\u00A7$1");
        s = MINI_TAG_PATTERN.matcher(s).replaceAll("");

        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 0x20 && c <= 0x7E) || c == '\u00A7' || c == '\n') {
                out.append(c);
            }
        }
        return out.toString().replaceAll(" {2,}", " ").trim();
    }

    public static String stripColors(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        String out = ANY_COLOR_PATTERN.matcher(s).replaceAll("");
        out = MINI_TAG_PATTERN.matcher(out).replaceAll("");
        return out.trim();
    }

    /** Strips leading '/' and any 'namespace:' prefix, returning the lowercase command root. */
    public static String normalizeCommandRoot(String token) {
        if (token == null || token.isEmpty()) {
            return "";
        }
        String s = token.trim().toLowerCase(Locale.ROOT);
        while (s.startsWith("/")) {
            s = s.substring(1);
        }
        int colon = s.indexOf(':');
        if (colon >= 0) {
            s = s.substring(colon + 1);
        }
        return s;
    }

    // Shared high-contrast Bedrock form helpers.
    // Titles and buttons sit on Bedrock's light-gray (#C6C6C6) chrome -> use dark text (§0/§1/§2/§4/§8).
    // Body content sits on Bedrock's dark (#1E1E1E) panel -> use bright text (§f/§e/§a/§b/§c/§d/§6).

    public static String title(String section) {
        return "\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| \u00A71\u00A7l" + section;
    }

    public static String title(String section, String accentCode) {
        return "\u00A73\u00A7lCrossplay SMP \u00A7r\u00A78| " + accentCode + "\u00A7l" + section;
    }

    public static String subTitle(String text) {
        return "\u00A71\u00A7l" + text;
    }

    public static String subTitle(String accentCode, String text) {
        return accentCode + "\u00A7l" + text;
    }

    public static String btn(String label) {
        return "\u00A70\u00A7l" + label;
    }

    public static String btn(String label, String sub) {
        return "\u00A70\u00A7l" + label + "\n\u00A7r\u00A78" + sub;
    }

    public static String btnColor(String darkCode, String label, String sub) {
        return darkCode + "\u00A7l" + label + "\n\u00A7r\u00A78" + sub;
    }

    public static String backBtn(String target) {
        if (target == null || target.isBlank()) {
            return "\u00A71\u00A7l< Back";
        }
        return "\u00A71\u00A7l< Back to " + target;
    }

    public static String formatMoney(double amount) {
        if (Math.abs(amount - Math.rint(amount)) < 0.005) {
            return MONEY_INT_FMT.format(amount);
        }
        return MONEY_DEC_FMT.format(amount);
    }

    public static String formatNumber(double val) {
        return NUM_FMT.format(val);
    }

    public static String titleCase(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String[] words = raw.toLowerCase(Locale.ROOT).split("[_\\s]+");
        StringBuilder sb = new StringBuilder();
        for (String w : words) {
            if (w.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    public static String progressBar(double current, double max, int width) {
        int safeWidth = Math.max(4, width);
        double ratio = (max <= 0) ? 1.0 : Math.max(0.0, Math.min(1.0, current / max));
        int filled = (int) Math.round(ratio * safeWidth);
        StringBuilder sb = new StringBuilder("\u00A7a[");
        for (int i = 0; i < safeWidth; i++) {
            if (i == filled) {
                sb.append("\u00A78");
            }
            sb.append(i < filled ? '#' : '-');
        }
        sb.append("\u00A7a]");
        return sb.toString();
    }

    private static String replaceHexPattern(String input, Pattern pattern) {
        Matcher m = pattern.matcher(input);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            m.appendReplacement(sb, nearestLegacyCode(m.group(1)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String nearestLegacyCode(String hex) {
        try {
            int r = Integer.parseInt(hex.substring(0, 2), 16);
            int g = Integer.parseInt(hex.substring(2, 4), 16);
            int b = Integer.parseInt(hex.substring(4, 6), 16);
            int bestIdx = 15;
            int bestDist = Integer.MAX_VALUE;
            for (int i = 0; i < LEGACY_PALETTE.length; i++) {
                int dr = r - LEGACY_PALETTE[i][0];
                int dg = g - LEGACY_PALETTE[i][1];
                int db = b - LEGACY_PALETTE[i][2];
                int dist = dr * dr + dg * dg + db * db;
                if (dist < bestDist) {
                    bestDist = dist;
                    bestIdx = i;
                }
            }
            return "\u00A7" + LEGACY_CODES[bestIdx];
        } catch (RuntimeException ignored) {
            return "\u00A7f";
        }
    }
}
