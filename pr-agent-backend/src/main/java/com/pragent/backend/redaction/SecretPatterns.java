package com.pragent.backend.redaction;

import java.util.List;
import java.util.regex.Pattern;

/** The one list of what counts as a secret. Used for reviewer notes (RiskFlags) and for masking. */
public final class SecretPatterns {

    static final Pattern PRIVATE_KEY_HEADER = Pattern.compile("-----BEGIN (?:[A-Z]+ )?PRIVATE KEY-----");

    /** A whole PEM block. If the END line is missing, stops at the next file in the diff or the end of the text. */
    static final Pattern PRIVATE_KEY_BLOCK = Pattern.compile(
            "(?s)-----BEGIN (?:[A-Z0-9]+ )*PRIVATE KEY-----.*?"
                    + "(?:-----END (?:[A-Z0-9]+ )*PRIVATE KEY-----|(?=\\r?\\ndiff --git )|\\z)");

    static final List<Pattern> KNOWN_TOKENS = List.of(
            Pattern.compile("gh[pousr]_[A-Za-z0-9]{20,}"),                 // GitHub tokens
            Pattern.compile("github_pat_[A-Za-z0-9_]{20,}"),
            Pattern.compile("AKIA[0-9A-Z]{16}"),                           // AWS access key id
            Pattern.compile("xox[abprs]-[A-Za-z0-9-]{10,}"),               // Slack
            Pattern.compile("AIza[0-9A-Za-z_-]{35}"),                      // Google API key
            Pattern.compile("\\b(?:sk|gsk)[-_][A-Za-z0-9_-]{20,}"),        // OpenAI, Groq, OpenRouter style
            Pattern.compile("eyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}"), // JWT
            PRIVATE_KEY_HEADER);

    /** password = "value", "api_key": 'value' ... group 1 = up to the opening quote, 2 = value, 3 = closing quote. */
    static final Pattern QUOTED_ASSIGNMENT = Pattern.compile(
            "(?i)((?:password|passwd|secret|api[_-]?key|token)\\s*[:=]\\s*[\"'])([^\"'\\s]{8,})([\"'])");

    /** GITHUB_TOKEN=abc123..., api-key: abc123... (whole value to end of line, no quotes). Group 1 = key part, 2 = value. */
    static final Pattern UNQUOTED_ASSIGNMENT = Pattern.compile(
            "(?im)^([+\\- ]?[ \\t]*[\\w.-]*(?:password|passwd|secret|token|api[_-]?key)[\\w.-]*[ \\t]*[:=][ \\t]*)"
                    + "([A-Za-z0-9_\\-+/=]{16,})[ \\t]*$");

    /** https://user:password@host. Group 1 = up to the colon after the user, 2 = password, 3 = the @. */
    static final Pattern URL_CREDENTIALS = Pattern.compile("(://[^\\s:/@]+:)([^\\s@/]+)(@)");

    private SecretPatterns() {}

    public static boolean containsKnownToken(String line) {
        for (Pattern p : KNOWN_TOKENS) {
            if (p.matcher(line).find()) {
                return true;
            }
        }
        return false;
    }

    public static boolean containsQuotedAssignment(String line) {
        return QUOTED_ASSIGNMENT.matcher(line).find();
    }
}