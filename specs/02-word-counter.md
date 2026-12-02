# SPEC 02 — Word counter

> **Status:** Implemented
> **Depends on:** SPEC 01
> **Date:** 2026-12-02
> **Objective:** Implement in `app-base-core` a pure `WordCounter` that counts the words of an HN title according to the rule in `docs/business-rules.md` (section 2), with unit tests.

## Why this spec exists

SPEC 01 made `EntryFilter.matches(int wordCount)` receive an already computed count, because `app-base-vo` cannot depend on `core`. This spec provides that count. Step 6 will call `WordCounter.count(entry.title())` and pass the result to the enum. Keeping the rule in one plain class guarantees the service, the usage log and the tests count words identically.

## Scope

**In:**

- `WordCounter`: final class with a static `count(String title)` method returning the number of words.
- Unit tests covering every case in the business rule plus Unicode and null handling.

**Out of scope (for future specs):**

- Applying the filter to a list of entries (step 6).
- Parsing HN HTML or any I/O (steps 4 and 5).
- Caching the count or storing it in `usage_log`.
- Changes to `EntryFilter` or `EntryVO`.
- Language-specific tokenization (CJK, etc.): the rule is whitespace-based.

## Data model

This feature introduces no new data structures. It adds one stateless utility class.

Package `com.ec.app.microservices.entry` in `app-base-core/src/main/java/...`.

```java
public final class WordCounter {
    private WordCounter() { }
    public static int count(String title) { /* ... */ }
}
```

Rules (from `docs/business-rules.md`, section 2):

- Split on Unicode whitespace (includes NBSP ` `).
- A token is a word if it contains at least one `\p{L}` or `\p{N}` character.
- Tokens of only symbols or punctuation (`-`, `|`, `–`, `&`) are not words.
- Joined tokens (`self-explained`, `C++`, `node.js`) are one word.
- `null`, empty and blank titles return `0`; the method never throws.
- The "has a letter or digit" pattern is compiled once, as a private constant.

## Implementation plan

1. Create `WordCounter` with the final class, private constructor and a `count` that handles `null`/blank and splits on Unicode whitespace. Verify: `./gradlew :app-base-core:compileJava` compiles.
2. Add the letter-or-digit check per token and the precompiled constants. Verify: `./gradlew compileJava` compiles all modules.
3. Create `app-base-services/src/test/java/com/ec/app/microservices/entry/WordCounterTest.java` (JUnit 5 + AssertJ, no Spring). Verify: `./gradlew :app-base-services:test` is green.

## Acceptance criteria

- [x] `./gradlew build` finishes without errors.
- [x] `WordCounter.count("This is - a self-explained example")` returns `5`.
- [x] `count(null)`, `count("")` and `count("   ")` return `0`.
- [x] `count("- | – &")` returns `0`.
- [x] `count("C++ node.js self-explained")` returns `3`.
- [x] `count("  leading   and trailing  ")` returns `3` (multiple spaces and edges are ignored).
- [x] `count("one two")` returns `2` (NBSP separates words).
- [x] `count("Ünïcode 日本語 42")` returns `3` (Unicode letters and digits count).
- [x] `WordCounter` has a private constructor and no Spring annotations or imports.
- [x] `WordCounterTest` covers all previous criteria and passes with `./gradlew :app-base-services:test`.
- [x] `app-base-core/build.gradle` has no new dependencies.

## Decisions

- **Yes:** final class with a static method. Pure rule, no state, trivial to test; the project convention is "plain Java, no Spring" for business rules.
- **No:** `@Component` bean. Adds Spring and injection to something with no collaborators.
- **Yes:** `count(null)` returns `0`. Same as blank; the counter should not be the place where a bad title explodes.
- **No:** throwing `NullPointerException`. It would force every caller to guard against null.
- **Yes:** Unicode-aware whitespace splitting. HN titles may contain NBSP, which would otherwise glue two words into one token.
- **Yes:** `app-base-core`, package `entry`. Same sub-package name across modules, as `CLAUDE.md` requires; tests live in `app-base-services`, the only module with test dependencies (as in SPEC 01).
- **No:** a subpackage like `entry.filter`. One class does not justify it.
- **No:** returning the list of words. Only the count is needed.

## Risks

| Risk | Mitigation |
| --- | --- |
| `String.split("\\s+")` without Unicode flag misses NBSP | Use a `Pattern` with `UNICODE_CHARACTER_CLASS`; covered by the NBSP test. |
| Leading whitespace yields an empty first token on split | Strip first or skip empty tokens; covered by the leading/trailing test. |
| `\p{L}` misses combining marks alone | Acceptable: a token of only marks is not a real word. |

## What is **not** in this spec

- Filtering or sorting entries.
- Parser, fetcher, cache, persistence, service or controller.
- Any change to `EntryFilter` or `EntryVO`.

Each of those goes in its own spec.
