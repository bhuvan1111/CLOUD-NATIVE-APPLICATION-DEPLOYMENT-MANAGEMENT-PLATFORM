package com.cloudops.platform.common.security;

import java.util.List;
import java.util.regex.Pattern;

public final class LogSanitizer {

    private static final List<Pattern> SECRET_PATTERNS = List.of(
            Pattern.compile("https://[^:@\\s]+:[^@\\s]+@"),
            Pattern.compile("ghp_[A-Za-z0-9]{20,}"),
            Pattern.compile("github_pat_[A-Za-z0-9_]{20,}"),
            Pattern.compile("gho_[A-Za-z0-9]{20,}"),
            Pattern.compile("AKIA[0-9A-Z]{16}"),
            Pattern.compile("(?i)bearer\\s+[A-Za-z0-9._-]+"),
            Pattern.compile("(?i)(token|password|secret|authorization)\\s*[:=]\\s*[^\\s,;\"']+")
    );

    private LogSanitizer() {}

    public static String scrub(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        String output = input;
        for (Pattern pattern : SECRET_PATTERNS) {
            if (pattern.pattern().startsWith("https://")) {
                output = pattern.matcher(output).replaceAll("https://***:***@");
            } else {
                output = pattern.matcher(output).replaceAll("[REDACTED]");
            }
        }
        return output;
    }
}
