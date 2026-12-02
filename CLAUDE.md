# CLAUDE.md

Guidance for Claude Code when working in this repository.

## Overview

Coding challenge: a Hacker News scraper (first 30 entries: number, title, points, comments) with two filters and usage logging. Spring Boot 3.2 (Java 21, PostgreSQL, Flyway, QueryDSL-JPA, Jsoup planned). Multi-module Gradle build; group `com.ec.app`, code under `com.ec.app.microservices`. Code comments and SQL in Spanish.

## Build configuration

Root `build.gradle` declares plugin versions and, in `subprojects {}`, Java 21, UTF-8, `-parameters` and the `dependencyManagement` block. Module dependencies are declared **without versions**; add versions in the root block. Gradle must run on JDK 17+ (use JDK 21).

## Commands

```bash
./gradlew build                                   # build all modules
./gradlew :app-base-services:bootRun              # run the app (port 8081)
./gradlew :app-base-services:test
./gradlew compileJava                             # regenerates QueryDSL Q-classes
docker compose up -d                              # local PostgreSQL 17 (reads .env; copy .env.example first)
```

Run locally with `SPRING_PROFILES_ACTIVE=dev`. The dev profile reads DB credentials from `.env` via `spring.config.import`, resolved relative to the working directory.

## Module layering

Dependencies flow `vo` ← `client` ← `core` ← `services`:

- **app-base-vo** – DTOs and the generic `config.Response<T>` envelope.
- **app-base-client** – contracts and model: JPA entities, `I*Repository` / `I*Service` interfaces. QueryDSL Q-classes are generated here.
- **app-base-core** – implementations: repositories, services, `BaseAppConfiguration`, `GlobalExceptionHandler`.
- **app-base-services** – the Spring Boot app (`HackerNewsApplication`), controllers, `application*.yaml`, Flyway migrations (`db/migration`).

## Conventions

- Repositories are QueryDSL (not Spring Data interfaces): extend `config.JPAQueryDslBaseRepository<T>` and implement the matching `I*Repository`. Project straight into DTOs with `Projections.bean`.
- Controllers return `Response<T>` wrapped in `ResponseEntity`.
- `ddl-auto: validate`: every schema change needs a Flyway migration (schema `base_app`).
