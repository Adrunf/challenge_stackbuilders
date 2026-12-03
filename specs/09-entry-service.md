# SPEC 09 — Entry service orchestration

> **Status:** Implemented
> **Depends on:** SPEC 01, SPEC 05, SPEC 06, SPEC 07, SPEC 08
> **Date:** 2026-12-02
> **Objective:** Add `IEntryService` / `EntryService`, which gets the entries from `EntryCache`, applies the requested `EntryFilter`, records exactly one `usage_log` row (also when the request fails) and returns the filtered list.

## Why this spec exists

Steps 3 to 8 produced the pieces (cache, filterer, usage repository) but nothing connects them. The controller (step 10) must stay free of logic, so the orchestration, the "one row per request, also on failure" rule and the "a logging failure must not break the response" rule (`docs/business-rules.md`, section 3) need a single tested home. SPEC 07 deliberately left those rules to this step.

## Scope

**In:**

- `IEntryService` in `app-base-client`, package `com.ec.app.microservices.entry`, with one method: `List<EntryVO> getEntries(EntryFilter filter, String clientIp, String userAgent)`.
- `EntryService` in `app-base-core`, package `com.ec.app.microservices.entry`, implementing it with `EntryCache`, `EntryFilterer`, `IUsageLogRepository` and a `Clock`.
- A `Clock` bean (`Clock.systemUTC()`) in `BaseAppConfiguration`, used for `requestedAt` and `duration_ms`.
- `@Transactional` on the base class `JPAQueryDslBaseRepository` so `save` commits on its own outside any other transaction (a first attempt on `UsageLogRepository` had no effect, see Decisions).
- Recording of one `usage_log` row for every call: `OK` rows and `ERROR` rows (any `RuntimeException` from the cache or the filterer).
- Swallowing and logging (SLF4J, level ERROR) any exception thrown while saving the row.
- Unit tests with Mockito and one integration test against PostgreSQL 17 (Testcontainers, as in SPEC 07).
- Update `docs/business-rules.md` (section 3) with the rules decided here.

**Out of scope (for future specs):**

- The controller, the three endpoints, extracting `clientIp` / `User-Agent` from `HttpServletRequest` and the mapping of exceptions to `502` / `500` in `GlobalExceptionHandler` (step 10).
- Exposing the `source` (`LIVE` / `CACHE`) in the API response; it is only stored in `usage_log`.
- Changes to `EntryCache`, `EntryFilterer`, `HackerNewsFetcher`, `HackerNewsParser`, `UsageLogEntity` or the Flyway migration.
- Retries, async logging, a queue or any buffering of usage rows.
- Read queries, statistics or retention of `usage_log`.
- Docker end-to-end verification (step 11).

## Data model

This feature introduces no new data structures. It reuses `EntryVO`, `EntryFilter` (SPEC 01, 08), `CachedEntries` / `EntrySource` (SPEC 06) and `UsageLogEntity` / `UsageStatus` (SPEC 07).

`app-base-client/src/main/java/com/ec/app/microservices/entry/IEntryService.java`:

```java
public interface IEntryService {
    /**
     * @throws SourceUnavailableException  if HN cannot be fetched
     * @throws UnexpectedContentException  if the page yields no entries
     */
    List<EntryVO> getEntries(EntryFilter filter, String clientIp, String userAgent);
}
```

`app-base-core/src/main/java/com/ec/app/microservices/entry/EntryService.java` (shape only):

```java
@Service
public class EntryService implements IEntryService {
    public EntryService(EntryCache cache, IUsageLogRepository usageLogRepository, Clock clock) { ... }
    // getEntries: requireNonNull(filter); start = clock.instant();
    //   try   { c = cache.get(); result = EntryFilterer.apply(c.entries(), filter);
    //           record(OK, c.source(), result.size(), null); return result; }
    //   catch (RuntimeException e) { record(ERROR, null, null, describe(e)); throw e; }
    // record: UsageLogEntity.of(start, filter, source, status, count, elapsedMs, message, clientIp, userAgent),
    //         save inside try/catch (RuntimeException) -> log.error(...), never rethrown
}
```

Rules (to be written in `docs/business-rules.md`, section 3):

- Flow per call: get entries (cache or live) -> apply filter -> record usage -> return the result.
- Exactly one row is saved per call that reaches the cache, with `status = OK` or `ERROR`.
- `OK` row: `source` is the `EntrySource` reported by the cache, `result_count` is the size of the filtered list (can be `0`), `error_message` is `null`.
- `ERROR` row: `source` is `null`, `result_count` is `null`, `error_message` is `"<ExceptionSimpleName>: <message>"` (only the class name if the message is `null`); the entity truncates it to 500 characters. No stack trace is ever stored.
- Any `RuntimeException` raised by the cache or the filterer is recorded and then rethrown unchanged (same instance); the service does not wrap or translate it.
- `requested_at` is `clock.instant()` taken at the start of the call; `duration_ms` is the time between that instant and the moment the row is built, in milliseconds.
- A failure while saving the row is logged at ERROR and swallowed: the caller still gets the filtered list (or the original exception on the error path).
- A `null` filter is a programming error: `NullPointerException` before anything else; no row is saved because `filter_applied` is `NOT NULL`.
- `clientIp` and `userAgent` are stored as received (`null` allowed); the entity already truncates `userAgent`.
- The returned list is the unmodifiable list produced by `EntryFilterer.apply`.

## Implementation plan

1. Add the `Clock` bean (`Clock.systemUTC()`) to `BaseAppConfiguration`. Verify: `./gradlew compileJava` compiles.
2. Add `@Transactional` to `JPAQueryDslBaseRepository`. Verify: `./gradlew :app-base-services:test` keeps `UsageLogPersistenceTest` green (Docker running). Step 7 proves it works outside a test transaction.
3. Create `IEntryService` in `app-base-client`. Verify: `./gradlew compileJava`.
4. Create `EntryService` in `app-base-core` with the success path: cache -> `EntryFilterer.apply` -> save `OK` row -> return. Verify: `./gradlew compileJava`.
5. Add the error path (record `ERROR`, rethrow the same exception) and the swallowing of save failures. Verify: `./gradlew compileJava`.
6. Create `EntryServiceTest` in `app-base-services/src/test/java/com/ec/app/microservices/entry/` (JUnit 5 + Mockito + AssertJ, fixed `Clock`, mocked `EntryCache` and `IUsageLogRepository`, `ArgumentCaptor<UsageLogEntity>`). Verify: `./gradlew :app-base-services:test` is green.
7. Create `EntryServiceUsageLogTest` in `app-base-services/src/test/java/com/ec/app/microservices/entry/` (`@SpringBootTest` + `@Testcontainers` + `postgres:17`, same setup as `UsageLogPersistenceTest` but **without** `@Transactional`; `EntryCache` replaced by `@MockBean`). Verify: `./gradlew :app-base-services:test` is green with Docker running.
8. Update `docs/business-rules.md`, section 3, with the rules above. Verify: `./gradlew build` is green.

## Acceptance criteria

- [x] `./gradlew build` finishes without errors (Docker running).
- [x] `getEntries(MORE_THAN_FIVE_WORDS, ...)` over a cache hit returns the same list as `EntryFilterer.apply(entries, MORE_THAN_FIVE_WORDS)` and saves one row with `status = OK`, `source = CACHE`, `filter_applied = MORE_THAN_FIVE_WORDS` and `result_count` equal to the list size.
- [x] When the cache reports `LIVE`, the saved row has `source = LIVE`.
- [x] The three `EntryFilter` values (`MORE_THAN_FIVE_WORDS`, `UP_TO_FIVE_WORDS`, `NO_FILTER`) each produce a row with their own name in `filter_applied`.
- [x] A filter that matches nothing returns an empty list and saves an `OK` row with `result_count = 0`.
- [x] When `EntryCache.get()` throws `SourceUnavailableException`, the same instance is rethrown and one row is saved with `status = ERROR`, `source = null`, `result_count = null` and `error_message` starting with `SourceUnavailableException`.
- [x] The same holds for `UnexpectedContentException` and for an unexpected `RuntimeException` (e.g. `IllegalStateException`).
- [x] If `IUsageLogRepository.save` throws on the success path, `getEntries` still returns the filtered list and does not throw.
- [x] If `IUsageLogRepository.save` throws on the error path, the original exception (not the persistence one) reaches the caller.
- [x] `getEntries(null, ...)` throws `NullPointerException` and saves no row.
- [x] `requested_at` equals the `Clock` instant at the start of the call and `duration_ms` equals the elapsed time of a controllable `Clock` in the unit test (no `Thread.sleep`).
- [x] `clientIp` and `userAgent` reach the saved row; `null` values are accepted.
- [x] Exactly one `save` per call in every case above (`verify(repository, times(1))`).
- [x] The integration test shows the row committed in PostgreSQL without a surrounding test transaction, with the expected `filter_applied`, `source`, `status` and `result_count`.
- [x] `EntryService` has no dependency on `HttpServletRequest` or any Spring web class.
- [x] `EntryCache`, `EntryFilterer`, `UsageLogEntity` and the Flyway migration are unchanged; no `build.gradle` changes.
- [x] `docs/business-rules.md`, section 3, documents the flow, the `OK` / `ERROR` row contents and the logging-failure rule.

## Decisions

- **Yes:** `getEntries` returns `List<EntryVO>`. The API contract (`docs/business-rules.md`, section 4) does not expose `source`, and it is already stored in the log.
- **No:** a result record with `entries` + `source`. It adds a type with no consumer.
- **Yes:** `clientIp` and `userAgent` as plain `String` parameters. The service stays free of Servlet types and is trivial to test; the controller (step 10) extracts them.
- **No:** `RequestInfo` record (a new type for two fields) and `RequestContextHolder` (couples business logic to the web layer).
- **Yes:** record every `RuntimeException`, then rethrow it unchanged. It satisfies "every error is still recorded" including unexpected `500`s, and leaves the HTTP mapping to `GlobalExceptionHandler`.
- **No:** recording only the two domain exceptions. Unexpected failures would leave no row, against the one-row-per-request rule.
- **Yes:** `IEntryService` in `client` even with one implementation. It is the project convention (`I*Service` in `client`, implementation in `core`) and lets the controller depend on the contract.
- **Yes:** inject a `Clock` for `requestedAt` and duration. Tests are deterministic and need no sleeping.
- **No:** `System.nanoTime()`. It is monotonic but cannot be controlled in tests.
- **Yes:** `@Transactional` on the base class `JPAQueryDslBaseRepository`. `save` runs in its own transaction, so a log failure cannot affect the request and the row is committed even though the service itself is not transactional. Found in step 7: the annotation on `UsageLogRepository` had no effect, because Spring looks for the class-level annotation on the class that declares the method and `save` is declared in the base class.
- **No:** `@Transactional` on `UsageLogRepository` only (it does not cover the inherited `save`), overriding `save` there (leaves `update` and `delete` without a transaction) and a `TransactionTemplate` in `EntryService` (moves the responsibility out of the repository).
- **No:** `@Transactional` on `EntryService`. The request touches no database data besides the log row; a service-wide transaction would be rolled back or marked rollback-only by a failed save.
- **Yes:** swallow save failures with `log.error(..., ex)`. It applies the business rule; the log holds the stack trace, the database never does.
- **Yes:** `error_message` is `"<SimpleName>: <message>"`. Short, useful for counting error types, truncated by the entity.
- **No:** persisting stack traces or the full exception chain.
- **Yes:** a `null` filter fails fast with `NullPointerException` and saves nothing. It is a caller bug and the column is `NOT NULL`.
- **Yes:** one extra integration test without a test transaction. Mockito alone cannot detect a missing transaction on `save`.
- **Yes:** tests in `app-base-services`, the only module with test dependencies (as in SPEC 01 to 08).

## Risks

| Risk | Mitigation |
| --- | --- |
| `save` fails with "no transaction in progress" when called outside a transaction | `@Transactional` on `JPAQueryDslBaseRepository` (step 2) and an integration test without `@Transactional` (step 7); that test is what caught the ineffective annotation on the subclass. |
| CGLIB proxy of `UsageLogRepository` breaks injection (class needs a no-arg constructor and is not `final`) | It already has a no-arg constructor and is not final; step 2 re-runs `UsageLogPersistenceTest`. |
| A slow database delays every response because the row is saved synchronously | Accepted for this challenge scope (one insert); async logging is out of scope and documented as a trade-off in the README (step 12). |
| `error_message` leaks internal details from exception messages | Only the class name and message are stored, never the stack trace; the entity truncates to 500 characters. Messages of the domain exceptions describe HN, not internals. |
| Swallowed save failures go unnoticed | They are logged at ERROR with the exception; no silent catch. |
| `duration_ms` excludes the HTTP layer time | By design: it measures the service call; documented in section 3 of the business rules. |

## What is **not** in this spec

- The controller, the endpoints, header / IP extraction and HTTP error mapping.
- Exposing `source` in the API.
- Changes to the cache, fetcher, parser, filterer or the `usage_log` schema.
- Async or buffered logging, retries, statistics.
- Docker end-to-end verification and the README.

Each of those goes in its own spec.
