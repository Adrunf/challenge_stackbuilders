# SPEC 10 — REST API

> **Status:** Implemented
> **Depends on:** SPEC 01, SPEC 08, SPEC 09
> **Date:** 2026-12-02
> **Objective:** Add `EntryController` with `GET /entries/long-titles`, `GET /entries/short-titles` and `GET /entries`, each delegating to `IEntryService` with one `EntryFilter`, and make `GlobalExceptionHandler` answer every error with the `Response<Void>` envelope (`502` for HN failures, `500` for anything else).

## Why this spec exists

Steps 2 to 9 built the whole backend behind `IEntryService`, but nothing exposes it over HTTP. `docs/business-rules.md`, section 4, already defines the three endpoints, the envelope and the error table; this spec builds them. Today `GlobalExceptionHandler` only handles `ResponseStatusException` and returns a `Map`, which contradicts the section 4 rule that errors use the `Response<T>` envelope. SPEC 09 left the extraction of `clientIp` / `User-Agent` and the `502` / `500` mapping to this step.

## Scope

**In:**

- `EntryController` in `app-base-services`, package `com.ec.app.microservices.entry`: three `GET` methods, no logic besides picking the `EntryFilter`, reading `clientIp` / `User-Agent` and wrapping the result in `Response<List<EntryVO>>` inside a `ResponseEntity`.
- `GlobalExceptionHandler` (`app-base-core`, `common`) reworked so every error uses `Response<Void>` (`data = null`, `message`, `code`):
  - `SourceUnavailableException` -> `502`, message `Source unavailable`.
  - `UnexpectedContentException` -> `502`, message `Source returned unexpected content`.
  - any other `Exception` -> `500`, message `Generic error`; the exception is logged at ERROR with its stack trace, never sent to the client.
  - Spring MVC exceptions (unknown path `404`, wrong method `405`, unsupported media type, etc.) keep their own status and also use the envelope, by extending `ResponseEntityExceptionHandler`. This includes `ResponseStatusException`, so the current dedicated handler is removed.
- `clientIp` from `request.getRemoteAddr()`; `userAgent` from the `User-Agent` header (`null` if absent).
- Success message `OK`, `code = 200`.
- `@WebMvcTest` tests for the controller and the error mapping.
- Update `docs/business-rules.md`, section 4, with the rules decided here.

**Out of scope (for future specs):**

- Any change to `IEntryService`, `EntryService`, the cache, fetcher, parser, filterer or the `usage_log` schema.
- `X-Forwarded-For` support, CORS, authentication, rate limiting, request parameters, pagination.
- Exposing `source` (`LIVE` / `CACHE`) in the response.
- OpenAPI / Swagger documentation.
- An end-to-end test with PostgreSQL and a fake HN (Docker verification is step 11).
- The Angular UI (step 13) and the README (step 12).

## Data model

This feature introduces no new data structures. It reuses `Response<T>` (`app-base-vo`), `EntryVO`, `EntryFilter`, `IEntryService`, `SourceUnavailableException` and `UnexpectedContentException`.

`app-base-services/src/main/java/com/ec/app/microservices/entry/EntryController.java` (shape only):

```java
@RestController
@RequestMapping("/entries")
public class EntryController {
    public EntryController(IEntryService entryService) { ... }

    @GetMapping                  // NO_FILTER
    @GetMapping("/long-titles")  // MORE_THAN_FIVE_WORDS
    @GetMapping("/short-titles") // UP_TO_FIVE_WORDS
    // each: ResponseEntity<Response<List<EntryVO>>> ...(HttpServletRequest request)
    //   -> private respond(filter, request):
    //      list = service.getEntries(filter, request.getRemoteAddr(), request.getHeader("User-Agent"));
    //      return ResponseEntity.ok(Response.<List<EntryVO>>builder().data(list).message("OK").code(200).build());
}
```

`GlobalExceptionHandler` (shape only):

```java
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    @ExceptionHandler(SourceUnavailableException.class)   // 502 "Source unavailable"
    @ExceptionHandler(UnexpectedContentException.class)   // 502 "Source returned unexpected content"
    @ExceptionHandler(Exception.class)                    // 500 "Generic error", log.error(..., ex)
    // handleExceptionInternal(...) overridden: Response<Void> with the status code of the exception
}
```

Rules (to be written in `docs/business-rules.md`, section 4):

- Every endpoint is `GET`, takes no parameters and returns `200` with `{ data: [...], message: "OK", code: 200 }`; `data` can be an empty list.
- Every error response is `{ data: null, message, code }` with `code` equal to the HTTP status. No stack trace, exception class or exception message of the domain exceptions is sent to the client.
- `502` for `SourceUnavailableException` and `UnexpectedContentException`; `500` for any other unexpected exception.
- Errors raised by Spring MVC itself keep their status (`404` unknown path, `405` wrong method, `415`, `400` ...); `message` is the problem detail when Spring provides one, otherwise the HTTP reason phrase.
- `clientIp` is `request.getRemoteAddr()`; `X-Forwarded-For` is ignored on purpose because the client controls it. Behind a reverse proxy the stored IP would be the proxy's (documented trade-off in the README, step 12).
- Every request that reaches `/entries*` with a valid method produces one `usage_log` row, written by `EntryService` (SPEC 09), not by the controller.

## Implementation plan

1. Rework `GlobalExceptionHandler`: extend `ResponseEntityExceptionHandler`, remove the `ResponseStatusException` handler and its `Map` code, add the `502` and `500` handlers and override `handleExceptionInternal` to produce `Response<Void>`. Verify: `./gradlew compileJava` compiles, and `grep` shows no test or class depending on the old `Map` format.
2. Create `EntryController` with the three endpoints. Verify: `./gradlew compileJava`.
3. Create `EntryControllerTest` in `app-base-services/src/test/java/com/ec/app/microservices/entry/` (`@WebMvcTest(EntryController.class)`, `@MockBean IEntryService`, MockMvc + JSON path assertions). Verify: `./gradlew :app-base-services:test` is green.
4. Create `GlobalExceptionHandlerTest` in `app-base-services/src/test/java/com/ec/app/microservices/common/` (same slice; the mocked service throws each exception, plus `POST /entries` and an unknown path). Verify: `./gradlew :app-base-services:test` is green.
5. Update `docs/business-rules.md`, section 4, with the rules above. Verify: `./gradlew build` is green (Docker running).
6. Manual smoke check: start the app with `SPRING_PROFILES_ACTIVE=dev` and `curl` the three endpoints (`http://localhost:8081/entries`, `/entries/long-titles`, `/entries/short-titles`). Verify: `200` with the envelope, and one new `usage_log` row per call.

## Acceptance criteria

- [x] `./gradlew build` finishes without errors (Docker running).
- [x] `GET /entries` calls `getEntries(NO_FILTER, ...)`, `GET /entries/long-titles` calls it with `MORE_THAN_FIVE_WORDS` and `GET /entries/short-titles` with `UP_TO_FIVE_WORDS` (`verify` on the mocked service, exactly one call each).
- [x] A success returns HTTP `200` with `$.message == "OK"`, `$.code == 200` and `$.data` equal to the list given by the service, each item with `rank`, `title`, `points` and `comments`, in the service's order.
- [x] An empty list from the service returns `200` with `$.data == []`.
- [x] The controller passes `request.getRemoteAddr()` and the `User-Agent` header to the service; a request without `User-Agent` passes `null`; an `X-Forwarded-For` header does not change `clientIp`.
- [x] `SourceUnavailableException` -> HTTP `502`, `$.message == "Source unavailable"`, `$.code == 502`, `$.data == null`.
- [x] `UnexpectedContentException` -> HTTP `502`, `$.message == "Source returned unexpected content"`, `$.code == 502`.
- [x] An unexpected `RuntimeException` (e.g. `IllegalStateException("secret detail")`) -> HTTP `500`, `$.message == "Generic error"`, `$.code == 500`, and the response body does not contain `secret detail` or a stack trace.
- [x] `POST /entries` -> HTTP `405` and `GET /unknown` -> HTTP `404`, both with the envelope (`$.code` equal to the status), not `500`.
- [x] `Response` for errors has no `timestamp`, `path` or `error` fields (the old `Map` format is gone).
- [x] `EntryController` contains no filtering, counting or sorting logic and does not touch the repository, cache or `usage_log`.
- [x] `IEntryService`, `EntryService`, `EntryCache`, `EntryFilterer`, the entities and the Flyway migration are unchanged; no `build.gradle` changes.
- [x] Manual smoke check: the three endpoints answer `200` against the running app and each call adds exactly one `usage_log` row with the matching `filter_applied`.
- [x] `docs/business-rules.md`, section 4, documents the success message, the error envelope, the Spring MVC errors and the `clientIp` rule.

## Decisions

- **Yes:** one controller with three `GET` methods and a private `respond(filter, request)` helper. The only difference between endpoints is the `EntryFilter`, so there is nothing else to duplicate.
- **No:** a single `GET /entries/{filter}` with a path variable. The business rules fix the three paths, and a variable would need validation and a mapping from text to enum.
- **Yes:** `HttpServletRequest` as a method parameter in the controller. It is the web layer, the right place for it; the service stays free of Servlet types (SPEC 09).
- **Yes:** `clientIp = request.getRemoteAddr()`. It cannot be forged by the client and the app is not behind a proxy in this challenge.
- **No:** trusting `X-Forwarded-For`. The header is client-controlled and would let anyone write arbitrary IPs into `usage_log`; supporting a trusted proxy is a deployment concern outside this scope.
- **Yes:** all errors use `Response<Void>`, including those previously returned as a `Map`. One error format for the whole API, as `docs/business-rules.md` section 4 already states.
- **No:** keeping the `Map` handler next to the new ones. Two error formats would force every client to handle both.
- **Yes:** extend `ResponseEntityExceptionHandler`. A catch-all `@ExceptionHandler(Exception.class)` alone would turn `404` / `405` / `415` into `500`; the base class handles those with the right status and one override puts them in the envelope. It also covers `ResponseStatusException`, so the existing dedicated handler is deleted.
- **No:** a hand-written list of handlers for each Spring MVC exception. It is long, easy to leave incomplete and duplicates what the base class does.
- **Yes:** `502` with fixed messages for the two domain exceptions, and never the exception message in the body. The detail already lives in `usage_log.error_message` and the server log.
- **Yes:** log the unexpected `500` exception at ERROR with its stack trace in the handler. It is the only place that sees it; the client gets `Generic error`.
- **Yes:** success `message` is the constant `OK`. Short, same for the three endpoints, nothing extra to test.
- **No:** a different text per endpoint or `message = null`; more strings to maintain or a gap against "short human-readable text".
- **Yes:** `@WebMvcTest` with a mocked `IEntryService`. It checks routes, JSON shape, status codes and real exception mapping without a database or Docker; the service and the log row are already covered by SPEC 09.
- **No:** an end-to-end `@SpringBootTest` here. It would overlap with step 11 and need a fake HN server.
- **Yes:** tests in `app-base-services`, the only module with test dependencies (as in SPEC 01 to 09).

## Risks

| Risk | Mitigation |
| --- | --- |
| `@WebMvcTest` loads `HackerNewsApplication` and fails because of JPA / Flyway / cache auto-configuration or beans outside the web slice | Step 3 runs it first; if the application class pulls in non-web configuration, the test uses a minimal `@SpringBootConfiguration` in `src/test` instead of changing production code. |
| Another test or client depends on the old `Map` error format (`timestamp`, `path`) | Step 1 greps for usages before removing it; the API has had no controller until now, so no client exists. |
| The `Exception` catch-all hides Spring MVC errors as `500` | Handler extends `ResponseEntityExceptionHandler`; acceptance criteria cover `404` and `405`. |
| Duplicate `@ExceptionHandler` mapping for `ResponseStatusException` (base class + old method) makes the context fail to start | The old method is removed in step 1. |
| `getRemoteAddr()` returns the proxy address if the app is later deployed behind one | Accepted for this scope; documented as a trade-off in the README (step 12). |
| `message` of Spring MVC problem details exposes unexpected text | Only built-in Spring messages (e.g. `Method 'POST' is not supported.`) reach the client; the domain and unexpected exceptions never do. |

## What is **not** in this spec

- Changes to the service, cache, fetcher, parser, filterer or the usage table.
- `X-Forwarded-For`, CORS, security, rate limiting, parameters, pagination, OpenAPI.
- Exposing `source` in the response.
- End-to-end tests with PostgreSQL, Docker verification (step 11), the README (step 12) and the Angular UI (step 13).

Each of those goes in its own spec.
