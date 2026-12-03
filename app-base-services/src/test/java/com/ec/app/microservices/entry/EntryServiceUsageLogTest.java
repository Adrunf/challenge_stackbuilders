package com.ec.app.microservices.entry;

import com.ec.app.microservices.HackerNewsApplication;
import com.ec.app.microservices.entry.vo.EntryFilter;
import com.ec.app.microservices.entry.vo.EntryVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * {@link EntryService} with the real repository on a real PostgreSQL 17 and <b>no</b> surrounding test
 * transaction: rows are read through a separate JDBC connection, so they only show up if {@code save} committed
 * on its own. Only {@link EntryCache} is mocked (no network). No Spring profile is active, so no {@code .env}.
 */
@SpringBootTest(classes = HackerNewsApplication.class)
@Testcontainers
class EntryServiceUsageLogTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17");

    private static final EntryVO LONG = new EntryVO(1, "one two three four five six seven", 5, 10);
    private static final EntryVO SHORT = new EntryVO(2, "short title", 50, 1);

    @MockBean
    private EntryCache cache;

    @Autowired
    private IEntryService service;

    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void cleanUp() {
        jdbc.execute("TRUNCATE TABLE challenge_app.usage_log");
    }

    @Test
    void okRequestLeavesOneCommittedRow() {
        when(cache.get()).thenReturn(new CachedEntries(List.of(LONG, SHORT), EntrySource.LIVE));

        List<EntryVO> result = service.getEntries(EntryFilter.MORE_THAN_FIVE_WORDS, "203.0.113.7", "curl/8.0");

        assertThat(result).containsExactly(LONG);
        Map<String, Object> row = onlyRow();
        assertThat(row).containsEntry("filter_applied", "MORE_THAN_FIVE_WORDS")
                .containsEntry("source", "LIVE")
                .containsEntry("status", "OK")
                .containsEntry("result_count", 1)
                .containsEntry("client_ip", "203.0.113.7")
                .containsEntry("user_agent", "curl/8.0")
                .containsEntry("error_message", null);
        assertThat((Long) row.get("duration_ms")).isNotNegative();
    }

    @Test
    void failedRequestLeavesOneCommittedErrorRow() {
        SourceUnavailableException failure = new SourceUnavailableException("HN timeout", new RuntimeException());
        when(cache.get()).thenThrow(failure);

        assertThatThrownBy(() -> service.getEntries(EntryFilter.NO_FILTER, null, null)).isSameAs(failure);

        Map<String, Object> row = onlyRow();
        assertThat(row).containsEntry("filter_applied", "NO_FILTER")
                .containsEntry("source", null)
                .containsEntry("status", "ERROR")
                .containsEntry("result_count", null);
        assertThat((String) row.get("error_message")).startsWith("SourceUnavailableException");
    }

    private Map<String, Object> onlyRow() {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM challenge_app.usage_log");
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }
}
