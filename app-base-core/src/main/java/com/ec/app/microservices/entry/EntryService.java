package com.ec.app.microservices.entry;

import com.ec.app.microservices.entry.vo.EntryFilter;
import com.ec.app.microservices.entry.vo.EntryVO;
import com.ec.app.microservices.usage.IUsageLogRepository;
import com.ec.app.microservices.usage.UsageLogEntity;
import com.ec.app.microservices.usage.UsageStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    private static final Logger LOG = LoggerFactory.getLogger(EntryService.class);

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

        CachedEntries cached;
        List<EntryVO> result;
        try {
            cached = cache.get();
            result = EntryFilterer.apply(cached.entries(), filter);
        } catch (RuntimeException e) {
            recordUsage(start, filter, null, UsageStatus.ERROR, null, describe(e), clientIp, userAgent);
            throw e;
        }
        recordUsage(start, filter, cached.source(), UsageStatus.OK, result.size(), null, clientIp, userAgent);
        return result;
    }

    /** "SimpleName: message" (just the name when there is no message); never a stack trace. */
    private static String describe(RuntimeException e) {
        String name = e.getClass().getSimpleName();
        return e.getMessage() == null ? name : name + ": " + e.getMessage();
    }

    /** Saves one usage row. A failure here is logged and swallowed: logging must not break the response. */
    private void recordUsage(Instant start, EntryFilter filter, EntrySource source, UsageStatus status,
                             Integer resultCount, String errorMessage, String clientIp, String userAgent) {
        try {
            long durationMs = Duration.between(start, clock.instant()).toMillis();
            usageLogRepository.save(UsageLogEntity.of(start, filter, source, status, resultCount, durationMs,
                    errorMessage, clientIp, userAgent));
        } catch (RuntimeException e) {
            LOG.error("Could not save usage_log row (filter={}, status={})", filter, status, e);
        }
    }
}
