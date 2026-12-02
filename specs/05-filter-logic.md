# SPEC 05 — Filter logic

> **Status:** Implemented
> **Depends on:** SPEC 01, SPEC 02
> **Date:** 2026-12-02
> **Objective:** Implement in `app-base-core` a pure `EntryFilterer.apply(entries, filter)` that keeps the entries matching an `EntryFilter` (by `WordCounter` count) and returns them in the filter's ordering.

## Why this spec exists

SPEC 01 put the predicate and the ordering in `EntryFilter`, and SPEC 02 provided the word count. Nothing connects them yet. This spec is that connection, kept in one plain class so the service (step 9), the usage log and the tests all filter identically. The cache (step 7) stores the unfiltered list, so this class must never mutate its input.

## Scope

**In:**

- `EntryFilterer`: final class in `app-base-core`, package `com.ec.app.microservices.entry`, with a static `apply(List<EntryVO>, EntryFilter)`.
- Unit tests for both filters, ordering, ties, edge inputs and immutability.

**Out of scope (for future specs):**

- Fetching, parsing or caching entries (steps 4, 5, 7).
- Orchestration, usage recording and exceptions mapping (steps 8, 9, 10).
- Changes to `EntryFilter`, `EntryVO` or `WordCounter`.
- Precomputing the word count in `EntryVO`.
- Pagination, limits or extra filters.

## Data model

This feature introduces no new data. It adds one stateless utility class that reuses `EntryVO`, `EntryFilter` and `WordCounter`.

`app-base-core/src/main/java/com/ec/app/microservices/entry/EntryFilterer.java`:

```java
public final class EntryFilterer {
    private EntryFilterer() { }
    public static List<EntryVO> apply(List<EntryVO> entries, EntryFilter filter) { /* ... */ }
}
```

Rules (from `docs/business-rules.md`, section 2):

- An entry is kept when `filter.matches(WordCounter.count(entry.title()))` is true.
- The result is sorted with `filter.comparator()` (comments desc or points desc, ties by `rank` asc); the class defines no ordering of its own.
- `entries == null` or empty returns an empty list; `filter == null` throws `NullPointerException`.
- The result is a new unmodifiable list; the input list is never modified.
- Entries are returned unchanged (same `EntryVO` instances, all four fields).
- No Spring annotations, no I/O, no logging.

## Implementation plan

1. Create `EntryFilterer` with the private constructor and `apply` (null guard, stream filter with `WordCounter`, sort with `filter.comparator()`, unmodifiable result). Verify: `./gradlew :app-base-core:compileJava` compiles.
2. Create `app-base-services/src/test/java/com/ec/app/microservices/entry/EntryFiltererTest.java` (JUnit 5 + AssertJ, no Spring). Verify: `./gradlew :app-base-services:test` is green.
3. Compare `docs/business-rules.md` section 2 with the implemented behavior; update it in the same commit only if they differ. Verify: `./gradlew build` is green.

## Acceptance criteria

- [x] `./gradlew build` finishes without errors.
- [x] `MORE_THAN_FIVE_WORDS` keeps only entries whose title has more than 5 words, ordered by `comments` descending.
- [x] `UP_TO_FIVE_WORDS` keeps only entries whose title has 5 words or fewer, ordered by `points` descending.
- [x] A title of exactly 5 words belongs to `UP_TO_FIVE_WORDS` and not to `MORE_THAN_FIVE_WORDS`; a title of 6 words, the reverse.
- [x] Entries with equal `comments` (or equal `points`) are ordered by `rank` ascending.
- [x] For any input list, the two filtered lists together contain every entry exactly once.
- [x] A title of only symbols (`- | &`) counts as 0 words and goes to `UP_TO_FIVE_WORDS`.
- [x] `apply(null, filter)` and `apply(List.of(), filter)` return an empty list.
- [x] `apply(entries, null)` throws `NullPointerException`.
- [x] The returned list is unmodifiable (`add` throws `UnsupportedOperationException`).
- [x] The input list has the same content and order after the call.
- [x] `EntryFilterer` has a private constructor and no Spring annotations or imports.
- [x] `EntryFiltererTest` covers all previous criteria and passes with `./gradlew :app-base-services:test`.
- [x] `app-base-core/build.gradle` has no new dependencies.

## Decisions

- **Yes:** final class with a static method. Pure rule, no collaborators; same pattern as `WordCounter` and the project convention "plain Java, no Spring" for business rules.
- **No:** `@Component`. It adds Spring and injection to a stateless function.
- **No:** a method inside `EntryService`. It would mix the rule with orchestration (step 9) and make it harder to test alone.
- **Yes:** `filter.comparator()` for ordering. The ordering is defined once in `EntryFilter`; duplicating it here would break "no duplicated logic".
- **Yes:** `null` or empty list returns an empty list. A cache miss or an empty page should not blow up the filter.
- **Yes:** `null` filter throws `NullPointerException`. It is a programming error, not a data case.
- **Yes:** new unmodifiable list. The cached list is shared between requests, so a mutable or in-place result would be a bug waiting to happen.
- **No:** `ArrayList` result. A caller could modify it and surprise the next reader.
- **Yes:** `WordCounter.count(title)` per entry at filter time. Titles are short and there are at most 30 entries, so no precomputation is worth it.
- **No:** adding `wordCount` to `EntryVO`. It changes the SPEC 01 contract and the parser for no measurable gain.
- **Yes:** tests in `app-base-services`, the only module with test dependencies (as in SPEC 01 to 04).

## Risks

| Risk | Mitigation |
| --- | --- |
| Sorting the cached list in place corrupts it for the next request | Stream into a new list; covered by the "input unchanged" test. |
| Ordering logic duplicated outside `EntryFilter` | Only `filter.comparator()` is used; a test checks the order with entries whose natural order differs. |
| Off-by-one at the 5-word threshold | Explicit tests with 5-word and 6-word titles. |

## What is **not** in this spec

- Fetching, parsing, caching, persistence, service, controller or error mapping.
- Any change to `EntryFilter`, `EntryVO` or `WordCounter`.
- New filters or parameters.

Each of those goes in its own spec.
