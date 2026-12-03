package com.ec.app.microservices.entry;

import com.ec.app.microservices.entry.vo.EntryFilter;
import com.ec.app.microservices.entry.vo.EntryVO;
import com.ec.app.microservices.usage.IUsageLogRepository;
import com.ec.app.microservices.usage.UsageLogEntity;
import com.ec.app.microservices.usage.UsageStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EntryServiceTest {

    private static final Instant START = Instant.parse("2026-12-02T10:00:00Z");

    /** Long title (7 words), 10 comments. */
    private static final EntryVO LONG = new EntryVO(1, "one two three four five six seven", 5, 10);
    /** Short title (2 words), 50 points. */
    private static final EntryVO SHORT = new EntryVO(2, "short title", 50, 1);

    private EntryCache cache;
    private IUsageLogRepository repository;
    private StepClock clock;
    private EntryService service;

    @BeforeEach
    void setUp() {
        cache = mock(EntryCache.class);
        repository = mock(IUsageLogRepository.class);
        clock = new StepClock(START, 250);
        service = new EntryService(cache, repository, clock);
    }

    @Test
    void returnsTheFilteredListAndRecordsAnOkRowFromCache() {
        when(cache.get()).thenReturn(new CachedEntries(List.of(LONG, SHORT), EntrySource.CACHE));

        List<EntryVO> result = service.getEntries(EntryFilter.MORE_THAN_FIVE_WORDS, "10.0.0.1", "curl/8");

        assertThat(result).isEqualTo(EntryFilterer.apply(List.of(LONG, SHORT), EntryFilter.MORE_THAN_FIVE_WORDS));
        UsageLogEntity row = savedRow();
        assertThat(row.getStatus()).isEqualTo(UsageStatus.OK);
        assertThat(row.getSource()).isEqualTo(EntrySource.CACHE);
        assertThat(row.getFilterApplied()).isEqualTo(EntryFilter.MORE_THAN_FIVE_WORDS);
        assertThat(row.getResultCount()).isEqualTo(result.size());
        assertThat(row.getErrorMessage()).isNull();
    }

    @Test
    void recordsLiveWhenTheCacheReportsLive() {
        when(cache.get()).thenReturn(new CachedEntries(List.of(LONG, SHORT), EntrySource.LIVE));

        service.getEntries(EntryFilter.UP_TO_FIVE_WORDS, null, null);

        assertThat(savedRow().getSource()).isEqualTo(EntrySource.LIVE);
    }

    @Test
    void recordsTheNameOfEachFilter() {
        when(cache.get()).thenReturn(new CachedEntries(List.of(LONG, SHORT), EntrySource.CACHE));

        for (EntryFilter filter : EntryFilter.values()) {
            service.getEntries(filter, null, null);
        }

        ArgumentCaptor<UsageLogEntity> captor = ArgumentCaptor.forClass(UsageLogEntity.class);
        verify(repository, times(EntryFilter.values().length)).save(captor.capture());
        assertThat(captor.getAllValues()).extracting(UsageLogEntity::getFilterApplied)
                .containsExactly(EntryFilter.values());
    }

    @Test
    void aFilterThatMatchesNothingReturnsAnEmptyListAndRecordsZero() {
        when(cache.get()).thenReturn(new CachedEntries(List.of(SHORT), EntrySource.CACHE));

        List<EntryVO> result = service.getEntries(EntryFilter.MORE_THAN_FIVE_WORDS, null, null);

        assertThat(result).isEmpty();
        UsageLogEntity row = savedRow();
        assertThat(row.getStatus()).isEqualTo(UsageStatus.OK);
        assertThat(row.getResultCount()).isZero();
    }

    @Test
    void sourceUnavailableIsRecordedAndRethrownUnchanged() {
        SourceUnavailableException failure = new SourceUnavailableException("HN timeout", new RuntimeException());
        when(cache.get()).thenThrow(failure);

        assertThatThrownBy(() -> service.getEntries(EntryFilter.NO_FILTER, null, null)).isSameAs(failure);

        UsageLogEntity row = savedRow();
        assertThat(row.getStatus()).isEqualTo(UsageStatus.ERROR);
        assertThat(row.getSource()).isNull();
        assertThat(row.getResultCount()).isNull();
        assertThat(row.getErrorMessage()).startsWith("SourceUnavailableException");
    }

    @Test
    void unexpectedContentIsRecordedAndRethrownUnchanged() {
        UnexpectedContentException failure = new UnexpectedContentException("no entries");
        when(cache.get()).thenThrow(failure);

        assertThatThrownBy(() -> service.getEntries(EntryFilter.NO_FILTER, null, null)).isSameAs(failure);

        UsageLogEntity row = savedRow();
        assertThat(row.getStatus()).isEqualTo(UsageStatus.ERROR);
        assertThat(row.getErrorMessage()).isEqualTo("UnexpectedContentException: no entries");
    }

    @Test
    void anUnexpectedRuntimeExceptionIsRecordedAndRethrownUnchanged() {
        IllegalStateException failure = new IllegalStateException("boom");
        when(cache.get()).thenThrow(failure);

        assertThatThrownBy(() -> service.getEntries(EntryFilter.NO_FILTER, null, null)).isSameAs(failure);

        UsageLogEntity row = savedRow();
        assertThat(row.getStatus()).isEqualTo(UsageStatus.ERROR);
        assertThat(row.getErrorMessage()).isEqualTo("IllegalStateException: boom");
    }

    @Test
    void errorMessageIsJustTheClassNameWhenTheExceptionHasNoMessage() {
        when(cache.get()).thenThrow(new IllegalStateException());

        assertThatThrownBy(() -> service.getEntries(EntryFilter.NO_FILTER, null, null))
                .isInstanceOf(IllegalStateException.class);

        assertThat(savedRow().getErrorMessage()).isEqualTo("IllegalStateException");
    }

    @Test
    void aFailingSaveOnTheSuccessPathDoesNotBreakTheResponse() {
        when(cache.get()).thenReturn(new CachedEntries(List.of(LONG, SHORT), EntrySource.CACHE));
        doThrow(new IllegalStateException("db down")).when(repository).save(any());

        List<EntryVO> result = service.getEntries(EntryFilter.NO_FILTER, null, null);

        assertThat(result).containsExactly(LONG, SHORT);
        verify(repository, times(1)).save(any());
    }

    @Test
    void aFailingSaveOnTheErrorPathStillThrowsTheOriginalException() {
        SourceUnavailableException failure = new SourceUnavailableException("HN timeout", new RuntimeException());
        when(cache.get()).thenThrow(failure);
        doThrow(new IllegalStateException("db down")).when(repository).save(any());

        assertThatThrownBy(() -> service.getEntries(EntryFilter.NO_FILTER, null, null)).isSameAs(failure);

        verify(repository, times(1)).save(any());
    }

    @Test
    void aNullFilterFailsFastAndSavesNothing() {
        assertThatThrownBy(() -> service.getEntries(null, null, null)).isInstanceOf(NullPointerException.class);

        verify(repository, never()).save(any());
    }

    @Test
    void usesTheClockForRequestedAtAndDuration() {
        when(cache.get()).thenReturn(new CachedEntries(List.of(LONG), EntrySource.CACHE));

        service.getEntries(EntryFilter.NO_FILTER, null, null);

        UsageLogEntity row = savedRow();
        assertThat(row.getRequestedAt()).isEqualTo(START);
        assertThat(row.getDurationMs()).isEqualTo(250);
    }

    @Test
    void passesClientIpAndUserAgentToTheRow() {
        when(cache.get()).thenReturn(new CachedEntries(List.of(LONG), EntrySource.CACHE));

        service.getEntries(EntryFilter.NO_FILTER, "2001:db8::1", "Mozilla/5.0");

        UsageLogEntity row = savedRow();
        assertThat(row.getClientIp()).isEqualTo("2001:db8::1");
        assertThat(row.getUserAgent()).isEqualTo("Mozilla/5.0");
    }

    @Test
    void acceptsNullClientIpAndUserAgent() {
        when(cache.get()).thenReturn(new CachedEntries(List.of(LONG), EntrySource.CACHE));

        service.getEntries(EntryFilter.NO_FILTER, null, null);

        UsageLogEntity row = savedRow();
        assertThat(row.getClientIp()).isNull();
        assertThat(row.getUserAgent()).isNull();
    }

    /** Asserts exactly one save happened and returns the saved row. */
    private UsageLogEntity savedRow() {
        ArgumentCaptor<UsageLogEntity> captor = ArgumentCaptor.forClass(UsageLogEntity.class);
        verify(repository, times(1)).save(captor.capture());
        return captor.getValue();
    }

    /** Returns {@code start}, then {@code start + stepMs} on every later call: a deterministic clock. */
    private static final class StepClock extends Clock {
        private final Instant start;
        private final long stepMs;
        private boolean first = true;

        StepClock(Instant start, long stepMs) {
            this.start = start;
            this.stepMs = stepMs;
        }

        @Override
        public Instant instant() {
            if (first) {
                first = false;
                return start;
            }
            return start.plusMillis(stepMs);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
