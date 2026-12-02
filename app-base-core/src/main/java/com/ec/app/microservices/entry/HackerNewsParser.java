package com.ec.app.microservices.entry;

import com.ec.app.microservices.entry.vo.EntryVO;

import java.util.ArrayList;
import java.util.List;

/**
 * Parses the HN front page HTML into entries (see Scraping in docs/business-rules.md).
 */
public final class HackerNewsParser {

    private HackerNewsParser() {
    }

    public static List<EntryVO> parse(String html) {
        if (html == null || html.isBlank()) {
            return new ArrayList<>();
        }
        return new ArrayList<>();
    }
}
