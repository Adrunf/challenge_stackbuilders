package com.ec.app.microservices.entry.vo;

/**
 * One Hacker News front-page entry. The parser guarantees the values; this record does not validate them.
 *
 * @param rank     position on the page, starting at 1
 * @param title    title text, trimmed and kept verbatim
 * @param points   score; 0 when the entry has none (e.g. job postings)
 * @param comments number of comments; 0 when absent or {@code discuss}
 */
public record EntryVO(int rank, String title, int points, int comments) {
}
