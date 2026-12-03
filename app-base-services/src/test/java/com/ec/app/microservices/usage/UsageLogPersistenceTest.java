package com.ec.app.microservices.usage;

import com.ec.app.microservices.HackerNewsApplication;
import com.ec.app.microservices.entry.EntrySource;
import com.ec.app.microservices.entry.vo.EntryFilter;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs the Flyway migration on a real PostgreSQL 17 and checks the mapping of {@link UsageLogEntity}.
 * No Spring profile is active, so the datasource comes from the container and no {@code .env} is needed.
 * Each test runs in a transaction that is rolled back.
 */
@SpringBootTest(classes = HackerNewsApplication.class)
@Testcontainers
@Transactional
class UsageLogPersistenceTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17");

    // PostgreSQL TIMESTAMPTZ keeps microseconds
    private static final Instant NOW = Instant.parse("2026-12-02T10:15:30.123456Z");

    @Autowired
    private IUsageLogRepository repository;

    @PersistenceContext
    private EntityManager em;

    @Test
    void savesSuccessfulRowAndReadsItBack() {
        UsageLogEntity row = UsageLogEntity.of(NOW, EntryFilter.MORE_THAN_FIVE_WORDS, EntrySource.LIVE,
                UsageStatus.OK, 12, 340L, null, "203.0.113.7", "curl/8.0");

        UsageLogEntity found = saveAndReload(row);

        assertThat(found.getId()).isNotNull();
        assertThat(found.getRequestedAt()).isEqualTo(NOW);
        assertThat(found.getFilterApplied()).isEqualTo(EntryFilter.MORE_THAN_FIVE_WORDS);
        assertThat(found.getSource()).isEqualTo(EntrySource.LIVE);
        assertThat(found.getStatus()).isEqualTo(UsageStatus.OK);
        assertThat(found.getResultCount()).isEqualTo(12);
        assertThat(found.getDurationMs()).isEqualTo(340L);
        assertThat(found.getErrorMessage()).isNull();
        assertThat(found.getClientIp()).isEqualTo("203.0.113.7");
        assertThat(found.getUserAgent()).isEqualTo("curl/8.0");
    }

    @Test
    void savesFailedRowWithNullSourceAndResultCount() {
        UsageLogEntity row = UsageLogEntity.of(NOW, EntryFilter.UP_TO_FIVE_WORDS, null, UsageStatus.ERROR,
                null, 15L, "HN unavailable", null, null);

        UsageLogEntity found = saveAndReload(row);

        assertThat(found.getStatus()).isEqualTo(UsageStatus.ERROR);
        assertThat(found.getSource()).isNull();
        assertThat(found.getResultCount()).isNull();
        assertThat(found.getErrorMessage()).isEqualTo("HN unavailable");
    }

    @ParameterizedTest
    @EnumSource(EntryFilter.class)
    void savesEveryEntryFilterValue(EntryFilter filter) {
        UsageLogEntity found = saveAndReload(
                UsageLogEntity.of(NOW, filter, EntrySource.CACHE, UsageStatus.OK, 1, 1L, null, null, null));

        assertThat(found.getFilterApplied()).isEqualTo(filter);
    }

    @Test
    void storesEnumsAsTheirNames() {
        UsageLogEntity saved = saveAndReload(UsageLogEntity.of(NOW, EntryFilter.MORE_THAN_FIVE_WORDS,
                EntrySource.LIVE, UsageStatus.OK, 1, 1L, null, null, null));

        Object[] raw = (Object[]) em.createNativeQuery(
                        "SELECT filter_applied, source, status FROM challenge_app.usage_log WHERE usage_log_id = :id")
                .setParameter("id", saved.getId())
                .getSingleResult();

        assertThat(raw).containsExactly("MORE_THAN_FIVE_WORDS", "LIVE", "OK");
    }

    @Test
    void tableHasTheDocumentedColumns() {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery("""
                SELECT column_name, data_type, character_maximum_length, is_nullable
                FROM information_schema.columns
                WHERE table_schema = 'challenge_app' AND table_name = 'usage_log'
                """).getResultList();

        Map<String, String> actual = rows.stream().collect(Collectors.toMap(
                r -> (String) r[0],
                r -> r[1] + "/" + r[2] + "/" + r[3]));

        assertThat(actual).containsExactlyInAnyOrderEntriesOf(Map.ofEntries(
                Map.entry("usage_log_id", "bigint/null/NO"),
                Map.entry("requested_at", "timestamp with time zone/null/NO"),
                Map.entry("filter_applied", "character varying/30/NO"),
                Map.entry("source", "character varying/10/YES"),
                Map.entry("status", "character varying/10/NO"),
                Map.entry("result_count", "integer/null/YES"),
                Map.entry("duration_ms", "bigint/null/NO"),
                Map.entry("error_message", "character varying/500/YES"),
                Map.entry("client_ip", "character varying/45/YES"),
                Map.entry("user_agent", "character varying/255/YES")));
    }

    @Test
    void indexesExist() {
        @SuppressWarnings("unchecked")
        List<String> indexes = em.createNativeQuery(
                "SELECT indexname FROM pg_indexes WHERE schemaname = 'challenge_app' AND tablename = 'usage_log'")
                .getResultList();

        assertThat(indexes).contains("idx_usage_log_requested_at", "idx_usage_log_filter_applied");
    }

    @Test
    void checkConstraintRejectsUnknownStatus() {
        assertThatThrownBy(() -> insertRaw("'X'", "'LIVE'")).isInstanceOf(Exception.class)
                .hasMessageContaining("ck_usage_log_status");
    }

    @Test
    void checkConstraintRejectsUnknownSource() {
        assertThatThrownBy(() -> insertRaw("'OK'", "'X'")).isInstanceOf(Exception.class)
                .hasMessageContaining("ck_usage_log_source");
    }

    private UsageLogEntity saveAndReload(UsageLogEntity row) {
        repository.save(row);
        em.flush();
        em.clear();
        return em.find(UsageLogEntity.class, row.getId());
    }

    private void insertRaw(String status, String source) {
        em.createNativeQuery("""
                INSERT INTO challenge_app.usage_log (requested_at, filter_applied, source, status, duration_ms)
                VALUES (now(), 'NO_FILTER', %s, %s, 1)
                """.formatted(source, status)).executeUpdate();
    }
}
