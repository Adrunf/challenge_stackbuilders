package com.ec.app.microservices.usage;

import com.ec.app.microservices.entry.EntrySource;
import com.ec.app.microservices.entry.vo.EntryFilter;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Objects;

/**
 * One row per request to an entries endpoint, successful or not. Built only through {@link #of}, which enforces
 * the column limits so a caller cannot cause a failed INSERT.
 */
@Entity
@Table(name = "usage_log", schema = "challenge_app")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA
public class UsageLogEntity {

    static final int USER_AGENT_MAX = 255;
    static final int ERROR_MESSAGE_MAX = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "usage_log_id")
    private Long id;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "filter_applied", nullable = false)
    private EntryFilter filterApplied;

    /** Null if the fetch failed. */
    @Enumerated(EnumType.STRING)
    @Column(name = "source")
    private EntrySource source;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private UsageStatus status;

    /** Null on error. */
    @Column(name = "result_count")
    private Integer resultCount;

    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    @Column(name = "error_message", length = ERROR_MESSAGE_MAX)
    private String errorMessage;

    @Column(name = "client_ip", length = 45)
    private String clientIp;

    @Column(name = "user_agent", length = USER_AGENT_MAX)
    private String userAgent;

    /**
     * @throws NullPointerException if {@code requestedAt}, {@code filter} or {@code status} is null
     */
    public static UsageLogEntity of(Instant requestedAt, EntryFilter filter, EntrySource source, UsageStatus status,
                                    Integer resultCount, long durationMs, String errorMessage, String clientIp,
                                    String userAgent) {
        UsageLogEntity e = new UsageLogEntity();
        e.requestedAt = Objects.requireNonNull(requestedAt, "requestedAt");
        e.filterApplied = Objects.requireNonNull(filter, "filter");
        e.source = source;
        e.status = Objects.requireNonNull(status, "status");
        e.resultCount = resultCount;
        e.durationMs = durationMs;
        e.errorMessage = truncate(errorMessage, ERROR_MESSAGE_MAX);
        e.clientIp = clientIp;
        e.userAgent = truncate(userAgent, USER_AGENT_MAX);
        return e;
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
