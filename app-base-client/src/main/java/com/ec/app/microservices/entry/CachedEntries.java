package com.ec.app.microservices.entry;

import com.ec.app.microservices.entry.vo.EntryVO;

import java.util.List;

/**
 * Unfiltered front-page entries together with their origin.
 */
public record CachedEntries(List<EntryVO> entries, EntrySource source) {
}
