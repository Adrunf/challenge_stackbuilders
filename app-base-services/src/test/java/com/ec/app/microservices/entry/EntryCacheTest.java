package com.ec.app.microservices.entry;

import com.ec.app.microservices.entry.vo.EntryVO;
import com.github.benmanes.caffeine.cache.Ticker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Timeout(10)
class EntryCacheTest {

    private static final Duration TTL = Duration.ofSeconds(120);

    private final AtomicLong nanos = new AtomicLong();
    private final Ticker ticker = nanos::get;
    private HackerNewsFetcher fetcher;
    private EntryCache cache;
    private String html;

    @BeforeEach
    void setUp() throws IOException {
        try (InputStream in = EntryCacheTest.class.getResourceAsStream("/fixtures/hn-front-page.html")) {
            html = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        fetcher = mock(HackerNewsFetcher.class);
        when(fetcher.fetch()).thenReturn(html);
        cache = new EntryCache(fetcher, TTL, ticker);
    }

    private void advance(Duration d) {
        nanos.addAndGet(d.toNanos());
    }

    @Test
    void firstCallFetchesAndReturnsLive() {
        CachedEntries result = cache.get();

        assertThat(result.source()).isEqualTo(EntrySource.LIVE);
        assertThat(result.entries()).isEqualTo(HackerNewsParser.parse(html));
        verify(fetcher, times(1)).fetch();
    }

    @Test
    void secondCallWithinTtlReturnsCacheWithoutFetching() {
        CachedEntries first = cache.get();
        advance(Duration.ofSeconds(60));
        CachedEntries second = cache.get();

        assertThat(second.source()).isEqualTo(EntrySource.CACHE);
        assertThat(second.entries()).isEqualTo(first.entries());
        verify(fetcher, times(1)).fetch();
    }

    @Test
    void callJustBeforeTtlStillReturnsCache() {
        cache.get();
        advance(TTL.minusMillis(1));

        assertThat(cache.get().source()).isEqualTo(EntrySource.CACHE);
        verify(fetcher, times(1)).fetch();
    }

    @Test
    void callAfterTtlFetchesAgainAndReturnsLive() {
        cache.get();
        advance(TTL.plusMillis(1));

        assertThat(cache.get().source()).isEqualTo(EntrySource.LIVE);
        verify(fetcher, times(2)).fetch();
    }

    @Test
    void fetchFailureIsRethrownUnchangedAndNotCached() {
        SourceUnavailableException failure = new SourceUnavailableException("down", new IOException("boom"));
        when(fetcher.fetch()).thenThrow(failure);

        assertThatThrownBy(() -> cache.get()).isSameAs(failure);
        assertThatThrownBy(() -> cache.get()).isSameAs(failure);
        verify(fetcher, times(2)).fetch();
    }

    @Test
    void emptyPageThrowsUnexpectedContentAndIsNotCached() {
        when(fetcher.fetch()).thenReturn("   ", "<html><body>nothing here</body></html>");

        assertThatThrownBy(() -> cache.get()).isInstanceOf(UnexpectedContentException.class);
        assertThatThrownBy(() -> cache.get()).isInstanceOf(UnexpectedContentException.class);
        verify(fetcher, times(2)).fetch();
    }

    @Test
    void successAfterFailureReturnsLive() {
        when(fetcher.fetch())
                .thenThrow(new SourceUnavailableException("down", new IOException("boom")))
                .thenReturn(html);

        assertThatThrownBy(() -> cache.get()).isInstanceOf(SourceUnavailableException.class);
        CachedEntries result = cache.get();

        assertThat(result.source()).isEqualTo(EntrySource.LIVE);
        assertThat(result.entries()).isNotEmpty();
    }

    @Test
    void returnedListIsUnmodifiableAndAtMost30() {
        List<EntryVO> entries = cache.get().entries();

        assertThat(entries).hasSizeLessThanOrEqualTo(30);
        assertThatThrownBy(() -> entries.add(new EntryVO(1, "x", 0, 0)))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void cachedListIsUnfilteredAndInPageOrder() {
        List<EntryVO> expected = HackerNewsParser.parse(html);
        cache.get();

        List<EntryVO> cached = cache.get().entries();

        assertThat(cached).containsExactlyElementsOf(expected);
        assertThat(cached).extracting(EntryVO::rank).isSorted();
    }

    @Test
    void concurrentCallsOnColdCacheFetchOnce() throws Exception {
        int threads = 20;
        CountDownLatch release = new CountDownLatch(1);
        when(fetcher.fetch()).thenAnswer(inv -> {
            release.await(5, TimeUnit.SECONDS);
            return html;
        });
        CountDownLatch ready = new CountDownLatch(threads);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<CachedEntries>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    return cache.get();
                }));
            }
            ready.await(5, TimeUnit.SECONDS);
            release.countDown();

            int live = 0;
            for (Future<CachedEntries> f : futures) {
                if (f.get(5, TimeUnit.SECONDS).source() == EntrySource.LIVE) {
                    live++;
                }
            }
            assertThat(live).isEqualTo(1);
            verify(fetcher, times(1)).fetch();
        } catch (ExecutionException e) {
            throw new AssertionError(e);
        } finally {
            pool.shutdownNow();
        }
    }
}
