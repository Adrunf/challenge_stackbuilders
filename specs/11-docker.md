# SPEC 11 — Docker end to end

> **Status:** Implemented
> **Depends on:** SPEC 07, SPEC 10
> **Date:** 2026-12-03
> **Objective:** Make `docker compose up --build` start PostgreSQL 17 and the app together from a clean clone (multi-stage `Dockerfile`, `app` service in `docker-compose.yml`, `/actuator/health`), and verify by hand that the three endpoints work and write `usage_log` rows.

## Why this spec exists

Step 11 of `CLAUDE.md` says "verify `docker compose up` + `Dockerfile` run the app end to end". Today that is not true:

- The `Dockerfile` copies `app-base-services/build/libs/*.jar`, so the JAR must be built on the host first. A reviewer with a clean clone gets a failed build.
- `docker-compose.yml` only has the `db` service; nothing starts the app. `application-docker.yaml` (host `db`) exists but is never used.
- `.env.example` is referenced by `CLAUDE.md` but does not exist in the repository (`.env` is git-ignored).
- Nothing tells a caller whether the app and its database are up, other than calling a business endpoint (which writes a `usage_log` row and hits Hacker News).

## Scope

**In:**

- `Dockerfile` rewritten as multi-stage: a JDK 21 stage builds `:app-base-services:bootJar` with the Gradle wrapper, and a distroless Java 21 stage copies the JAR. Same final image family as today (`gcr.io/distroless/java21-debian12`), port `8081`, `SPRING_PROFILES_ACTIVE=docker`.
- `app` service in `docker-compose.yml`: `build: .`, `depends_on: db` with `condition: service_healthy`, port `8081:8081`, database variables taken from `.env` (`POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`).
- `.dockerignore` excluding `.git`, `.gradle`, `.idea`, `build`, `.env` and `specs`/`docs` that the build does not need, so the secrets file never enters the build context or the image.
- Dependency `spring-boot-starter-actuator` in `app-base-services/build.gradle` (version declared once in the root `dependencyManagement` block, as for the other Spring Boot starters). Only the `health` endpoint is exposed (`management.endpoints.web.exposure.include: health`) in `application.yaml`.
- `.env.example` with the four variables and placeholder values (`POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_PORT`).
- A manual smoke check (documented in the spec, not scripted) against the running containers.
- Update `docs/business-rules.md`, section 4 (API), with the `GET /actuator/health` endpoint and its envelope exception, and fix any Docker statement that stops being true.

**Out of scope (for future specs):**

- A Docker `HEALTHCHECK` / compose `healthcheck` for the `app` service (distroless has no shell or `curl`; changing the base image was discarded).
- A `smoke.sh` or any automated end-to-end test (`@SpringBootTest`, Testcontainers with the app image, fake HN server).
- Running the container as a non-root user, image size tuning, layered JARs, build cache mounts.
- Production deployment, TLS, reverse proxy, secrets management, CI pipeline.
- Other Actuator endpoints (`info`, `metrics`, `prometheus`) or Actuator security.
- The README (step 12) and the Angular UI (step 13).
- Any change to the controller, service, cache, fetcher, parser, filterer, entities or Flyway migrations.

## Data model

This feature introduces no new data structures. It adds build and runtime configuration only.

Shape of the new `Dockerfile` (not final text):

```dockerfile
FROM eclipse-temurin:21-jdk AS build
# copy gradle wrapper, build files and sources; run: ./gradlew :app-base-services:bootJar --no-daemon

FROM gcr.io/distroless/java21-debian12
# copy the bootJar from the build stage as /app/app.jar
EXPOSE 8081
ENV SPRING_PROFILES_ACTIVE=docker
ENTRYPOINT ["java", "-jar", "app.jar"]
```

Shape of the new compose service:

```yaml
app:
  build: .
  depends_on:
    db:
      condition: service_healthy
  environment:
    POSTGRES_DB: ${POSTGRES_DB}
    POSTGRES_USER: ${POSTGRES_USER}
    POSTGRES_PASSWORD: ${POSTGRES_PASSWORD}
  ports:
    - "8081:8081"
```

Rules (to be written in `docs/business-rules.md`, section 4):

- `GET /actuator/health` is the only Actuator endpoint exposed. It answers `200 {"status":"UP"}` when the app and the database are reachable and `503 {"status":"DOWN"}` otherwise.
- `/actuator/health` is an operational endpoint, not part of the `/entries` API: it does **not** use the `Response<T>` envelope and does **not** write a `usage_log` row (that row is written by `EntryService`, which the endpoint never calls).
- The `docker` profile reads the database settings from environment variables set by compose; it does not read `.env` itself (`spring.config.import` exists only in the `dev` profile).

## Implementation plan

1. Add `spring-boot-starter-actuator` to the `dependencySet` in the root `build.gradle` and to `app-base-services/build.gradle`; add `management.endpoints.web.exposure.include: health` to `application.yaml`. Verify: `./gradlew build` is green; with `SPRING_PROFILES_ACTIVE=dev` and `docker compose up -d db`, `curl http://localhost:8081/actuator/health` returns `{"status":"UP"}` and `/actuator/env` returns `404`.
2. Create `.dockerignore` and `.env.example`. Verify: `git ls-files` lists `.env.example` and not `.env`; `.dockerignore` lists `.env`.
3. Rewrite the `Dockerfile` as multi-stage. Verify: `docker build -t hn-crawler .` finishes without a JAR built on the host (run it after `./gradlew clean`), and `docker image ls hn-crawler` shows the image.
4. Add the `app` service to `docker-compose.yml`. Verify: `docker compose config` is valid and shows the three variables resolved from `.env`.
5. Run the manual smoke check (see acceptance criteria) with `docker compose up --build -d`. Verify: every item of the smoke list passes; fix configuration (not application code) if one fails.
6. Update `docs/business-rules.md`, section 4, with the Actuator rules; fix any outdated Docker statement. Verify: `./gradlew build` is green (Docker running).

## Acceptance criteria

- [x] `./gradlew build` finishes without errors (Docker running).
- [x] `docker build .` succeeds from a clean tree: no `build/` directory and no prebuilt JAR on the host.
- [x] The final image is based on `gcr.io/distroless/java21-debian12` and contains no `.env` file (`docker run --rm --entrypoint ...` is not possible on distroless; check with `docker history` / `.dockerignore` content instead).
- [x] `.dockerignore` excludes `.env`, `.git`, `.gradle`, `.idea` and `build`.
- [x] `.env.example` is tracked by git, `.env` is not, and `.env.example` has the four variables with placeholder values only.
- [x] `docker compose up --build -d` starts `db` and `app`; `app` starts only after `db` reports healthy, and `docker compose ps` shows both running.
- [x] Smoke: `curl -i http://localhost:8081/actuator/health` returns `200` with `"status":"UP"`.
- [x] Smoke: `curl http://localhost:8081/entries` returns `200`, `$.code == 200`, `$.message == "OK"` and `$.data` has 30 items, each with `rank`, `title`, `points` and `comments` (HN reachable from the container).
- [x] Smoke: `GET /entries/long-titles` and `GET /entries/short-titles` return `200`, and their lists together contain the same 30 ranks as `/entries`.
- [x] Smoke: after the three calls, `docker compose exec db psql -U <user> -d <db> -c "SELECT filter_applied, status, source FROM challenge_app.usage_log"` shows exactly 3 rows, one per filter, all `OK`; the first is `LIVE` and the others `CACHE` (cache TTL 120 s).
- [x] Smoke: the Flyway migration `V1` ran on the fresh volume (`challenge_app.flyway_schema_history` has one successful row).
- [x] Smoke: `docker compose stop db` then `curl -i http://localhost:8081/actuator/health` returns `503`; after `docker compose start db` it returns `200` again.
- [x] `GET /actuator/env`, `/actuator/beans` and `/actuator/metrics` return `404`; only `health` is exposed.
- [x] `/actuator/health` calls leave `usage_log` unchanged (row count before equals row count after).
- [x] The application code (controller, service, cache, fetcher, parser, filterer, entities, migrations) is unchanged; only `build.gradle` (actuator), `application.yaml`, `Dockerfile`, `docker-compose.yml`, `.dockerignore`, `.env.example` and `docs/business-rules.md` change.
- [x] `docs/business-rules.md`, section 4, documents `/actuator/health`, its non-envelope response and the fact that it is not logged.

## Decisions

- **Yes:** multi-stage `Dockerfile`. A reviewer runs one command on a clean clone and needs only Docker, not a JDK or a prebuilt JAR.
- **No:** keeping the copy-a-prebuilt-JAR `Dockerfile`. It needs a manual `bootJar` step that is easy to forget and fails with an unhelpful `COPY` error.
- **Yes:** `eclipse-temurin:21-jdk` for the build stage and the existing distroless Java 21 image for runtime. Small runtime, no shell, same family already chosen in the base project.
- **Yes:** `app` service inside the existing `docker-compose.yml`, waiting for `db` to be healthy. `db` already has a `healthcheck`, so the dependency is reliable and Flyway never starts against a database that is not ready.
- **No:** a separate `docker-compose.app.yml` or running the app with a manual `docker run`. More steps for the reviewer.
- **Yes:** database variables passed with `environment` from `.env` interpolation. The `docker` profile already reads `POSTGRES_*`; no change to `application-docker.yaml` is needed.
- **Yes:** `.dockerignore` with `.env`. The build context is sent to the Docker daemon; the secrets file must not travel with it.
- **Yes:** `.env.example` is created now. `CLAUDE.md` already tells readers to copy it, and `.env` is git-ignored, so a clean clone has nothing to copy.
- **Yes:** Actuator with only `health` exposed. It gives a way to check app + database readiness without calling a business endpoint (which would write a `usage_log` row and hit Hacker News).
- **No:** other Actuator endpoints. They expose configuration and internals and are not needed here; exposing only `health` is explicit, not left to the defaults.
- **No:** a Docker `HEALTHCHECK` for `app`. Distroless has no shell or `curl`, and switching the runtime image only to run a health probe makes the image larger and less minimal. The endpoint is checked by hand with `curl` from the host.
- **Yes:** the health response is not wrapped in `Response<T>`. It is an operational endpoint with Spring's own format that tools (orchestrators, load balancers) understand; wrapping it would need custom code.
- **Yes:** manual smoke check with `curl` and `psql`, not a script. The same approach as SPEC 10; a one-time check does not need a maintained script.
- **No:** `smoke.sh` and an automated end-to-end test. They need a fake HN or live network access in tests and belong in their own spec if wanted.
- **No:** non-root user. Out of scope here; the `:nonroot` distroless variant is a one-line change for a later spec.

## Risks

| Risk | Mitigation |
| --- | --- |
| Flyway 9.22.3 does not support PostgreSQL 17 (support warning or failure on the fresh database) | Step 5 runs it on a fresh `postgres:17` volume. Tests already run against PostgreSQL 17 with Testcontainers (SPEC 07), so a failure here would be configuration, not a new problem; if Flyway refuses, the fix is a version change in `app-base-services/build.gradle` done as part of this spec. |
| The container cannot reach `news.ycombinator.com` (corporate proxy, no internet), so `/entries` answers `502` | The smoke check states HN must be reachable; a `502` with `Source unavailable` and an `ERROR` row in `usage_log` is the expected degraded behavior, not a Docker failure. |
| `gradlew` has Windows line endings or lost the execute bit in the build context | `.gitattributes` already exists; the build stage runs `sh ./gradlew` or `chmod +x` if the first build shows `permission denied` / `bad interpreter`. |
| First `docker build` is slow (downloads Gradle and dependencies on every build) | Accepted for this scope; copying the Gradle files before the sources lets Docker reuse the dependency layer when only code changes. |
| Port `5432` or `8081` already in use on the host | `POSTGRES_PORT` is configurable in `.env`; for `8081` the reviewer stops the local `bootRun`. Documented in the README (step 12). |
| `.env` values with special characters break variable interpolation in compose | `.env.example` uses simple placeholder values; the README (step 12) mentions it. |
| Actuator pulls extra auto-configuration that changes startup (for example health indicators for other components) | Only the database health indicator applies; the smoke check covers `UP` and `DOWN`, and `./gradlew build` still has to pass. |

## What is **not** in this spec

- A Docker `HEALTHCHECK` for the `app` service, `smoke.sh`, or any automated end-to-end test.
- Non-root user, image optimization, CI, production deployment, TLS or reverse proxy.
- Actuator endpoints other than `health`, or securing Actuator.
- Changes to application code, the API contract of `/entries*`, the cache or the `usage_log` schema.
- The README (step 12) and the Angular UI (step 13).

Each of those goes in its own spec.
