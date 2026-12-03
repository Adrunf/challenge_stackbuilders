# SPEC 06 — Entry cache

> **Status:** Implemented
> **Depends on:** SPEC 03, SPEC 04
> **Date:** 2026-12-02
> **Objective:** Implement in `app-base-core` an `EntryCache` that wraps fetch + parse in a Caffeine cache (single key, 2-minute TTL) and returns the unfiltered entries together with their origin (`LIVE` or `CACHE`), without ever caching a failure or an empty page.

## Why this spec exists

HN asks for `Crawl-delay: 30` (see the README `robots.txt` note) and the API has no pagination or parameters, so every request would otherwise hit HN. The cache is the only thing that limits the request volume to at most one per TTL. It also has to tell the caller where the data came from, because `usage_log.source` (step 8) needs `LIVE | CACHE`. Returning that origin from the cache itself is the only reliable way; the service (step 9) cannot guess it afterwards.

## Scope

**In:**

- `EntryCache`: Spring `@Component` in `app-base-core`, package `com.ec.app.microservices.entry`, with `CachedEntries get()`.
- `CachedEntries`: record in `app-base-client`, package `com.ec.app.microservices.entry` (unfiltered entries + `EntrySource`).
- `EntrySource`: enum `LIVE`, `CACHE` in `app-base-client`, package `com.ec.app.microservices.entry`.
- `UnexpectedContentException`: unchecked exception in `app-base-client`, package `com.ec.app.microservices.entry`, thrown when the parsed list is empty.
- Caffeine dependency in the root `dependencyManagement` and in `app-base-core/build.gradle`.
- Property `hn.cache-ttl-seconds` (120) in `application.yaml`.
- Unit tests with a mocked `HackerNewsFetcher` and a Caffeine `Ticker` that moves the clock by hand (no real waiting, no network).
- Update `docs/business-rules.md` (section 1, Caching) only if the final behavior differs from what it says today.

**Out of scope (for future specs):**

- Applying filters (SPEC 05, already done) and chaining cache + filter (step 9).
- Recording usage and persistence (steps 8 and 9).
- Mapping `SourceUnavailableException` / `UnexpectedContentException` to `502` (step 10).
- Spring Cache abstraction (`@Cacheable`, `CacheManager`), Actuator or cache metrics.
- Background refresh, stale-while-revalidate, manual eviction endpoint or cache warm-up at startup.
- Distributed or multi-key caching.

## Data model

This feature introduces no persistent data. It adds one component, one record, one enum, one exception and one property.

`app-base-client/src/main/java/com/ec/app/microservices/entry/EntrySource.java`:

```java
public enum EntrySource { LIVE, CACHE }
```

`app-base-client/src/main/java/com/ec/app/microservices/entry/CachedEntries.java`:

```java
public record CachedEntries(List<EntryVO> entries, EntrySource source) { }
```

`app-base-client/src/main/java/com/ec/app/microservices/entry/UnexpectedContentException.java`:

```java
public class UnexpectedContentException extends RuntimeException {
    public UnexpectedContentException(String message) { /* ... */ }
}
```

`app-base-core/src/main/java/com/ec/app/microservices/entry/EntryCache.java`:

```java
@Component
public class EntryCache {
    @Autowired
    public EntryCache(HackerNewsFetcher fetcher,
                      @Value("${hn.cache-ttl-seconds}") long ttlSeconds) { /* ... */ }
    EntryCache(HackerNewsFetcher fetcher, Duration ttl, Ticker ticker) { /* package-private, for tests */ }
    public CachedEntries get() { /* ... */ }
}
```

`app-base-services/src/main/resources/application.yaml`:

```yaml
hn:
  cache-ttl-seconds: 120
```

Rules (from `docs/business-rules.md`, section 1, Caching):

- A single Caffeine `Cache<String, List<EntryVO>>` with one fixed key and `expireAfterWrite(ttl)`.
- `get()` uses `cache.get(key, loader)`; the loader runs `HackerNewsParser.parse(fetcher.fetch())`. The load is atomic, so concurrent requests on a cold or expired cache trigger one fetch.
- `source` is `LIVE` when the loader ran for this call and `CACHE` otherwise.
- The cached list is the **unfiltered** parsed list, stored as an unmodifiable copy (`List.copyOf`); `get()` returns that same instance in `CachedEntries.entries`.
- If the loader throws (`SourceUnavailableException` or any other exception), nothing is cached and the exception reaches the caller unchanged (no wrapping), so the next call tries HN again.
- If the parsed list is empty, the loader throws `UnexpectedContentException` and nothing is cached.
- No retries, no logging of the HTML, no filtering.

## Implementation plan

1. Add Caffeine (`com.github.ben-manes.caffeine:caffeine:3.1.8`) to the root `dependencyManagement` and `implementation 'com.github.ben-manes.caffeine:caffeine'` to `app-base-core/build.gradle`. Verify: `./gradlew :app-base-core:compileJava` compiles.
2. Create `EntrySource`, `CachedEntries` and `UnexpectedContentException` in `app-base-client`. Verify: `./gradlew :app-base-client:compileJava` compiles.
3. Add `hn.cache-ttl-seconds: 120` to `application.yaml`. Verify: `./gradlew compileJava`.
4. Create `EntryCache` with the two constructors and `get()` (single key, `expireAfterWrite`, loader, `LIVE` flag, empty-list guard). Verify: `./gradlew compileJava`.
5. Create `app-base-services/src/test/java/com/ec/app/microservices/entry/EntryCacheTest.java` (JUnit 5 + AssertJ + Mockito, no Spring). Verify: `./gradlew :app-base-services:test` is green.
6. Compare `docs/business-rules.md` section 1 (Caching) with the implemented behavior; update it in the same commit if they differ. Verify: `./gradlew build` is green.

## Acceptance criteria

- [x] `./gradlew build` finishes without errors.
- [x] The first `get()` calls the fetcher once and returns `source = LIVE` with the parsed entries.
- [x] A second `get()` within the TTL does not call the fetcher again, returns `source = CACHE` and the same list content.
- [x] After the ticker advances past the TTL, the next `get()` calls the fetcher again and returns `source = LIVE`.
- [x] A `get()` just before the TTL expires (TTL minus 1 ms) still returns `CACHE`.
- [x] When the fetcher throws `SourceUnavailableException`, `get()` throws the same exception instance and a later `get()` calls the fetcher again (the failure is not cached).
- [x] When the parsed list is empty (blank or markup-less HTML), `get()` throws `UnexpectedContentException` and a later `get()` calls the fetcher again.
- [x] A successful `get()` after a failed one returns `LIVE` and the failure leaves no stale entry.
- [x] The returned `entries` list is unmodifiable (`add` throws `UnsupportedOperationException`) and holds at most 30 entries.
- [x] Many concurrent `get()` calls on a cold cache call the fetcher exactly once.
- [x] The cached list is the unfiltered one: all parsed entries are returned, in page order.
- [x] `application.yaml` defines `hn.cache-ttl-seconds` with value `120`.
- [x] `EntryCache` does not import `EntryFilterer` or `EntryFilter`.
- [x] `EntryCacheTest` covers all previous criteria, passes with `./gradlew :app-base-services:test` and uses no real network or `Thread.sleep`.
- [x] Caffeine is the only new dependency; `app-base-client` and `app-base-vo` `build.gradle` files are unchanged.

## Decisions

- **Yes:** `get()` returns `CachedEntries(entries, source)`. The origin is known only where the cache hit or miss happens, and step 8 needs it for `usage_log.source`.
- **No:** returning only `List<EntryVO>`. The service could not tell `CACHE` from `LIVE` and the contract would change in step 9.
- **Yes:** Caffeine used directly with `cache.get(key, loader)`. The load is atomic, a thrown loader caches nothing, and a flag set inside the loader gives `LIVE` vs `CACHE` exactly.
- **No:** Spring Cache (`@Cacheable`, `CaffeineCacheManager`). It hides hit/miss, adds proxy behavior and cannot report the origin without extra code.
- **Yes:** `EntryCache` as a `@Component` wrapping fetch + parse. The fetcher stays network-only and the parser stays pure; this is the one place that chains them for the cached path.
- **No:** caching inside `HackerNewsFetcher`. It would cache raw HTML and mix network and cache concerns, against the SPEC 04 decision.
- **Yes:** empty parsed list throws `UnexpectedContentException` and is not cached. A broken page must not freeze the API for 2 minutes, and it prepares the "unexpected content" `502` of step 10.
- **No:** caching an empty list and letting the service decide. HN would not be retried until the TTL ends.
- **Yes:** the exception is created now, in `app-base-client`, next to `SourceUnavailableException`. Its HTTP mapping stays in step 10.
- **Yes:** TTL from `hn.cache-ttl-seconds` (default `120`, as in `docs/business-rules.md`). Tests use the package-private constructor with a `Ticker`, so the production constructor has no test-only parameters.
- **No:** `Thread.sleep` with a short real TTL. Slow and flaky; a manual `Ticker` is deterministic.
- **Yes:** `expireAfterWrite`. The TTL counts from the fetch, so HN is hit at most once per TTL even under constant traffic.
- **No:** `expireAfterAccess`. Constant traffic would keep the data alive forever.
- **Yes:** `List.copyOf` before caching. The list is shared between requests and must not be modifiable.
- **Yes:** `EntrySource`, `CachedEntries` and the exception in `app-base-client`. Contracts and model live there, and `UsageLogEntity` (step 8) will reuse `EntrySource`.
- **Yes:** tests in `app-base-services`, the only module with test dependencies (as in SPEC 01 to 05).

## Risks

| Risk | Mitigation |
| --- | --- |
| `LIVE` flag wrong under concurrency (a waiting thread reports `LIVE`) | The flag is local to each `get()` call and set only by the thread that actually runs the loader; covered by the concurrent test. |
| A transient HN failure is cached and serves errors for 2 minutes | Caffeine does not store a value when the loader throws; covered by the failure tests. |
| Cache TTL shorter than HN `Crawl-delay: 30` by misconfiguration | Default is 120 s; the value is documented in `docs/business-rules.md` and the README (step 12). |
| `Thread` blocked while another thread loads (up to the fetch timeout) | Accepted: `hn.timeout-ms` (10 s) bounds the wait and avoids duplicate fetches. |
| Caffeine version not managed by the BOM (root uses explicit versions) | Declared explicitly in the root `dependencyManagement`, the only place for versions. |

## What is **not** in this spec

- Filtering, persistence, service orchestration, controller or HTTP error mapping.
- Spring Cache abstraction, metrics, manual eviction or background refresh.
- The README or Docker verification.

Each of those goes in its own spec.
