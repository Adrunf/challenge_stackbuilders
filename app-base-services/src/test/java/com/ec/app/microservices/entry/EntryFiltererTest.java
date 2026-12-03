package com.ec.app.microservices.entry;

import com.ec.app.microservices.entry.vo.EntryFilter;
import com.ec.app.microservices.entry.vo.EntryVO;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EntryFiltererTest {

    private static final String FIVE_WORDS = "one two three four five";
    private static final String SIX_WORDS = "one two three four five six";

    private static EntryVO entry(int rank, String title, int points, int comments) {
        return new EntryVO(rank, title, points, comments);
    }

    @Test
    void moreThanFiveWordsKeepsLongTitlesOrderedByCommentsDesc() {
        EntryVO fewComments = entry(1, SIX_WORDS, 500, 10);
        EntryVO short1 = entry(2, "short title", 900, 900);
        EntryVO manyComments = entry(3, SIX_WORDS, 1, 300);

        List<EntryVO> result = EntryFilterer.apply(
                List.of(fewComments, short1, manyComments), EntryFilter.MORE_THAN_FIVE_WORDS);

        assertThat(result).containsExactly(manyComments, fewComments);
    }

    @Test
    void upToFiveWordsKeepsShortTitlesOrderedByPointsDesc() {
        EntryVO lowPoints = entry(1, "short title", 10, 900);
        EntryVO longTitle = entry(2, SIX_WORDS, 900, 900);
        EntryVO highPoints = entry(3, "another short", 300, 1);

        List<EntryVO> result = EntryFilterer.apply(
                List.of(lowPoints, longTitle, highPoints), EntryFilter.UP_TO_FIVE_WORDS);

        assertThat(result).containsExactly(highPoints, lowPoints);
    }

    @Test
    void fiveWordTitleIsUpToFiveAndSixWordTitleIsMoreThanFive() {
        EntryVO five = entry(1, FIVE_WORDS, 1, 1);
        EntryVO six = entry(2, SIX_WORDS, 1, 1);
        List<EntryVO> entries = List.of(five, six);

        assertThat(EntryFilterer.apply(entries, EntryFilter.UP_TO_FIVE_WORDS)).containsExactly(five);
        assertThat(EntryFilterer.apply(entries, EntryFilter.MORE_THAN_FIVE_WORDS)).containsExactly(six);
    }

    @Test
    void equalCommentsAreOrderedByRankAscending() {
        EntryVO rank5 = entry(5, SIX_WORDS, 1, 20);
        EntryVO rank2 = entry(2, SIX_WORDS, 1, 20);
        EntryVO rank9 = entry(9, SIX_WORDS, 1, 20);

        assertThat(EntryFilterer.apply(List.of(rank5, rank9, rank2), EntryFilter.MORE_THAN_FIVE_WORDS))
                .containsExactly(rank2, rank5, rank9);
    }

    @Test
    void equalPointsAreOrderedByRankAscending() {
        EntryVO rank5 = entry(5, "short", 50, 1);
        EntryVO rank2 = entry(2, "short", 50, 1);
        EntryVO rank9 = entry(9, "short", 50, 1);

        assertThat(EntryFilterer.apply(List.of(rank5, rank9, rank2), EntryFilter.UP_TO_FIVE_WORDS))
                .containsExactly(rank2, rank5, rank9);
    }

    @Test
    void bothFiltersTogetherContainEveryEntryExactlyOnce() {
        List<EntryVO> entries = List.of(
                entry(1, SIX_WORDS, 10, 5),
                entry(2, FIVE_WORDS, 20, 6),
                entry(3, "- | &", 30, 7),
                entry(4, "This is - a self-explained example", 40, 8),
                entry(5, "seven words in this long title here", 50, 9));

        List<EntryVO> combined = new ArrayList<>(EntryFilterer.apply(entries, EntryFilter.MORE_THAN_FIVE_WORDS));
        combined.addAll(EntryFilterer.apply(entries, EntryFilter.UP_TO_FIVE_WORDS));

        assertThat(combined).containsExactlyInAnyOrderElementsOf(entries);
    }

    @Test
    void symbolOnlyTitleCountsAsZeroWordsAndGoesToUpToFive() {
        EntryVO symbols = entry(1, "- | &", 1, 1);
        List<EntryVO> entries = List.of(symbols);

        assertThat(EntryFilterer.apply(entries, EntryFilter.UP_TO_FIVE_WORDS)).containsExactly(symbols);
        assertThat(EntryFilterer.apply(entries, EntryFilter.MORE_THAN_FIVE_WORDS)).isEmpty();
    }

    @Test
    void nullOrEmptyEntriesReturnEmptyList() {
        assertThat(EntryFilterer.apply(null, EntryFilter.UP_TO_FIVE_WORDS)).isEmpty();
        assertThat(EntryFilterer.apply(List.of(), EntryFilter.MORE_THAN_FIVE_WORDS)).isEmpty();
    }

    @Test
    void nullFilterThrowsNullPointerException() {
        assertThatThrownBy(() -> EntryFilterer.apply(List.of(entry(1, "a", 1, 1)), null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> EntryFilterer.apply(null, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void resultIsUnmodifiable() {
        List<EntryVO> result = EntryFilterer.apply(
                List.of(entry(1, "short", 1, 1)), EntryFilter.UP_TO_FIVE_WORDS);

        assertThatThrownBy(() -> result.add(entry(2, "x", 1, 1)))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void inputListKeepsContentAndOrder() {
        List<EntryVO> input = new ArrayList<>(List.of(
                entry(1, SIX_WORDS, 1, 10),
                entry(2, "short", 99, 1),
                entry(3, SIX_WORDS, 1, 300)));
        List<EntryVO> snapshot = List.copyOf(input);

        EntryFilterer.apply(input, EntryFilter.MORE_THAN_FIVE_WORDS);
        EntryFilterer.apply(input, EntryFilter.UP_TO_FIVE_WORDS);

        assertThat(input).containsExactlyElementsOf(snapshot);
    }

    @Test
    void entriesAreReturnedUnchanged() {
        EntryVO original = entry(7, SIX_WORDS, 42, 13);

        List<EntryVO> result = EntryFilterer.apply(List.of(original), EntryFilter.MORE_THAN_FIVE_WORDS);

        assertThat(result).hasSize(1);
        assertThat(result.get(0)).isSameAs(original);
        assertThat(result.get(0)).isEqualTo(new EntryVO(7, SIX_WORDS, 42, 13));
    }

    @Test
    void noFilterKeepsEveryEntryInRankOrderEvenWhenInputIsNotSorted() {
        EntryVO rank1 = entry(1, SIX_WORDS, 1, 1);
        EntryVO rank2 = entry(2, "short", 900, 900);
        EntryVO rank3 = entry(3, "- | &", 50, 50);
        EntryVO rank4 = entry(4, FIVE_WORDS, 5, 5);

        List<EntryVO> result = EntryFilterer.apply(List.of(rank3, rank1, rank4, rank2), EntryFilter.NO_FILTER);

        assertThat(result).containsExactly(rank1, rank2, rank3, rank4);
    }

    @Test
    void noFilterReturnsTheSameInstances() {
        EntryVO original = entry(7, SIX_WORDS, 42, 13);

        List<EntryVO> result = EntryFilterer.apply(List.of(original), EntryFilter.NO_FILTER);

        assertThat(result).hasSize(1);
        assertThat(result.get(0)).isSameAs(original);
    }

    @Test
    void noFilterDoesNotModifyTheInputAndReturnsAnUnmodifiableList() {
        List<EntryVO> input = new ArrayList<>(List.of(
                entry(3, SIX_WORDS, 1, 10),
                entry(1, "short", 99, 1),
                entry(2, SIX_WORDS, 1, 300)));
        List<EntryVO> snapshot = List.copyOf(input);

        List<EntryVO> result = EntryFilterer.apply(input, EntryFilter.NO_FILTER);

        assertThat(input).containsExactlyElementsOf(snapshot);
        assertThatThrownBy(() -> result.add(entry(9, "x", 1, 1))).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void noFilterWithNullOrEmptyEntriesReturnsEmptyList() {
        assertThat(EntryFilterer.apply(null, EntryFilter.NO_FILTER)).isEmpty();
        assertThat(EntryFilterer.apply(List.of(), EntryFilter.NO_FILTER)).isEmpty();
    }

    @Test
    void noFilterEqualsTheUnionOfTheTwoWordCountFilters() {
        List<EntryVO> entries = List.of(
                entry(1, SIX_WORDS, 10, 5),
                entry(2, FIVE_WORDS, 20, 6),
                entry(3, "- | &", 30, 7),
                entry(4, "This is - a self-explained example", 40, 8),
                entry(5, "seven words in this long title here", 50, 9));

        List<EntryVO> union = new ArrayList<>(EntryFilterer.apply(entries, EntryFilter.MORE_THAN_FIVE_WORDS));
        union.addAll(EntryFilterer.apply(entries, EntryFilter.UP_TO_FIVE_WORDS));

        assertThat(EntryFilterer.apply(entries, EntryFilter.NO_FILTER))
                .containsExactlyInAnyOrderElementsOf(union);
    }
}
