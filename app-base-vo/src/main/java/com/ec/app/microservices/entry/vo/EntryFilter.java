package com.ec.app.microservices.entry.vo;

import java.util.Comparator;

/**
 * The filters over entry titles, defined once so the service, the usage log and the tests share them:
 * the two complementary word-count filters ({@link #MORE_THAN_FIVE_WORDS}, {@link #UP_TO_FIVE_WORDS}) and
 * {@link #NO_FILTER}, which keeps every entry (the union of the other two).
 * The enum does not count words: the caller passes the count (computed by {@code WordCounter}).
 * Value names are stored as text in {@code usage_log.filter_applied}; do not rename them.
 */
public enum EntryFilter {

    /** Titles with more than 5 words, ordered by comments descending. */
    MORE_THAN_FIVE_WORDS {
        @Override
        public boolean matches(int wordCount) {
            return wordCount > WORD_THRESHOLD;
        }

        @Override
        public Comparator<EntryVO> comparator() {
            return Comparator.comparingInt(EntryVO::comments).reversed().thenComparingInt(EntryVO::rank);
        }
    },

    /** Titles with 5 words or fewer, ordered by points descending. */
    UP_TO_FIVE_WORDS {
        @Override
        public boolean matches(int wordCount) {
            return wordCount <= WORD_THRESHOLD;
        }

        @Override
        public Comparator<EntryVO> comparator() {
            return Comparator.comparingInt(EntryVO::points).reversed().thenComparingInt(EntryVO::rank);
        }
    },

    /** All entries, in page order (rank ascending). */
    NO_FILTER {
        @Override
        public boolean matches(int wordCount) {
            return true;
        }

        @Override
        public Comparator<EntryVO> comparator() {
            return Comparator.comparingInt(EntryVO::rank);
        }
    };

    private static final int WORD_THRESHOLD = 5;

    /** Whether a title with {@code wordCount} words belongs to this filter. */
    public abstract boolean matches(int wordCount);

    /** Result ordering; ties are broken by {@code rank} ascending. */
    public abstract Comparator<EntryVO> comparator();
}
