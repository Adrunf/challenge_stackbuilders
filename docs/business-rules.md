# Business rules

Source of truth for the behavior of the application. Update this file in the same commit as any behavior change.

1. [Scraping](#1-scraping)
2. [Filtering](#2-filtering)
3. [Usage tracking](#3-usage-tracking)
4. [API](#4-api)

---

## 1. Scraping

### Source
- URL: `https://news.ycombinator.com/` (front page only, no link following).
- Only the **first 30 entries** in page order are kept. If the page has fewer, return what exists.

### Extracted fields
| Field | Source in HN markup | Rule |
|---|---|---|
| `rank` | `span.rank` of the `tr.athing` row | Integer; trailing `.` removed (`"1."` -> `1`) |
| `title` | `.titleline > a` text of the `tr.athing` row | Trimmed; kept verbatim (symbols included) |
| `points` | `span.score` in the **next** `<tr>` (subtext row) | Integer from `"123 points"`; **0 if absent** (job postings have no score) |
| `comments` | the link in the subtext row ending in `comments` / `comment` | Integer; **0 if the link says `discuss` or is absent** |

An entry spans **two consecutive `<tr>`**: the `athing` row (rank, title) and the following row (points, comments). Pair each `athing` row with its immediately following row.

### Edge cases
- Job postings (no points, no comments): included, with `points = 0`, `comments = 0`.
- `1 comment` (singular) and `1,234 comments` (thousands separator; HN uses a non-breaking space before the word) must parse correctly.
- A row that cannot be parsed (missing rank or title) is skipped and logged at WARN; it does not fail the whole request.
- Entries are taken in page order and capped at 30. Never request the second page to fill the gap.
- If no entry at all can be parsed, treat it as a markup change (see [API errors](#errors)).

### Fetching
- `HackerNewsFetcher` only downloads the HTML (it does not parse). `url`, `User-Agent` and timeout come from `hn.url`, `hn.user-agent` and `hn.timeout-ms` in `application.yaml`.
- Send an identifiable `User-Agent` (`HNCrawlerChallenge/1.0`) and a connect/read timeout (10 s, a single Jsoup timeout).
- Respect `robots.txt`: checked once (2026-12-02), the front page is allowed; the result is documented in the README. `robots.txt` also sets `Crawl-delay: 30`, which the 2-minute cache below satisfies (at most one request per 120 s).
- HTTP failures (timeout, connection failure, non-2xx, 429) surface as a `SourceUnavailableException` (mapped to `502` in [API errors](#errors)) and are recorded in the usage log with `status = ERROR`. There are no retries.

### Caching
- The parsed list of 30 entries is cached in memory (Caffeine) with a **TTL of 2 minutes**, single key.
- Purpose: never hit HN more than once per TTL regardless of API traffic, and faster responses.
- The cache stores the **unfiltered** list; filters are applied on every request over the cached list.
- Whether a response came from the cache or from a live fetch is recorded as `source = CACHE | LIVE`.
- The TTL is `hn.cache-ttl-seconds` (default `120`) and counts from the fetch (`expireAfterWrite`), so HN is hit at most once per TTL even under constant traffic.
- Concurrent requests on a cold or expired cache trigger a single fetch; only the call that actually fetched reports `LIVE`.
- A failed fetch is not cached: the `SourceUnavailableException` reaches the caller unchanged and the next request tries HN again.
- A page that parses to **zero entries** is not cached either: it raises `UnexpectedContentException` (mapped to `502` in [API errors](#errors)), so a broken page cannot freeze the API for the whole TTL.

---

## 2. Filtering

### Word counting
- Split the title on **whitespace**.
- A token counts as a word if it contains **at least one letter or digit** (Unicode-aware: `\p{L}` or `\p{N}`).
- Tokens made only of symbols/punctuation (`-`, `|`, `–`, `&`) are **not** words.
- Hyphenated or otherwise joined tokens (`self-explained`, `C++`, `node.js`) are **one** word.
- Example: `"This is - a self-explained example"` -> tokens `This, is, -, a, self-explained, example` -> **5 words**.
- Empty or blank title -> 0 words.

### The filters
Defined once in the `EntryFilter` enum; each value carries its predicate and its ordering, so service, usage log and tests all reuse the same definition.

| `EntryFilter` | Condition on title word count | Ordering |
|---|---|---|
| `MORE_THAN_FIVE_WORDS` | `> 5` | `comments` **descending** |
| `UP_TO_FIVE_WORDS` | `<= 5` | `points` **descending** |
| `NO_FILTER` | any (keeps every entry) | `rank` **ascending** (page order) |

- The two word-count filters are **complementary**: every entry belongs to exactly one of them. `NO_FILTER` returns the union of both.
- Ties are broken by `rank` ascending (stable and deterministic).
- Descending order is a design decision (most popular first); it is stated in the README.
- Filters operate over the 30 scraped entries only; they never trigger a second fetch.
- Returned entries keep all four fields (`rank`, `title`, `points`, `comments`).

---

## 3. Usage tracking

Every request to a filter endpoint produces **exactly one** `usage_log` row, including failed requests. A persistence failure while logging must not break the API response (log the error and continue).

### Table `challenge_app.usage_log` (Flyway `V1__create_usage_log.sql`)

| Column | Type | Null | Description |
|---|---|---|---|
| `usage_log_id` | `BIGINT GENERATED ALWAYS AS IDENTITY` | no | Primary key |
| `requested_at` | `TIMESTAMPTZ` | no | When the request was received (UTC) |
| `filter_applied` | `VARCHAR(30)` | no | `EntryFilter` name: `MORE_THAN_FIVE_WORDS`, `UP_TO_FIVE_WORDS` or `NO_FILTER` |
| `source` | `VARCHAR(10)` | yes | `LIVE` (fetched from HN) or `CACHE`; null if the fetch failed |
| `status` | `VARCHAR(10)` | no | `OK` or `ERROR` |
| `result_count` | `INTEGER` | yes | Number of entries returned; null on error |
| `duration_ms` | `BIGINT` | no | Processing time of the service call |
| `error_message` | `VARCHAR(500)` | yes | Short error description when `status = ERROR` |
| `client_ip` | `VARCHAR(45)` | yes | Caller IP (fits IPv6) |
| `user_agent` | `VARCHAR(255)` | yes | Caller `User-Agent`, truncated |

Indexes: `idx_usage_log_requested_at (requested_at)`, `idx_usage_log_filter_applied (filter_applied)`.
Constraints: `CHECK (status IN ('OK','ERROR'))`, `CHECK (source IN ('LIVE','CACHE'))`.

The migration must also run `CREATE SCHEMA IF NOT EXISTS challenge_app`.

### Mapping
- `UsageLogEntity` maps `challenge_app.usage_log`; enums are stored as strings (`@Enumerated(EnumType.STRING)`), never ordinals.
- Repository: `IUsageLogRepository` (client) + QueryDSL implementation extending `JPAQueryDslBaseRepository` (core, `@Transactional`); only `save` is required.

### Recording (`EntryService`)
- Flow per call: get entries (cache or live) -> apply the filter -> record usage -> return the filtered list.
- Exactly one row is saved per call, with `status = OK` or `ERROR`. The row is saved by the repository in its own transaction (`@Transactional` on `JPAQueryDslBaseRepository`); `EntryService` itself is not transactional.
- `OK` row: `source` is what the cache reports (`LIVE` or `CACHE`), `result_count` is the size of the filtered list (can be `0`), `error_message` is null.
- `ERROR` row: any `RuntimeException` from the cache or the filter is recorded and rethrown unchanged. `source` and `result_count` are null; `error_message` is `"<ExceptionSimpleName>: <message>"` (only the class name when there is no message), truncated to 500 characters. Stack traces are never stored.
- `requested_at` is the instant at the start of the call; `duration_ms` is the time from then until the row is built (the service call, not the HTTP layer).
- A failure while saving the row is logged at ERROR and swallowed: the caller still gets the filtered list, or the original exception on the error path.
- A `null` filter is a programming error: `NullPointerException` and no row (`filter_applied` is `NOT NULL`).
- `client_ip` and `user_agent` are stored as received (`null` allowed); the entity truncates `user_agent`.

### Why PostgreSQL
Already part of the base stack and Docker setup; gives durable, queryable usage data (counts per filter, cache hit ratio, latency) at no extra infrastructure cost.

---

## 4. API

Base path `/entries`, port `8081`. All `/entries*` responses use the `Response<T>` envelope (`data`, `message`, `code`). The only exception is `GET /actuator/health` (see [Health check](#health-check)).

### Endpoints
| Method | Path | Filter | Returns |
|---|---|---|---|
| GET | `/entries/long-titles` | `MORE_THAN_FIVE_WORDS` | Entries with title > 5 words, ordered by comments desc |
| GET | `/entries/short-titles` | `UP_TO_FIVE_WORDS` | Entries with title <= 5 words, ordered by points desc |
| GET | `/entries` | `NO_FILTER` | All entries (up to 30), in page order (rank asc) |

No request parameters; every endpoint is `GET`. Each endpoint maps to one `EntryFilter`; the controller contains no filtering logic: it calls `IEntryService` and wraps the result.

### Response
Success: HTTP `200` with `{ data: [...], message: "OK", code: 200 }`. `data` is a list of `{ rank, title, points, comments }` in the order returned by the service (it can be an empty list). `code` repeats the HTTP status.

### Client data
- `client_ip` is `request.getRemoteAddr()`. `X-Forwarded-For` is ignored on purpose: the client controls it and could write arbitrary IPs into `usage_log`. Behind a reverse proxy the stored IP would be the proxy's.
- `user_agent` is the `User-Agent` header (`null` when absent).
- The `usage_log` row is written by `EntryService`, not by the controller.

### Errors
Every error response uses the same envelope: `{ data: null, message, code }`, where `code` equals the HTTP status. No stack trace, exception class or exception message of the domain or unexpected exceptions is ever sent to the client.

| Situation | HTTP status | `message` |
|---|---|---|
| HN unreachable / timeout / 429 / non-2xx | `502 Bad Gateway` | Source unavailable |
| HN markup changed, nothing parseable | `502 Bad Gateway` | Source returned unexpected content |
| Unexpected internal error | `500 Internal Server Error` | Generic error |
| Error raised by Spring MVC itself (unknown path, wrong method, unsupported media type, malformed request) | Its own status (`404`, `405`, `415`, `400`, ...) | The problem detail when Spring provides one, otherwise the HTTP reason phrase |

Errors are handled centrally in `GlobalExceptionHandler`, which extends `ResponseEntityExceptionHandler` so Spring MVC errors keep their status instead of becoming `500`. Unexpected exceptions are logged at ERROR with their stack trace on the server only. Every error that reaches the service is still recorded in `usage_log` (see [Usage tracking](#3-usage-tracking)).

### Health check
- `GET /actuator/health` (Spring Boot Actuator) is the only Actuator endpoint exposed (`management.endpoints.web.exposure.include: health`); every other Actuator path answers `404`.
- It answers `200 {"status":"UP"}` when the app and the database are reachable and `503 {"status":"DOWN"}` otherwise. With the database stopped, the `503` takes about 30 s, the default Hikari connection timeout.
- It is an operational endpoint, not part of the `/entries` API: it does not use the `Response<T>` envelope and never writes a `usage_log` row (`EntryService` is not called).

### Running in Docker
- `docker compose up --build` starts PostgreSQL 17, the app (`app` waits for `db` to be healthy) and the UI (`web`, on port `3000`). The `Dockerfile` builds the JAR itself, so no JDK or prebuilt JAR is needed on the host.
- The `docker` profile reads `POSTGRES_DB`, `POSTGRES_USER` and `POSTGRES_PASSWORD` from environment variables set by compose (interpolated from `.env`); it does not read `.env` itself (`spring.config.import` exists only in the `dev` profile). `.env.example` lists the variables; `.env` is never committed nor copied into the image (`.dockerignore`).

### Web UI
- One React page in `web/` (Vite + TypeScript), served by nginx on `http://localhost:3000` (`web` service). nginx forwards `/entries` unchanged to `app:8081`, so the browser uses a single origin and the backend needs no CORS. In development, `npm run dev` (port `5173`) does the same with the Vite proxy.
- Three buttons call `/entries/long-titles`, `/entries/short-titles` and `/entries`. The UI shows the list exactly as returned (no filtering, counting or sorting) and the states idle, loading (buttons disabled), success, empty and error.
- On an error response the UI shows the envelope `message`; on a network failure or a body that is not the envelope it shows `Could not reach the server`.
- Data loads only on click: every click is one request and one `usage_log` row; loading the page writes none.
- Behind nginx the stored `client_ip` is the nginx container's address (`X-Forwarded-For` is ignored on purpose, see [Client data](#client-data)); the `User-Agent` is forwarded.
