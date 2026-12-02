package com.ec.app.microservices.entry;

import com.ec.app.microservices.entry.vo.EntryVO;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class HackerNewsParserTest {

    private static final String NBSP = " ";

    // Real HN markup: two consecutive <tr> per entry (athing row + subtext row).
    private static String entry(String rankText, String title, String subtextContent) {
        String rank = rankText == null ? "" : "<span class=\"rank\">" + rankText + "</span>";
        String titleCell = title == null ? ""
                : "<span class=\"titleline\"><a href=\"https://example.com\">" + title + "</a></span>";
        return "<tr class=\"athing\" id=\"1\"><td class=\"title\">" + rank + "</td>"
                + "<td class=\"title\">" + titleCell + "</td></tr>"
                + "<tr><td class=\"subtext\"><span class=\"subline\">" + subtextContent + "</span></td></tr>";
    }

    private static String page(String... entries) {
        return "<html><body><table>" + String.join("", entries) + "</table></body></html>";
    }

    private static String loadFixture() throws IOException {
        try (InputStream in = HackerNewsParserTest.class.getResourceAsStream("/fixtures/hn-front-page.html")) {
            assertThat(in).as("fixture hn-front-page.html").isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void realFrontPageYieldsThirtyEntriesInRankOrder() throws IOException {
        List<EntryVO> entries = HackerNewsParser.parse(loadFixture());

        assertThat(entries).hasSize(30);
        assertThat(entries).extracting(EntryVO::rank)
                .containsExactlyElementsOf(IntStream.rangeClosed(1, 30).boxed().toList());
    }

    @Test
    void realFrontPageEntriesAreWellFormed() throws IOException {
        List<EntryVO> entries = HackerNewsParser.parse(loadFixture());

        assertThat(entries).allSatisfy(e -> {
            assertThat(e.title()).isNotBlank();
            assertThat(e.points()).isGreaterThanOrEqualTo(0);
            assertThat(e.comments()).isGreaterThanOrEqualTo(0);
        });
    }

    @Test
    void parsesRankTitlePointsAndComments() {
        String html = page(entry("1.", "A title",
                "<span class=\"score\">123 points</span> by bob | <a href=\"item?id=1\">45" + NBSP + "comments</a>"));

        assertThat(HackerNewsParser.parse(html)).containsExactly(new EntryVO(1, "A title", 123, 45));
    }

    @Test
    void jobPostingWithoutScoreOrCommentsIsIncludedWithZeros() {
        String html = page(entry("3.", "Company is hiring", "<a href=\"item?id=3\">5 hours ago</a>"));

        assertThat(HackerNewsParser.parse(html)).containsExactly(new EntryVO(3, "Company is hiring", 0, 0));
    }

    @Test
    void discussLinkMeansZeroComments() {
        String html = page(entry("2.", "Fresh post",
                "<span class=\"score\">1 point</span> | <a href=\"item?id=2\">discuss</a>"));

        assertThat(HackerNewsParser.parse(html)).containsExactly(new EntryVO(2, "Fresh post", 1, 0));
    }

    @Test
    void singularCommentIsParsed() {
        String html = page(entry("1.", "T",
                "<span class=\"score\">10 points</span> | <a href=\"item?id=1\">1" + NBSP + "comment</a>"));

        assertThat(HackerNewsParser.parse(html).get(0).comments()).isEqualTo(1);
    }

    @Test
    void thousandsSeparatorInCommentsIsParsed() {
        String html = page(entry("1.", "T",
                "<span class=\"score\">10 points</span> | <a href=\"item?id=1\">1,234" + NBSP + "comments</a>"));

        assertThat(HackerNewsParser.parse(html).get(0).comments()).isEqualTo(1234);
    }

    @Test
    void plainSpaceBeforeCommentsWordIsAlsoParsed() {
        String html = page(entry("1.", "T",
                "<span class=\"score\">10 points</span> | <a href=\"item?id=1\">7 comments</a>"));

        assertThat(HackerNewsParser.parse(html).get(0).comments()).isEqualTo(7);
    }

    @Test
    void titleIsTrimmedAndKeptVerbatim() {
        String html = page(entry("1.", "  C++ &amp; node.js - fast  ", ""));

        assertThat(HackerNewsParser.parse(html).get(0).title()).isEqualTo("C++ & node.js - fast");
    }

    @Test
    void rowWithoutRankIsSkippedAndOthersKept() {
        String html = page(
                entry(null, "No rank", ""),
                entry("2.", "Good one", "<span class=\"score\">5 points</span>"));

        assertThat(HackerNewsParser.parse(html)).containsExactly(new EntryVO(2, "Good one", 5, 0));
    }

    @Test
    void rowWithoutTitleIsSkippedAndOthersKept() {
        String html = page(
                entry("1.", null, ""),
                entry("2.", "Good one", "<span class=\"score\">5 points</span>"));

        assertThat(HackerNewsParser.parse(html)).containsExactly(new EntryVO(2, "Good one", 5, 0));
    }

    @Test
    void moreThanThirtyEntriesAreCappedToTheFirstThirty() {
        String[] rows = IntStream.rangeClosed(1, 35)
                .mapToObj(i -> entry(i + ".", "Title " + i, ""))
                .toArray(String[]::new);

        List<EntryVO> entries = HackerNewsParser.parse(page(rows));

        assertThat(entries).hasSize(30);
        assertThat(entries.get(0).rank()).isEqualTo(1);
        assertThat(entries.get(29).rank()).isEqualTo(30);
    }

    @Test
    void nullEmptyAndMarkupFreeInputReturnEmptyList() {
        assertThat(HackerNewsParser.parse(null)).isEmpty();
        assertThat(HackerNewsParser.parse("")).isEmpty();
        assertThat(HackerNewsParser.parse("<html></html>")).isEmpty();
    }
}
