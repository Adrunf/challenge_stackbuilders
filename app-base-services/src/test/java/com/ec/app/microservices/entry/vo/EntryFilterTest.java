package com.ec.app.microservices.entry.vo;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static com.ec.app.microservices.entry.vo.EntryFilter.MORE_THAN_FIVE_WORDS;
import static com.ec.app.microservices.entry.vo.EntryFilter.NO_FILTER;
import static com.ec.app.microservices.entry.vo.EntryFilter.UP_TO_FIVE_WORDS;
import static org.assertj.core.api.Assertions.assertThat;

class EntryFilterTest {

    @Test
    void moreThanFiveWordsMatchesFromSix() {
        assertThat(MORE_THAN_FIVE_WORDS.matches(6)).isTrue();
        assertThat(MORE_THAN_FIVE_WORDS.matches(5)).isFalse();
    }

    @Test
    void upToFiveWordsMatchesUpToFive() {
        assertThat(UP_TO_FIVE_WORDS.matches(5)).isTrue();
        assertThat(UP_TO_FIVE_WORDS.matches(6)).isFalse();
        assertThat(UP_TO_FIVE_WORDS.matches(0)).isTrue();
    }

    @Test
    void wordCountFiltersAreComplementary() {
        IntStream.rangeClosed(0, 20).forEach(wordCount -> {
            long matching = java.util.stream.Stream.of(MORE_THAN_FIVE_WORDS, UP_TO_FIVE_WORDS)
                    .filter(filter -> filter.matches(wordCount))
                    .count();
            assertThat(matching).as("filters matching %d words", wordCount).isEqualTo(1);
        });
    }

    @Test
    void moreThanFiveWordsOrdersByCommentsDescending() {
        EntryVO low = new EntryVO(1, "low", 500, 10);
        EntryVO high = new EntryVO(2, "high", 1, 300);
        EntryVO mid = new EntryVO(3, "mid", 50, 120);

        assertThat(List.of(low, high, mid).stream().sorted(MORE_THAN_FIVE_WORDS.comparator()).toList())
                .containsExactly(high, mid, low);
    }

    @Test
    void upToFiveWordsOrdersByPointsDescending() {
        EntryVO low = new EntryVO(1, "low", 10, 500);
        EntryVO high = new EntryVO(2, "high", 300, 1);
        EntryVO mid = new EntryVO(3, "mid", 120, 50);

        assertThat(List.of(low, high, mid).stream().sorted(UP_TO_FIVE_WORDS.comparator()).toList())
                .containsExactly(high, mid, low);
    }

    @Test
    void tiesAreBrokenByRankAscending() {
        EntryVO rank3 = new EntryVO(3, "c", 100, 100);
        EntryVO rank1 = new EntryVO(1, "a", 100, 100);
        EntryVO rank2 = new EntryVO(2, "b", 100, 100);

        for (EntryFilter filter : EntryFilter.values()) {
            assertThat(List.of(rank3, rank1, rank2).stream().sorted(filter.comparator()).toList())
                    .as(filter.name())
                    .containsExactly(rank1, rank2, rank3);
        }
    }

    @Test
    void hasExactlyTheThreeFilters() {
        assertThat(EntryFilter.values()).containsExactly(MORE_THAN_FIVE_WORDS, UP_TO_FIVE_WORDS, NO_FILTER);
    }

    @Test
    void noFilterMatchesAnyWordCount() {
        for (int wordCount : new int[] {0, 5, 6, 100}) {
            assertThat(NO_FILTER.matches(wordCount)).as("%d words", wordCount).isTrue();
        }
    }

    @Test
    void noFilterOrdersByRankAscendingWhateverPointsAndComments() {
        EntryVO rank1 = new EntryVO(1, "a", 1, 1);
        EntryVO rank2 = new EntryVO(2, "b", 500, 900);
        EntryVO rank3 = new EntryVO(3, "c", 100, 5);

        assertThat(List.of(rank3, rank1, rank2).stream().sorted(NO_FILTER.comparator()).toList())
                .containsExactly(rank1, rank2, rank3);
    }
}
