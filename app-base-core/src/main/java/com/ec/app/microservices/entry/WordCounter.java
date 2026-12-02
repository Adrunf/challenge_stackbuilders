package com.ec.app.microservices.entry;

import java.util.regex.Pattern;

/**
 * Counts the words of an HN title (see Filtering in docs/business-rules.md).
 */
public final class WordCounter {

    private static final Pattern WHITESPACE = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);

    private static final Pattern LETTER_OR_DIGIT = Pattern.compile("[\\p{L}\\p{N}]");

    private WordCounter() {
    }

    public static int count(String title) {
        if (title == null || title.isBlank()) {
            return 0;
        }
        int count = 0;
        for (String token : WHITESPACE.split(title)) {
            if (LETTER_OR_DIGIT.matcher(token).find()) {
                count++;
            }
        }
        return count;
    }
}
