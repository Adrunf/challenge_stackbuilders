package com.ec.app.microservices.entry;

import com.ec.app.microservices.entry.vo.EntryVO;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses the HN front page HTML into entries (see Scraping in docs/business-rules.md).
 */
public final class HackerNewsParser {

    private static final Logger LOG = LoggerFactory.getLogger(HackerNewsParser.class);

    private static final int MAX_ENTRIES = 30;

    private static final String ENTRY_ROW = "tr.athing";
    private static final String RANK = "span.rank";
    private static final String TITLE = ".titleline > a";

    private static final String SCORE = "span.score";
    private static final String SUBTEXT_LINKS = "a";

    private static final Pattern NON_DIGITS = Pattern.compile("\\D");
    // "1 comment", "1,234 comments"; HN puts a non-breaking space before the word
    private static final Pattern COMMENTS =
            Pattern.compile("(\\d[\\d,]*)\\s+comments?\\b", Pattern.UNICODE_CHARACTER_CLASS);

    private HackerNewsParser() {
    }

    public static List<EntryVO> parse(String html) {
        List<EntryVO> entries = new ArrayList<>();
        if (html == null || html.isBlank()) {
            return entries;
        }
        for (Element row : Jsoup.parse(html).select(ENTRY_ROW)) {
            if (entries.size() == MAX_ENTRIES) {
                break;
            }
            Optional<EntryVO> entry = parseEntry(row);
            if (entry.isPresent()) {
                entries.add(entry.get());
            } else {
                LOG.warn("Skipping HN row without a parseable rank or title (id={})", row.id());
            }
        }
        return entries;
    }

    private static Optional<EntryVO> parseEntry(Element row) {
        Element rankElement = row.selectFirst(RANK);
        Element titleElement = row.selectFirst(TITLE);
        if (rankElement == null || titleElement == null) {
            return Optional.empty();
        }
        String rankDigits = NON_DIGITS.matcher(rankElement.text()).replaceAll("");
        String title = titleElement.text().trim();
        if (rankDigits.isEmpty() || title.isEmpty()) {
            return Optional.empty();
        }
        Element subtext = row.nextElementSibling();
        return Optional.of(
                new EntryVO(Integer.parseInt(rankDigits), title, parsePoints(subtext), parseComments(subtext)));
    }

    /** Points live in the row after the athing row; job postings have none, so 0. */
    private static int parsePoints(Element subtext) {
        if (subtext == null) {
            return 0;
        }
        Element score = subtext.selectFirst(SCORE);
        if (score == null) {
            return 0;
        }
        String digits = NON_DIGITS.matcher(score.text()).replaceAll("");
        return digits.isEmpty() ? 0 : Integer.parseInt(digits);
    }

    /** The "N comments" link; "discuss" or no link means 0. */
    private static int parseComments(Element subtext) {
        if (subtext == null) {
            return 0;
        }
        for (Element link : subtext.select(SUBTEXT_LINKS)) {
            Matcher matcher = COMMENTS.matcher(link.text());
            if (matcher.find()) {
                return Integer.parseInt(matcher.group(1).replace(",", ""));
            }
        }
        return 0;
    }
}
