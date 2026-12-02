# SPEC 04 — Hacker News fetcher

> **Status:** Implemented
> **Depends on:** SPEC 03
> **Date:** 2026-12-02
> **Objective:** Implement in `app-base-core` a `HackerNewsFetcher` that downloads the HN front page HTML with Jsoup (User-Agent and timeout from configuration) and maps every network or HTTP failure to a `SourceUnavailableException`, and record the `robots.txt` check in the README.

## Why this spec exists

Step 4 left the parser pure, so the fetcher is the only class that touches the network. It returns the raw HTML `String` and does not parse: the service (step 9) will chain `HackerNewsParser.parse(fetcher.fetch())`. This keeps network failures testable without valid HTML, and parsing testable without a network. The REST/UI layers never talk to the fetcher, so the future Angular page does not influence this contract.

## Scope

**In:**

- `HackerNewsFetcher`: Spring `@Component` in `app-base-core` with `String fetch()`.
- `SourceUnavailableException`: unchecked exception in `app-base-client`, package `com.ec.app.microservices.entry`.
- Configuration in `application.yaml`: `hn.url`, `hn.user-agent`, `hn.timeout-ms`.
- One manual `robots.txt` check with `curl`, recorded in `README.md`.
- Unit tests against a local `com.sun.net.httpserver.HttpServer` (no real network).
- Update `docs/business-rules.md` (section 1, Fetching) only if the final behavior differs from what it says today.

**Out of scope (for future specs):**

- Parsing the HTML (SPEC 03, already done) and chaining fetch + parse (step 9).
- Mapping the exception to `502` and the `GlobalExceptionHandler` change (step 10).
- Caching the result (step 7) and the `usage_log` record (steps 8 and 9).
- Retries, backoff or circuit breaking.
- Reading `robots.txt` at runtime.
- Fetching any URL other than the configured front page.
- The full README (step 12): only the `robots.txt` note is added now.

## Data model

This feature introduces no persistent data. It adds one component, one exception and three properties.

`app-base-core/src/main/java/com/ec/app/microservices/entry/HackerNewsFetcher.java`:

```java
@Component
public class HackerNewsFetcher {
    public HackerNewsFetcher(@Value("${hn.url}") String url,
                             @Value("${hn.user-agent}") String userAgent,
                             @Value("${hn.timeout-ms}") int timeoutMs) { /* ... */ }
    public String fetch() { /* ... */ }
}
```

`app-base-client/src/main/java/com/ec/app/microservices/entry/SourceUnavailableException.java`:

```java
public class SourceUnavailableException extends RuntimeException {
    public SourceUnavailableException(String message, Throwable cause) { /* ... */ }
}
```

`app-base-services/src/main/resources/application.yaml`:

```yaml
hn:
  url: https://news.ycombinator.com/
  user-agent: HNCrawlerChallenge/1.0
  timeout-ms: 10000
```

Rules (from `docs/business-rules.md`, section 1, Fetching):

- Every request sends the configured `User-Agent`.
- `timeout-ms` applies to the whole request (Jsoup `timeout`).
- Timeout, connection failure, any non-2xx status (including `429`) and any other `IOException` throw `SourceUnavailableException`; the cause is kept and the message is short.
- A 2xx response returns the body as a `String`; the method never returns `null`.
- The fetcher does no retry and no caching, and does not log the HTML.

## Implementation plan

1. Create `SourceUnavailableException` in `app-base-client`. Verify: `./gradlew :app-base-client:compileJava` compiles.
2. Add the `hn.*` properties to `application.yaml`. Verify: `./gradlew compileJava` compiles all modules.
3. Create `HackerNewsFetcher` with the constructor and `fetch()` using Jsoup (`userAgent`, `timeout`, status errors enabled) and the failure mapping. Verify: `./gradlew compileJava`.
4. Create `app-base-services/src/test/java/com/ec/app/microservices/entry/HackerNewsFetcherTest.java` (JUnit 5 + AssertJ, no Spring) with a local `HttpServer` on a free port. Verify: `./gradlew :app-base-services:test` is green.
5. Check `https://news.ycombinator.com/robots.txt` once with `curl` and an identifiable User-Agent, and add a `robots.txt` section to `README.md` with the result and the date. Verify: the README section exists and states whether `/` is allowed and any `Crawl-delay`.
6. Compare `docs/business-rules.md` section 1 (Fetching) with the implemented behavior and the `robots.txt` result; update it in the same commit if they differ. Verify: `./gradlew build` is green.

## Acceptance criteria

- [x] `./gradlew build` finishes without errors.
- [x] `SourceUnavailableException` is an unchecked exception in `app-base-client`.
- [x] `application.yaml` defines `hn.url`, `hn.user-agent` and `hn.timeout-ms` with the values `https://news.ycombinator.com/`, `HNCrawlerChallenge/1.0` and `10000`.
- [x] A local server answering `200` with an HTML body makes `fetch()` return exactly that body.
- [x] The local server receives the configured `User-Agent` header.
- [x] A `404`, a `500` and a `429` response each make `fetch()` throw `SourceUnavailableException`.
- [x] A server that answers slower than `timeoutMs` makes `fetch()` throw `SourceUnavailableException` within the test timeout.
- [x] A closed port (nobody listening) makes `fetch()` throw `SourceUnavailableException`.
- [x] The thrown exception keeps the original exception as its `cause`.
- [x] `HackerNewsFetcher` does not import or call `HackerNewsParser`.
- [x] `HackerNewsFetcherTest` covers all previous criteria, passes with `./gradlew :app-base-services:test` and uses no real network.
- [x] `README.md` has a `robots.txt` section with the check date and the result for `/`.
- [x] `app-base-core/build.gradle` has no new dependencies.

## Decisions

- **Yes:** `fetch()` returns the HTML `String`. The parser stays pure, the fetcher is the only network code and the service chains them.
- **No:** fetcher returning `List<EntryVO>`. It couples fetch and parse and makes each harder to test alone. The frontend consumes the REST API, so it does not need this.
- **Yes:** `@Component` with constructor injection of `url`, `userAgent` and `timeoutMs` via `@Value`. The URL can be replaced in tests without a mocking library.
- **No:** fixed constants in the class. The URL could not point to a local server and error cases would be hard to test for real.
- **Yes:** tests with the JDK `HttpServer` on a free port. Real HTTP, real timeouts, no new dependency, no real network.
- **No:** mocking `Jsoup.connect` with Mockito static. It is brittle and does not exercise real status or timeout handling.
- **Yes:** `SourceUnavailableException` as an unchecked exception in `app-base-client`, package `entry`. The service and the step 10 handler can catch it without the fetcher knowing about HTTP.
- **No:** throwing `ResponseStatusException(502)` from the fetcher. It would bring the web layer into scraping and take over step 10.
- **Yes:** all `IOException`s (timeout, non-2xx, connection, unsupported content) map to one exception. The API treats them all as "source unavailable" (`502`).
- **Yes:** `robots.txt` checked manually once and recorded in the README, as `CLAUDE.md` step 5 asks.
- **No:** reading `robots.txt` in code. More scope for one fixed URL, and it contradicts "check once".
- **No:** retries. A failed fetch is not cached and the next request tries again.

## Risks

| Risk | Mitigation |
| --- | --- |
| Timeout tests are slow or flaky | Use a short `timeoutMs` (a few hundred ms) and a handler that sleeps longer; stop the server in `@AfterEach`. |
| Jsoup returns non-2xx bodies without error if `ignoreHttpErrors` is on | Keep the default (`false`) so `HttpStatusException` is thrown; covered by the 404, 500 and 429 tests. |
| `@Value` properties missing at runtime | The three keys live in the common `application.yaml`, so every profile has them. |
| `robots.txt` disallows the front page | Stop and record it; the scraping approach would need to be revisited before continuing. |
| HN rate-limits the app (`429`) | Handled as `SourceUnavailableException`; the cache in step 7 limits request volume. |

## What is **not** in this spec

- Parsing, caching, filtering, persistence, service, controller or error mapping to HTTP.
- Retries, backoff or runtime `robots.txt` handling.
- The full README or the Docker verification.

Each of those goes in its own spec.
