package com.pragent.backend.redaction;

import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Replaces secret values with [REDACTED]. Best effort: it catches common token formats,
 * private keys and obvious "password = value" lines, not every possible secret.
 * Stateless and thread safe. Never logs or returns the matched values.
 */
public class SecretRedactor {

    public static final String MASK = "[REDACTED]";

    public record Result(String text, int count) {}

    public Result redact(String text) {
        if (text == null || text.isEmpty()) {
            return new Result("", 0);
        }
        int[] count = {0};
        String out = text;

        out = replaceAll(SecretPatterns.PRIVATE_KEY_BLOCK, out, m -> MASK, count);
        for (Pattern token : SecretPatterns.KNOWN_TOKENS) {
            out = replaceAll(token, out, m -> MASK, count);
        }
        out = replaceAll(SecretPatterns.QUOTED_ASSIGNMENT, out,
                m -> m.group(2).equals(MASK) ? null : m.group(1) + MASK + m.group(3), count);
        out = replaceAll(SecretPatterns.UNQUOTED_ASSIGNMENT, out, m -> m.group(1) + MASK, count);
        out = replaceAll(SecretPatterns.URL_CREDENTIALS, out,
                m -> m.group(2).equals(MASK) ? null : m.group(1) + MASK + m.group(3), count);

        return new Result(out, count[0]);
    }

    /** The replacement function returns null to leave a match as it is (and not count it). */
    private static String replaceAll(Pattern pattern, String text, Function<Matcher, String> replacement, int[] count) {
        Matcher m = pattern.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String r = replacement.apply(m);
            if (r == null) {
                r = m.group();
            } else {
                count[0]++;
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(r));
        }
        m.appendTail(sb);
        return sb.toString();
    }
}