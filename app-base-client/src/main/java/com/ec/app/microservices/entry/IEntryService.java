package com.ec.app.microservices.entry;

import com.ec.app.microservices.entry.vo.EntryFilter;
import com.ec.app.microservices.entry.vo.EntryVO;

import java.util.List;

/**
 * Returns the front-page entries for a filter and records the request in the usage log
 * (see Usage tracking in docs/business-rules.md).
 */
public interface IEntryService {

    /**
     * @param filter    the filter to apply (never null)
     * @param clientIp  caller IP, may be null
     * @param userAgent caller User-Agent, may be null
     * @return the filtered, ordered, unmodifiable list of entries
     * @throws SourceUnavailableException if HN cannot be fetched
     * @throws UnexpectedContentException if the page yields no entries
     */
    List<EntryVO> getEntries(EntryFilter filter, String clientIp, String userAgent);
}
