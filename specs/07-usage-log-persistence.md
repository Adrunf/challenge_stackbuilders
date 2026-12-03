# SPEC 07 — Usage log persistence

> **Status:** Implemented
> **Depends on:** SPEC 01, SPEC 06
> **Date:** 2026-12-02
> **Objective:** Persist one usage record per request by adding the Flyway migration `V1__create_usage_log.sql`, `UsageLogEntity`, `UsageStatus`, `IUsageLogRepository` and its QueryDSL implementation, verified against a real PostgreSQL 17 with Testcontainers.

## Why this spec exists

Every request to a filter endpoint must leave exactly one `usage_log` row, including failed ones (see `docs/business-rules.md`, section 3). The service (step 9) and the controller (step 10) need a ready, tested way to write that row. This spec delivers only the storage side: schema, mapping and `save`. Recording the row, swallowing logging failures and measuring duration belong to the orchestration step.

## Scope

**In:**

- Migration `app-base-services/src/main/resources/db/migration/V1__create_usage_log.sql` (schema `challenge_app`, table, indexes, CHECK constraints).
- `UsageStatus`: enum `OK`, `ERROR` in `app-base-client`, package `com.ec.app.microservices.usage`.
- `UsageLogEntity` in `app-base-client`, package `com.ec.app.microservices.usage`, with a static factory that truncates `userAgent` (255) and `errorMessage` (500) and sets `requestedAt`.
- `IUsageLogRepository` in `app-base-client`, package `com.ec.app.microservices.usage` (only `save`, inherited from `IQueryDslBaseRepository<UsageLogEntity>`).
- `UsageLogRepository` in `app-base-core`, package `com.ec.app.microservices.usage`, extending `JPAQueryDslBaseRepository<UsageLogEntity>`.
- Reuse of `EntrySource` (SPEC 06) and `EntryFilter` (SPEC 01) as enum columns.
- Datasource, Flyway and JPA wiring needed for the app and the tests to start (only what is missing).
- Testcontainers (PostgreSQL 17) integration test in `app-base-services`.
- Update `docs/business-rules.md` (section 3) only if the final behavior differs from what it says today.

**Out of scope (for future specs):**

- Building the row from a request, measuring `duration_ms`, extracting `client_ip` / `User-Agent` from the HTTP request (steps 9 and 10).
- Catching and logging a failure while saving ("a persistence failure must not break the API response"): it lives in `EntryService` (step 9).
- `IUsageLogService` or any service layer for usage.
- Read queries, statistics endpoint, retention or purge of old rows.
- Docker end-to-end verification (step 11).

## Data model

Migration `V1__create_usage_log.sql`, exactly as in `docs/business-rules.md`, section 3:

```sql
CREATE SCHEMA IF NOT EXISTS challenge_app;

CREATE TABLE challenge_app.usage_log (
    usage_log_id   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    requested_at   TIMESTAMPTZ  NOT NULL,
    filter_applied VARCHAR(30)  NOT NULL,
    source         VARCHAR(10),
    status         VARCHAR(10)  NOT NULL,
    result_count   INTEGER,
    duration_ms    BIGINT       NOT NULL,
    error_message  VARCHAR(500),
    client_ip      VARCHAR(45),
    user_agent     VARCHAR(255),
    CONSTRAINT ck_usage_log_status CHECK (status IN ('OK', 'ERROR')),
    CONSTRAINT ck_usage_log_source CHECK (source IN ('LIVE', 'CACHE'))
);

CREATE INDEX idx_usage_log_requested_at   ON challenge_app.usage_log (requested_at);
CREATE INDEX idx_usage_log_filter_applied ON challenge_app.usage_log (filter_applied);
```

`app-base-client/src/main/java/com/ec/app/microservices/usage/UsageStatus.java`:

```java
public enum UsageStatus { OK, ERROR }
```

`app-base-client/src/main/java/com/ec/app/microservices/usage/UsageLogEntity.java`:

```java
@Entity
@Table(name = "usage_log", schema = "challenge_app")
public class UsageLogEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "usage_log_id") private Long id;
    @Column(name = "requested_at", nullable = false) private Instant requestedAt;
    @Enumerated(EnumType.STRING) @Column(name = "filter_applied", nullable = false) private EntryFilter filterApplied;
    @Enumerated(EnumType.STRING) @Column(name = "source") private EntrySource source;          // null if the fetch failed
    @Enumerated(EnumType.STRING) @Column(name = "status", nullable = false) private UsageStatus status;
    @Column(name = "result_count") private Integer resultCount;                                  // null on error
    @Column(name = "duration_ms", nullable = false) private long durationMs;
    @Column(name = "error_message", length = 500) private String errorMessage;
    @Column(name = "client_ip", length = 45) private String clientIp;
    @Column(name = "user_agent", length = 255) private String userAgent;

    protected UsageLogEntity() { }                       // JPA
    public static UsageLogEntity of(Instant requestedAt, EntryFilter filter, EntrySource source,
                                    UsageStatus status, Integer resultCount, long durationMs,
                                    String errorMessage, String clientIp, String userAgent) { /* truncates */ }
    // getters only
}
```

`app-base-client/src/main/java/com/ec/app/microservices/usage/IUsageLogRepository.java`:

```java
public interface IUsageLogRepository extends IQueryDslBaseRepository<UsageLogEntity> { }
```

`app-base-core/src/main/java/com/ec/app/microservices/usage/UsageLogRepository.java`:

```java
@Repository
public class UsageLogRepository extends JPAQueryDslBaseRepository<UsageLogEntity> implements IUsageLogRepository {
    public UsageLogRepository() { super(UsageLogEntity.class); }
}
```

Rules:

- Enums are stored as strings (`EnumType.STRING`), never ordinals.
- `of(...)` cuts `userAgent` to 255 and `errorMessage` to 500 characters (null stays null), so no caller can break the column limits. `clientIp` is not truncated (45 fits IPv6).
- `of(...)` rejects `null` for `requestedAt`, `filter` and `status` with `NullPointerException` (the NOT NULL columns); `source`, `resultCount`, `errorMessage`, `clientIp` and `userAgent` accept `null`.
- `of(...)` does not enforce cross-field consistency (e.g. `ERROR` with `resultCount`); the service decides what to record. The DB CHECKs only guard `status` and `source`.
- `ddl-auto: validate` stays; the schema is created only by Flyway.
- `save` propagates any persistence exception unchanged.

## Implementation plan

1. Add Testcontainers to the root `dependencyManagement` (`org.testcontainers:postgresql`, `org.testcontainers:junit-jupiter`, `org.springframework.boot:spring-boot-testcontainers`) and as `testImplementation` in `app-base-services/build.gradle`. Verify: `./gradlew :app-base-services:compileTestJava` compiles.
2. Create `UsageStatus` and `UsageLogEntity` in `app-base-client`. Verify: `./gradlew compileJava` compiles and regenerates `QUsageLogEntity`.
3. Create `IUsageLogRepository` (client) and `UsageLogRepository` (core). Verify: `./gradlew compileJava`.
4. Create `V1__create_usage_log.sql` in `app-base-services/src/main/resources/db/migration/`. Check that datasource, Flyway (`schemas: challenge_app`) and entity scanning are configured in `application*.yaml` / `BaseAppConfiguration`; add only what is missing. Verify: `./gradlew :app-base-services:processResources`.
5. Create `UsageLogPersistenceTest` in `app-base-services/src/test/java/com/ec/app/microservices/usage/` (`@SpringBootTest` + `@Testcontainers` + `postgres:17` with `@ServiceConnection`, profile without `.env`). Verify: `./gradlew :app-base-services:test` is green with Docker running.
6. Create `UsageLogEntityTest` (plain JUnit 5 + AssertJ, no Spring) for `of(...)`: truncation and null rules. Verify: `./gradlew :app-base-services:test` is green.
7. Compare `docs/business-rules.md` section 3 with the implemented behavior; update it in the same commit if they differ. Verify: `./gradlew build` is green.

## Acceptance criteria

- [x] `./gradlew build` finishes without errors (Docker running).
- [x] Flyway applies `V1__create_usage_log.sql` on an empty PostgreSQL 17 and the Spring context starts with `ddl-auto: validate`.
- [x] Table `challenge_app.usage_log` has exactly the columns, types and nullability listed in `docs/business-rules.md`, section 3.
- [x] Indexes `idx_usage_log_requested_at` and `idx_usage_log_filter_applied` exist.
- [x] Saving a successful row (`LIVE`, `OK`, `result_count` set) and reading it back returns the same values, with a generated `usage_log_id`.
- [x] Saving a failed row (`source = null`, `ERROR`, `result_count = null`, `error_message` set) persists with those columns null.
- [x] `filter_applied`, `source` and `status` are stored as their names (`'MORE_THAN_FIVE_WORDS'`, `'LIVE'`, `'OK'`), verified with a native query.
- [x] `requested_at` round-trips as the same instant (UTC, `TIMESTAMPTZ`).
- [x] `UsageLogEntity.of(...)` cuts a 300-character `userAgent` to 255 and a 600-character `errorMessage` to 500; shorter or `null` values are unchanged.
- [ ] A row with `filter = NO_FILTER` (SPEC 08) is saved and read back with that value; the column has no CHECK on `filter_applied`, so all three `EntryFilter` names are valid. *Pending: `NO_FILTER` does not exist yet; `savesEveryEntryFilterValue` iterates `EntryFilter.values()` and covers it once SPEC 08 adds it.*
- [x] `of(...)` throws `NullPointerException` for `null` `requestedAt`, `filter` or `status`.
- [x] Inserting a row with `status = 'X'` or `source = 'X'` through native SQL is rejected by the CHECK constraints.
- [x] `UsageLogRepository` extends `JPAQueryDslBaseRepository` and implements `IUsageLogRepository`; no Spring Data repository interface is introduced.
- [x] `UsageLogPersistenceTest` and `UsageLogEntityTest` pass and use no `Thread.sleep` or network other than the Testcontainers PostgreSQL.
- [x] Testcontainers (pinned at 1.21.4, because 1.19.3 cannot talk to Docker 29) is the only new dependency (test scope); `app-base-client`, `app-base-core` and `app-base-vo` `build.gradle` files are unchanged.

## Decisions

- **Yes:** Testcontainers with PostgreSQL 17. It validates the migration, the CHECKs, `TIMESTAMPTZ` and `ddl-auto: validate` on the same engine as production.
- **No:** H2. It hides PostgreSQL differences (`GENERATED ALWAYS AS IDENTITY`, `TIMESTAMPTZ`, schema handling) that this spec exists to verify.
- **No:** tests against the `docker compose` database. They depend on local state and break in CI.
- **Yes:** package `usage` in `client` and `core`. It follows the CLAUDE.md convention of the same sub-package name per feature and keeps usage apart from scraping.
- **Yes:** reuse `EntrySource` and `EntryFilter` as entity field types. One definition of each value set; SPEC 06 already announced this reuse. `EntryFilter` has three values (`MORE_THAN_FIVE_WORDS`, `UP_TO_FIVE_WORDS`, `NO_FILTER`, see SPEC 08); all fit `VARCHAR(30)`.
- **Yes:** `UsageStatus` (`OK`, `ERROR`) as an enum, not a string or boolean, so the CHECK and the Java type match.
- **Yes:** static factory `UsageLogEntity.of(...)` that truncates. The column limits are an entity invariant; the service cannot forget them and cause a failed INSERT.
- **No:** an anemic entity with public setters and truncation in the service.
- **Yes:** `requestedAt` as `Instant`, supplied by the caller. The request start time is known by the service, not by the persistence layer, and the test is deterministic.
- **Yes:** no read methods now. Only `save` is required (business rules, section 3); queries come with the feature that needs them.
- **Yes:** `save` propagates exceptions; swallowing and logging the failure is done in the service (step 9), where the "must not break the response" rule is applied.
- **No:** a `UsageLogService` in this spec. It would be a pass-through over `save` with no behavior of its own.
- **Yes:** `GENERATED ALWAYS AS IDENTITY` with `GenerationType.IDENTITY`. Matches the table definition in the business rules.
- **Yes:** tests in `app-base-services`, the only module with test dependencies (as in SPEC 01 to 06).

## Risks

| Risk | Mitigation |
| --- | --- |
| Flyway `9.22.3` (declared in `app-base-services/build.gradle`) may not officially support PostgreSQL 17 | The Testcontainers test runs the migration on `postgres:17` and fails early; if it does, bump Flyway in the build and record it in the commit. |
| Tests need Docker; fail on a machine without it | Documented in the README (step 12); the failure is explicit (Testcontainers cannot find Docker), not a silent skip. |
| Entity scanning does not reach `app-base-client` (entities live outside the app module) | Step 4 verifies `BaseAppConfiguration` / `@EntityScan`; the persistence test fails if the entity is not found. |
| `ddl-auto: validate` mismatch between entity and migration | The context start in `UsageLogPersistenceTest` validates it; the column checks in the acceptance criteria back it up. |
| Truncation hides long `error_message` values | Accepted: the column is a short description by design (`VARCHAR(500)`); full stack traces must never be stored. |
| Testcontainers versions drift from the Spring Boot `3.2.0` pinned in the root | Versions are declared explicitly in the root `dependencyManagement`, the only place for versions. |

## What is **not** in this spec

- Building the usage row from a request, duration measurement, IP and `User-Agent` extraction.
- Handling a failure while saving the log.
- Service orchestration, controller, HTTP error mapping.
- Read queries, statistics, retention.
- Docker end-to-end verification, README.

Each of those goes in its own spec.
