# SPEC 08 — No-filter option

> **Status:** Implemented
> **Depends on:** SPEC 01, SPEC 05
> **Date:** 2026-12-02
> **Objective:** Add a third `EntryFilter` value, `NO_FILTER`, that keeps every entry in page order (rank ascending), so the service, the usage log and the future `GET /entries` endpoint can return all entries through the same filter path.

## Why this spec exists

The API was designed with two complementary filters. The user also wants a way to get the 30 entries without any filter. The cache already stores the unfiltered list (SPEC 06), so what is missing is the domain concept and its documentation. Modelling "no filter" as one more `EntryFilter` value keeps a single path (`EntryFilterer.apply`) for every endpoint, keeps `usage_log.filter_applied` `NOT NULL`, and avoids special cases in the service (step 9). The HTTP endpoint itself is built in step 10, together with the other two.

## Scope

**In:**

- `EntryFilter.NO_FILTER` in `app-base-vo` (`com.ec.app.microservices.entry.vo`): `matches(wordCount)` is always `true`, `comparator()` is `rank` ascending.
- Tests in `EntryFilterTest` for the new value.
- Tests in `EntryFiltererTest` for `apply(entries, NO_FILTER)`.
- Documentation updated in the same commit: `docs/business-rules.md` (sections 2, 3, 4), `CLAUDE.md` (overview, steps 2 and 10, "Future ideas" section removed) and SPEC 07 (valid values of `filter_applied`).

**Out of scope (for future specs):**

- The `GET /entries` controller method, service orchestration and error mapping (steps 9 and 10). The endpoint contract is only *documented* here.
- Changes to `WordCounter`, `EntryVO`, `EntryFilterer` code (it must work unchanged), the cache or the parser.
- Any change to the existing two filters, their predicate or ordering.
- Changes to the `usage_log` table or the Flyway migration (`NO_FILTER` fits `VARCHAR(30)`; there is no DB constraint on `filter_applied`).
- Query parameters, pagination or a way to combine filters.

## Data model

This feature introduces no new data and no new class. It adds one value to an existing enum.

`app-base-vo/src/main/java/com/ec/app/microservices/entry/vo/EntryFilter.java`:

```java
/** All entries, in page order (rank ascending). */
NO_FILTER {
    @Override public boolean matches(int wordCount) { return true; }
    @Override public Comparator<EntryVO> comparator() { return Comparator.comparingInt(EntryVO::rank); }
}
```

Rules (to be written in `docs/business-rules.md`, section 2):

- `NO_FILTER` keeps all entries and orders them by `rank` ascending (the order of the HN page).
- The two word-count filters stay complementary to each other; `NO_FILTER` is not part of that pair and equals their union.
- Value names are stored as text in `usage_log.filter_applied`; `NO_FILTER` is a valid value (12 characters, fits `VARCHAR(30)`).
- The Javadoc of `EntryFilter` stops saying "the two complementary filters" and describes the three values.

Documentation changes:

- `docs/business-rules.md`
  - Section 2: rename "The two filters" to "The filters"; add the `NO_FILTER` row (`any`, `rank` ascending); keep "the two word-count filters are complementary" and add that `NO_FILTER` returns their union.
  - Section 3: `filter_applied` description lists the three names.
  - Section 4: add `GET /entries` (filter `NO_FILTER`, all entries in page order); the sentence "No request parameters. Each endpoint maps to one `EntryFilter`" stays true.
- `CLAUDE.md`
  - Overview: two filters plus an unfiltered endpoint.
  - Step 2 mentions the three `EntryFilter` values; step 10 lists the three endpoints.
  - Remove the "Future ideas" section (it is no longer a future idea).
- `specs/07-usage-log-persistence.md`: acceptance criteria and decisions mention `NO_FILTER` as a valid `filter_applied` value. SPEC 01 and SPEC 05 are `Implemented` and are not edited; this spec records the change.

## Implementation plan

1. Add `NO_FILTER` to `EntryFilter` and update its Javadoc. Verify: `./gradlew :app-base-vo:compileJava` compiles.
2. Add `EntryFilterTest` cases: `matches` is `true` for 0, 5, 6 and 100 words; the comparator orders by `rank` ascending whatever `points` and `comments` are. Verify: `./gradlew :app-base-services:test` is green.
3. Add `EntryFiltererTest` cases for `NO_FILTER` (all entries kept, page order, same instances, input not modified, result unmodifiable, empty/`null` input). Verify: `./gradlew :app-base-services:test` is green.
4. Update `docs/business-rules.md`, `CLAUDE.md` and SPEC 07 as listed in the data model section. Verify: `./gradlew build` is green and `grep` finds no remaining "two filters" claim that contradicts `NO_FILTER`.

## Acceptance criteria

- [x] `./gradlew build` finishes without errors.
- [x] `EntryFilter.values()` has exactly `MORE_THAN_FIVE_WORDS`, `UP_TO_FIVE_WORDS` and `NO_FILTER`.
- [x] `NO_FILTER.matches(n)` is `true` for any `n >= 0`.
- [x] `EntryFilterer.apply(entries, NO_FILTER)` returns every entry of the input exactly once, ordered by `rank` ascending, even when the input is not in rank order.
- [x] Entries are returned unchanged (same `EntryVO` instances); the returned list is unmodifiable; the input list keeps its content and order.
- [x] `apply(null, NO_FILTER)` and `apply(List.of(), NO_FILTER)` return an empty list.
- [x] For any input, the result of `NO_FILTER` contains the same entries as the union of `MORE_THAN_FIVE_WORDS` and `UP_TO_FIVE_WORDS`.
- [x] The existing `EntryFilterTest` and `EntryFiltererTest` cases for the two word-count filters pass unmodified.
- [x] `EntryFilterer`, `WordCounter`, `EntryVO` and every `build.gradle` are unchanged.
- [x] `docs/business-rules.md` documents `NO_FILTER` in sections 2, 3 and 4, including `GET /entries`.
- [x] `CLAUDE.md` has no "Future ideas" section about the unfiltered endpoint and its overview, step 2 and step 10 mention the third option.
- [x] SPEC 07 lists `NO_FILTER` among the valid `filter_applied` values.

## Decisions

- **Yes:** `NO_FILTER` as a third `EntryFilter` value. One path for all endpoints (`EntryFilterer.apply`), one name stored in the usage log, no `null` with special meaning.
- **No:** an optional or `null` filter in the service. It adds branches in the service and the log, and turns `filter_applied` into a nullable column.
- **Yes:** ordering by `rank` ascending. "Without filter" means the page as HN shows it; it is deterministic and needs no tie rule.
- **No:** ordering by `points` or `comments`. It would be a filter-like choice the user did not ask for.
- **Yes:** `EntryFilterer` stays unchanged. If `NO_FILTER` needed a code change there, the abstraction would be wrong; the tests prove it works as is.
- **Yes:** the endpoint is `GET /entries`, built in step 10 with the other two. This spec only defines the filter and documents the contract.
- **No:** adding the controller or service now. They do not exist yet (steps 9 and 10); building them here would pull two specs into this one.
- **Yes:** no migration. `filter_applied` is `VARCHAR(30)` without a CHECK on its values, so `NO_FILTER` is storable as is.
- **Yes:** SPEC 07 is edited because it is `Approved` but not implemented; SPEC 01 and SPEC 05 are `Implemented` and stay as history, this spec records the change.
- **Yes:** tests go in `app-base-services`, the only module with test dependencies (as in SPEC 01 to 07).

## Risks

| Risk | Mitigation |
| --- | --- |
| Code or tests that assume `EntryFilter` has exactly two values (e.g. "both filters partition the list") | Existing tests are kept; the partition test stays limited to the two word-count filters; grep for `values()` usages when implementing. |
| `NO_FILTER` renamed later breaks stored `usage_log` rows | The enum Javadoc already forbids renaming values; `NO_FILTER` is added to that warning. |
| Docs say "two filters" in places not updated | Step 4 greps `docs/`, `CLAUDE.md` and `specs/` for the old claim. |
| Endpoint documented but not yet built | The section 4 row is added now; step 10 builds it. Until then the docs describe the target state, as for the other two endpoints. |

## What is **not** in this spec

- The controller, the service, the error mapping and any HTTP code.
- Changes to the parser, fetcher, cache, word counter or persistence code.
- Parameters, pagination or combined filters.

Each of those goes in its own spec.
