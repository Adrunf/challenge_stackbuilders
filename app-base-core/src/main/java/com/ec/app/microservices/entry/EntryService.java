package com.ec.app.microservices.entry;

import com.ec.app.microservices.entry.vo.EntryFilter;
import com.ec.app.microservices.entry.vo.EntryVO;
import com.ec.app.microservices.usage.IUsageLogRepository;
import com.ec.app.microservices.usage.UsageLogEntity;
import com.ec.app.microservices.usage.UsageStatus;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Orchestrates a request: get entries (cache or live) -> apply filter -> record usage -> return.
 * Not transactional: the usage row is saved by the repository in its own transaction.
 */
@Service
public class EntryService implements IEntryService {

    private final EntryCache cache;
    private final IUsageLogRepository usageLogRepository;
    private final Clock clock;

    public EntryService(EntryCache cache, IUsageLogRepository usageLogRepository, Clock clock) {
        this.cache = cache;
        this.usageLogRepository = usageLogRepository;
        this.clock = clock;
    }

    @Override
    public List<EntryVO> getEntries(EntryFilter filter, String clientIp, String userAgent) {
        Objects.requireNonNull(filter, "filter");
        Instant start = clock.instant();

        CachedEntries cached = cache.get();
        List<EntryVO> result = EntryFilterer.apply(cached.entries(), filter);
        record(start, filter, cached.source(), UsageStatus.OK, result.size(), null, clientIp, userAgent);
        return result;
    }

    private void record(Instant start, EntryFilter filter, EntrySource source, UsageStatus status,
                        Integer resultCount, String errorMessage, String clientIp, String userAgent) {
        long durationMs = Duration.between(start, clock.instant()).toMillis();
        usageLogRepository.save(UsageLogEntity.of(start, filter, source, status, resultCount, durationMs,
                errorMessage, clientIp, userAgent));
    }
}
