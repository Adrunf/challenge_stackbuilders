package com.ec.app.microservices.entry;

import com.ec.app.microservices.entry.vo.EntryFilter;
import com.ec.app.microservices.entry.vo.EntryVO;

import java.util.List;
import java.util.Objects;

/**
 * Applies an {@link EntryFilter} to a list of entries (see Filtering in docs/business-rules.md).
 * Never mutates its input: the cached list is shared between requests.
 */
public final class EntryFilterer {

    private EntryFilterer() {
    }

    /**
     * Keeps the entries whose title word count matches the filter, sorted with the filter's comparator.
     *
     * @return a new unmodifiable list; empty when {@code entries} is null or empty
     * @throws NullPointerException if {@code filter} is null
     */
    public static List<EntryVO> apply(List<EntryVO> entries, EntryFilter filter) {
        Objects.requireNonNull(filter, "filter");
        if (entries == null || entries.isEmpty()) {
            return List.of();
        }
        return entries.stream()
                .filter(entry -> filter.matches(WordCounter.count(entry.title())))
                .sorted(filter.comparator())
                .toList();
    }
}
