package com.ec.app.microservices.usage;

import com.ec.app.microservices.entry.EntrySource;
import com.ec.app.microservices.entry.vo.EntryFilter;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class UsageLogEntityTest {

    private static final Instant NOW = Instant.parse("2026-12-02T10:15:30Z");

    @Test
    void cutsUserAgentTo255AndErrorMessageTo500() {
        UsageLogEntity row = UsageLogEntity.of(NOW, EntryFilter.UP_TO_FIVE_WORDS, null, UsageStatus.ERROR, null, 1L,
                "e".repeat(600), "203.0.113.7", "u".repeat(300));

        assertThat(row.getUserAgent()).hasSize(255).isEqualTo("u".repeat(255));
        assertThat(row.getErrorMessage()).hasSize(500).isEqualTo("e".repeat(500));
    }

    @Test
    void keepsShortAndExactLimitValuesUnchanged() {
        UsageLogEntity row = UsageLogEntity.of(NOW, EntryFilter.UP_TO_FIVE_WORDS, EntrySource.LIVE, UsageStatus.OK,
                3, 1L, "e".repeat(500), "::1", "curl/8.0");

        assertThat(row.getErrorMessage()).hasSize(500);
        assertThat(row.getUserAgent()).isEqualTo("curl/8.0");
        assertThat(row.getClientIp()).isEqualTo("::1");
    }

    @Test
    void keepsNullableFieldsNull() {
        UsageLogEntity row = UsageLogEntity.of(NOW, EntryFilter.UP_TO_FIVE_WORDS, null, UsageStatus.ERROR, null, 1L,
                null, null, null);

        assertThat(row.getSource()).isNull();
        assertThat(row.getResultCount()).isNull();
        assertThat(row.getErrorMessage()).isNull();
        assertThat(row.getClientIp()).isNull();
        assertThat(row.getUserAgent()).isNull();
    }

    @Test
    void rejectsNullRequestedAt() {
        assertThatNullPointerException().isThrownBy(() -> UsageLogEntity.of(null, EntryFilter.UP_TO_FIVE_WORDS,
                null, UsageStatus.OK, 1, 1L, null, null, null));
    }

    @Test
    void rejectsNullFilter() {
        assertThatNullPointerException().isThrownBy(() -> UsageLogEntity.of(NOW, null, null, UsageStatus.OK, 1, 1L,
                null, null, null));
    }

    @Test
    void rejectsNullStatus() {
        assertThatNullPointerException().isThrownBy(() -> UsageLogEntity.of(NOW, EntryFilter.UP_TO_FIVE_WORDS, null,
                null, 1, 1L, null, null, null));
    }
}
