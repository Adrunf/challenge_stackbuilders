package com.ec.app.microservices.entry;

import com.ec.app.microservices.entry.vo.EntryVO;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * Caches the unfiltered result of fetch + parse (see Caching in docs/business-rules.md).
 * A single key with {@code expireAfterWrite}: HN is hit at most once per TTL. A failed or empty
 * load caches nothing, so the next call tries HN again.
 */
@Component
public class EntryCache {

    private static final String KEY = "front-page";

    private final HackerNewsFetcher fetcher;
    private final Cache<String, List<EntryVO>> cache;

    @Autowired
    public EntryCache(HackerNewsFetcher fetcher, @Value("${hn.cache-ttl-seconds}") long ttlSeconds) {
        this(fetcher, Duration.ofSeconds(ttlSeconds), Ticker.systemTicker());
    }

    EntryCache(HackerNewsFetcher fetcher, Duration ttl, Ticker ticker) {
        this.fetcher = fetcher;
        this.cache = Caffeine.newBuilder()
                .expireAfterWrite(ttl)
                .ticker(ticker)
                .build();
    }

    /**
     * @return the unfiltered entries and whether this call fetched them ({@code LIVE}) or not ({@code CACHE})
     * @throws SourceUnavailableException   if HN cannot be fetched (propagated unchanged)
     * @throws UnexpectedContentException   if the page yields no entries
     */
    public CachedEntries get() {
        // Local to this call and set only by the thread that actually runs the loader.
        boolean[] loaded = {false};
        List<EntryVO> entries = cache.get(KEY, key -> {
            loaded[0] = true;
            List<EntryVO> parsed = HackerNewsParser.parse(fetcher.fetch());
            if (parsed.isEmpty()) {
                throw new UnexpectedContentException("HN page yielded no entries");
            }
            return List.copyOf(parsed);
        });
        return new CachedEntries(entries, loaded[0] ? EntrySource.LIVE : EntrySource.CACHE);
    }
}
