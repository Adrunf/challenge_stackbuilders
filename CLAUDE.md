# CLAUDE.md

Guidance for Claude Code when working in this repository.

## Overview

Coding challenge: a web scraper for https://news.ycombinator.com/ ("HN") that extracts the **first 30 entries** (rank, title, points, comments), exposes **two filters** over them (plus an unfiltered option that returns all entries), and **stores usage data** for every request.

Stack: Spring Boot 3.2, Java 21, PostgreSQL 17, Flyway, QueryDSL-JPA (Hibernate is only the JPA engine underneath), Jsoup, Caffeine, JUnit 5 + Mockito. Optional UI: React + Vite + TypeScript in `web/` (Vitest), outside the Gradle build. Multi-module Gradle build; group `com.ec.app`, code under `com.ec.app.microservices`. Documentation, code, comments and commit messages are in **English**.

## Business rules (source of truth)

All behavior is specified in `docs/business-rules.md`, with one section per area: **Scraping** (fields, HN edge cases, caching), **Filtering** (word counting, the filters, ordering), **Usage tracking** (`usage_log` table) and **API** (endpoints, errors). **Read the relevant section before touching a feature and update it in the same commit as any behavior change.**

## Build and commands

```bash
./gradlew build                          # build all modules
./gradlew :app-base-services:bootRun     # run the app (port 8081)
./gradlew :app-base-services:test
./gradlew compileJava                    # regenerates QueryDSL Q-classes
docker compose up -d                     # local PostgreSQL 17 (copy .env.example to .env first)
cd web && npm run dev                    # React UI on :5173, proxies /entries to :8081
cd web && npm test                       # UI tests (Vitest)
```

- Gradle needs JDK 17+; use **JDK 21**.
- Run locally with `SPRING_PROFILES_ACTIVE=dev`. The dev profile reads DB credentials from `.env` via `spring.config.import`, resolved relative to the working directory.
- Versions live only in the root `build.gradle` `dependencyManagement` block; module `build.gradle` files declare dependencies without versions.

## Architecture

Dependencies flow `vo` <- `client` <- `core` <- `services`:

- **app-base-vo** – VOs (value objects) and the generic `config.Response<T>` envelope.
- **app-base-client** – contracts and model: JPA entities, enums, `I*Repository` / `I*Service` interfaces. QueryDSL Q-classes are generated here.
- **app-base-core** – implementations: scraper, filter logic, services, QueryDSL repositories, `BaseAppConfiguration`, `GlobalExceptionHandler`.
- **app-base-services** – Spring Boot app (`HackerNewsApplication`), controllers, `application*.yaml`, Flyway migrations (`db/migration`).

Each feature uses the **same sub-package name** across modules (e.g. `entry`, `usage`), as the base project did for `person`.

### Conventions

- Repositories are QueryDSL, not Spring Data interfaces: extend `config.JPAQueryDslBaseRepository<T>` and implement the matching `I*Repository`.
- Controllers return `Response<T>` wrapped in `ResponseEntity`.
- `ddl-auto: validate`: every schema change needs a Flyway migration (schema `challenge_app`).
- Business rules live in plain Java classes (no Spring, no I/O) so they are trivially unit-testable. Parsing takes an HTML `String`/`Document`; only a thin fetcher touches the network.
- No duplicated logic: all filters are defined once (see Filtering in `docs/business-rules.md`) and reused by the service, the usage log and the tests.

## Steps to complete the exercise

Work incrementally: **one step = one commit** (Conventional Commits, e.g. `feat(scraper): parse HN entries`). Keep the build green at every commit. Tests are produced with the `/spec` skill, so no step below is dedicated to them.

1. **Baseline commit** – commit the cleaned base project (`chore: add base multi-module Spring Boot project`).
2. **Domain model** – in `app-base-vo`/`client`: `EntryVO` (rank, title, points, comments) and the `EntryFilter` enum with its three values: the two word-count filters and `NO_FILTER` (added by SPEC 08; see Filtering in `docs/business-rules.md`). No behavior beyond the model.
3. **Word counter** – pure `WordCounter` implementing the counting rule.
4. **HN parser** – `HackerNewsParser` turns an HTML string into at most 30 `EntryVO`s, handling the edge cases in the Scraping section. Save a real HN page under `app-base-services/src/test/resources/fixtures/` for offline use.
5. **HN fetcher** – Jsoup HTTP fetch with User-Agent, timeout and error mapping; check `robots.txt` once and record the result in the README.
6. **Filter logic** – apply the `EntryFilter` predicate and ordering to the entries.
7. **Cache** – Caffeine cache with TTL around the fetch+parse result (see Scraping in `docs/business-rules.md`).
8. **Persistence** – Flyway migration `V1__create_usage_log.sql`, `UsageLogEntity`, `IUsageLogRepository` + QueryDSL implementation (see Usage tracking in `docs/business-rules.md`).
9. **Service orchestration** – `EntryService` runs: get entries (cache/live) -> apply filter -> record usage (also on failure) -> return result.
10. **REST API** – controller with three endpoints (`/entries/long-titles`, `/entries/short-titles` and the unfiltered `/entries`), error handling and response envelope (see API in `docs/business-rules.md`).
11. **Docker** – verify `docker compose up` + `Dockerfile` run the app end to end.
12. **README** – how to run, endpoints, design decisions and trade-offs (cache TTL, why QueryDSL-JPA, why Postgres for usage data, edge cases chosen), `robots.txt` note, AI-usage note.
13. **(Optional, last)** React UI (`web/`, SPEC 12): one page with three buttons (long titles, short titles, all) and a table, served by nginx as the `web` compose service. Only if time remains; the backend quality matters more.

## Non-goals

Crawling beyond the HN front page, pagination past 30 entries, authentication, a stats/analytics endpoint, background scheduling.
