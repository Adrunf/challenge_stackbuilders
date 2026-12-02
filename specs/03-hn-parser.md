# SPEC 03 — Hacker News parser

> **Status:** Implemented
> **Depends on:** SPEC 01
> **Date:** 2026-12-02
> **Objective:** Implement in `app-base-core` a pure `HackerNewsParser` that turns the HTML `String` of the HN front page into at most 30 `EntryVO`s according to `docs/business-rules.md` (section 1), with unit tests and a saved real HN page for offline use.

## Why this spec exists

Step 5 (fetcher) will only download HTML; step 7 (cache) will store the parsed list. The parsing rule is the part most likely to break (HN markup, edge cases), so it is isolated as a pure function over a `String`: no network, no Spring. That makes every edge case in the Scraping section testable offline with a real fixture plus small synthetic snippets.

## Scope

**In:**

- `HackerNewsParser`: final class with a static `parse(String html)` method returning `List<EntryVO>`.
- Jsoup dependency: version in the root `build.gradle` `dependencyManagement` block, declared without version in `app-base-core/build.gradle`.
- Real HN front page saved at `app-base-services/src/test/resources/fixtures/hn-front-page.html`.
- Unit tests for the real fixture and for each edge case in the business rule.

**Out of scope (for future specs):**

- HTTP fetch, User-Agent, timeout, `robots.txt` (step 5).
- Raising an error when no entry can be parsed: the parser returns an empty list; the "markup changed" `502` is decided by the fetcher/service (steps 5, 9 and 10).
- Caching the parsed list (step 7).
- Applying filters or counting words (step 6).
- Following "More" links or any second page.
- Changes to `EntryVO`, `EntryFilter` or `WordCounter`.

## Data model

This feature introduces no new data structures. It reuses `EntryVO` from SPEC 01 and adds one stateless utility class.

Package `com.ec.app.microservices.entry` in `app-base-core/src/main/java/...`.

```java
public final class HackerNewsParser {
    private HackerNewsParser() { }
    public static List<EntryVO> parse(String html) { /* ... */ }
}
```

Rules (from `docs/business-rules.md`, section 1):

- Each entry is a `tr.athing` row paired with its immediately following `<tr>` (subtext row).
- `rank`: text of `span.rank` without the trailing `.` (`"1."` → `1`).
- `title`: text of `.titleline > a` (first anchor), trimmed, otherwise verbatim.
- `points`: integer from `span.score` in the subtext row (`"123 points"` → `123`); `0` if absent.
- `comments`: integer from the subtext link whose text ends in `comment`/`comments`; thousands separator and non-breaking space handled (`1,234 comments`, `1 comment`); `0` if the link says `discuss` or is absent.
- A row without a parseable rank or title is skipped and logged at WARN with SLF4J; the rest are still returned.
- The result keeps page order and is capped at 30 entries.
- `null`, empty or markup-free input returns an empty list; the method never throws.
- Selectors and number patterns are private constants.

## Implementation plan

1. Add Jsoup to the root `build.gradle` `dependencyManagement` and to `app-base-core/build.gradle` (no version). Verify: `./gradlew :app-base-core:compileJava` compiles.
2. Create `HackerNewsParser` with the final class, private constructor and `parse` that returns an empty list for `null`/blank input. Verify: `./gradlew compileJava` compiles all modules.
3. Implement entry extraction: pair `tr.athing` with the next row, read rank and title, skip and WARN-log unparseable rows, cap at 30. Verify: `./gradlew compileJava`.
4. Implement `points` and `comments` extraction with the edge cases (absent score, `discuss`, singular, thousands separator, NBSP). Verify: `./gradlew compileJava`.
5. Download the real front page once with `curl` and an identifiable User-Agent into `app-base-services/src/test/resources/fixtures/hn-front-page.html`. Verify: the file exists and contains `class="athing"`.
6. Create `app-base-services/src/test/java/com/ec/app/microservices/entry/HackerNewsParserTest.java` (JUnit 5 + AssertJ, no Spring) with the fixture test and synthetic HTML snippets for each edge case. Verify: `./gradlew :app-base-services:test` is green.

## Acceptance criteria

- [x] `./gradlew build` finishes without errors.
- [x] Parsing `hn-front-page.html` returns exactly 30 entries with ranks `1` to `30` in order.
- [x] In the fixture, every entry has a non-blank `title` and `points`, `comments` ≥ 0.
- [x] A row with rank `"1."` and subtext `"123 points"` and `"45 comments"` yields `EntryVO(1, title, 123, 45)`.
- [x] A job posting (no `span.score`, no comments link) yields `points = 0` and `comments = 0` and is included.
- [x] A link with text `discuss` yields `comments = 0`.
- [x] `"1 comment"` yields `1`; `"1,234 comments"` yields `1234`; a non-breaking space before the word parses correctly.
- [x] A `tr.athing` row without rank or without title is skipped; the other entries are still returned.
- [x] HTML with more than 30 entries returns only the first 30, in page order.
- [x] `parse(null)`, `parse("")` and `parse("<html></html>")` return an empty list and do not throw.
- [x] `HackerNewsParser` has a private constructor and no Spring annotations or imports.
- [x] `HackerNewsParserTest` covers all previous criteria and passes with `./gradlew :app-base-services:test`.
- [x] The Jsoup version appears only in the root `build.gradle`.
- [x] The test suite runs without network access.

## Decisions

- **Yes:** final class with a static `parse(String html)`. Same pattern as `WordCounter`; pure rule, no state, trivial to test.
- **No:** `@Component` bean or interface. One implementation, no collaborators.
- **Yes:** `app-base-core`, package `entry`. Same sub-package name across modules, as `CLAUDE.md` requires; tests live in `app-base-services`, the only module with test dependencies.
- **No:** subpackage `entry.scraper`. It breaks the shared sub-package convention and one class does not justify it.
- **Yes:** return an empty list when nothing parses. The parser only parses; whether an empty result is an error is a policy for the service layer.
- **No:** throwing a domain exception from the parser. It would pull the API error model (step 10) into this step.
- **Yes:** skip a broken row, log WARN with SLF4J, keep going. It is what `docs/business-rules.md` requires and one bad row must not fail the request.
- **Yes:** a real saved HN page plus small synthetic snippets. The real page proves the selectors on actual markup; the snippets pin edge cases that may not be on the page today.
- **Yes:** the agent downloads the fixture once with `curl` and an identifiable User-Agent. A single request to the front page, done once, not part of the test run.
- **No:** fetching HN in tests. Makes the suite flaky and dependent on the network.
- **Yes:** Jsoup declared in root `dependencyManagement`. `CLAUDE.md` requires versions only there.
- **Yes:** the cap of 30 is enforced in the parser. The business rule defines "first 30 entries" as a scraping rule, and no caller should see more.

## Risks

| Risk | Mitigation |
| --- | --- |
| HN changes its markup and the fixture no longer matches reality | The fixture is a dated snapshot; the parser returns an empty list so step 9/10 can map it to the "unexpected content" `502`. |
| Selectors on the fixture differ from the markup in the business rules | Check `docs/business-rules.md` against the downloaded file in step 5; update the doc in the same commit if they differ. |
| NBSP (` `) breaks a `\s` regex for comments | Use a Unicode-aware pattern or normalise NBSP; covered by an explicit test. |
| Jsoup is not managed by the Spring Boot BOM | Pin the version in the root `dependencyManagement`. |
| SLF4J not available on `app-base-core` classpath | Verify at step 2; add it to `app-base-core/build.gradle` only if it is missing. |

## What is **not** in this spec

- HTTP fetching, User-Agent, timeout or `robots.txt` handling.
- Raising errors for an empty or changed page.
- Cache, filters, word counting, persistence, service or controller.
- Any change to `EntryVO`, `EntryFilter` or `WordCounter`.

Each of those goes in its own spec.
