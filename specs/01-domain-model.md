# SPEC 01 — Domain model: EntryVO and EntryFilter

> **Status:** Implemented
> **Depends on:** None (step 2 of `CLAUDE.md`; step 1, the baseline commit, already exists)
> **Date:** 2026-12-02
> **Objective:** Define in `app-base-vo` the `EntryVO` record and the `EntryFilter` enum (predicate and ordering of the two filters), with unit tests, without scraping or persistence.

## Why this spec exists

`docs/business-rules.md` (section 2) requires both filters to be defined **once** and reused by the service, the usage log and the tests. The enum lives in `app-base-vo`, which cannot depend on `core` (where `WordCounter` will live, step 3). So the enum **does not count words**: it receives the already computed count (`matches(int wordCount)`) and exposes the ordering as a `Comparator<EntryVO>`. Step 6 computes the count with `WordCounter` and delegates to the enum.

This spec also changes a name: `CLAUDE.md` says `EntryDTO`; the project (like the reference gym-app) uses the `app-base-vo` module and the `VO` suffix, so the type is called `EntryVO`.

## Scope

**In:**

- `EntryVO`: immutable record with `rank`, `title`, `points`, `comments`.
- `EntryFilter`: enum with `MORE_THAN_FIVE_WORDS` and `UP_TO_FIVE_WORDS`, each with `matches(int wordCount)` and `comparator()`.
- Unit tests for the enum.
- Update `CLAUDE.md` (`EntryDTO` → `EntryVO` in steps 2 and 4 and in the `app-base-vo` description).

**Out of scope (for future specs):**

- `WordCounter` (step 3).
- Applying the filter to a list of entries (step 6): the enum only offers the predicate and the comparator.
- Parser, fetcher and cache (steps 4, 5 and 7).
- `UsageLogEntity` and migrations (step 8).
- Validation annotations or `@JsonProperty`: JSON names match the Java names.
- Renaming the `app-base-vo` module to `app-base-dto`.

## Data model

Package `com.ec.app.microservices.entry.vo` in `app-base-vo/src/main/java/...`.

```java
public record EntryVO(int rank, String title, int points, int comments) { }

public enum EntryFilter {
    MORE_THAN_FIVE_WORDS,   // matches: wordCount > 5   | order: comments desc, rank asc
    UP_TO_FIVE_WORDS;       // matches: wordCount <= 5  | order: points desc,   rank asc

    public boolean matches(int wordCount) { /* ... */ }
    public Comparator<EntryVO> comparator() { /* ... */ }
}
```

Conventions:

- The two filters are **complementary**: for any `wordCount >= 0`, exactly one `matches` returns true.
- The threshold 5 appears only once in the enum (private constant).
- The enum value names will be stored as-is in `usage_log.filter_applied` (step 8), so they must not change.
- `EntryVO` does not validate or normalize: the parser (step 4) guarantees the values.

## Implementation plan

1. Create `EntryVO` in `app-base-vo`. Verify: `./gradlew :app-base-vo:compileJava` compiles.
2. Create `EntryFilter` with `matches` and `comparator` per the table in `docs/business-rules.md` (section 2). Verify: `./gradlew compileJava` compiles all modules.
3. Create `app-base-services/src/test/java/com/ec/app/microservices/entry/vo/EntryFilterTest.java` (JUnit 5 + AssertJ, no Spring). Verify: `./gradlew :app-base-services:test` is green.
4. Replace `EntryDTO` with `EntryVO` in `CLAUDE.md` (steps 2 and 4, and the `app-base-vo` line). Verify: `grep -r EntryDTO .` returns nothing.

## Acceptance criteria

- [x] `./gradlew build` finishes without errors.
- [x] `EntryVO` is a `record` with fields `int rank`, `String title`, `int points`, `int comments`, in that order.
- [x] `EntryFilter.MORE_THAN_FIVE_WORDS.matches(6)` is `true` and `matches(5)` is `false`.
- [x] `EntryFilter.UP_TO_FIVE_WORDS.matches(5)` is `true`, `matches(6)` is `false` and `matches(0)` is `true`.
- [x] For each `wordCount` from 0 to 20, exactly one filter's `matches` is true.
- [x] The `MORE_THAN_FIVE_WORDS` comparator orders by `comments` descending.
- [x] The `UP_TO_FIVE_WORDS` comparator orders by `points` descending.
- [x] In both comparators, a tie is broken by `rank` ascending.
- [x] `EntryFilterTest` covers the four previous criteria and passes with `./gradlew :app-base-services:test`.
- [x] `app-base-vo` has no new dependencies in its `build.gradle`.
- [x] `grep -r EntryDTO .` (excluding `build/` and `specs/`) returns nothing.

## Decisions

- **Yes:** `EntryVO` in `app-base-vo`. Respects the `vo ← client ← core ← services` flow and the gym-app convention (VO as `record`).
- **No:** `EntryDTO`. Contradicts the `app-base-vo` module name; step 2 of `CLAUDE.md` is updated.
- **No:** renaming the module to `app-base-dto`. It touches `settings.gradle`, `build.gradle` and imports without adding value to the challenge.
- **Yes:** immutable Java 21 `record`, no Lombok. Serializes with Jackson without annotations.
- **Yes:** English JSON names (`rank`, `title`, `points`, `comments`), as in `docs/business-rules.md`. The gym-app uses Spanish in JSON, but here the documentation and API are in English.
- **Yes:** the enum defines `matches(int wordCount)` and `comparator()`. A single definition of the filters, without depending on `core`.
- **No:** enum with values only. It would split the filter definition between `vo` and `core`.
- **No:** moving `WordCounter` to `vo`. It changes the architecture and step 3.
- **Yes:** enum tests in this spec, placed in `app-base-services` as in the gym-app (it is the only module with test dependencies).

## Risks

| Risk | Mitigation |
| --- | --- |
| `app-base-services` has no `src/test` folder yet | It is created; `build.gradle` already declares `spring-boot-starter-test` (includes AssertJ). |
| A `comparator()` using integer subtraction can overflow | Use `Comparator.comparingInt(...).reversed()` and `thenComparingInt(EntryVO::rank)`; never subtract. |
| Renaming the enum values would break `usage_log` later | The names are fixed by this spec; step 8 depends on them. |

## What is **not** in this spec

- Word counting (`WordCounter`).
- Filtering or sorting real lists of entries.
- Scraping, cache, persistence, service, controller or Docker.
- Renaming existing modules or packages.

Each of those goes in its own spec.
