package com.ec.app.microservices.entry;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WordCounterTest {

    @Test
    void ignoresStandaloneDashesAndCountsHyphenatedWordAsOne() {
        assertThat(WordCounter.count("This is - a self-explained example")).isEqualTo(5);
    }

    @Test
    void nullEmptyAndBlankReturnZero() {
        assertThat(WordCounter.count(null)).isZero();
        assertThat(WordCounter.count("")).isZero();
        assertThat(WordCounter.count("   ")).isZero();
    }

    @Test
    void symbolOnlyTokensAreNotWords() {
        assertThat(WordCounter.count("- | – &")).isZero();
    }

    @Test
    void joinedTokensAreOneWord() {
        assertThat(WordCounter.count("C++ node.js self-explained")).isEqualTo(3);
    }

    @Test
    void multipleSpacesAndEdgesAreIgnored() {
        assertThat(WordCounter.count("  leading   and trailing  ")).isEqualTo(3);
    }

    @Test
    void nonBreakingSpaceSeparatesWords() {
        assertThat(WordCounter.count("one two")).isEqualTo(2);
    }

    @Test
    void unicodeLettersAndDigitsCount() {
        assertThat(WordCounter.count("Ünïcode 日本語 42")).isEqualTo(3);
    }
}
