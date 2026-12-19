package net.momirealms.craftengine.bukkit.compatibility.betterhud;

import net.momirealms.craftengine.core.util.DefaultStringReader;

import java.text.DecimalFormat;
import java.util.function.DoubleUnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class BetterHudNumberFormatter {
    private static final Pattern TOKENS = Pattern.compile("§(?:#[0-9a-fA-F]{6}|.)|<[/!#\\w][^<>]*>|[0-9]+(?:\\.[0-9]+)?");
    private final DoubleUnaryOperator equation;
    private final DecimalFormat format;

    BetterHudNumberFormatter(DoubleUnaryOperator equation, DecimalFormat format) {
        this.equation = equation;
        this.format = (DecimalFormat) format.clone();
    }

    String apply(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (DefaultStringReader.isNumber(text.charAt(i))) {
                return this.formatNumbers(text);
            }
        }
        return text;
    }

    private String formatNumbers(String text) {
        Matcher matcher = TOKENS.matcher(text);
        StringBuilder result = null;
        int start = 0;
        while (matcher.find()) {
            // 样式已经转成基岩版颜色码，保留颜色码和未解析标签中的数字。
            char first = text.charAt(matcher.start());
            if (first == '§' || first == '<') {
                continue;
            }
            String original = matcher.group();
            String replacement;
            try {
                double value = this.equation.applyAsDouble(Double.parseDouble(original));
                synchronized (this.format) {
                    replacement = this.format.format(value);
                }
            } catch (RuntimeException ignored) {
                continue;
            }
            if (!original.equals(replacement)) {
                if (result == null) {
                    result = new StringBuilder(text.length());
                }
                result.append(text, start, matcher.start()).append(replacement);
                start = matcher.end();
            }
        }
        return result == null ? text : result.append(text, start, text.length()).toString();
    }
}
