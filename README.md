<div align="center">

# 🟧 HN Crawler

**Scrapes the first 30 entries of [Hacker News](https://news.ycombinator.com/), filters them by title length and logs every request.**

![Java](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.2-6DB33F?logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-17-4169E1?logo=postgresql&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-ready-2496ED?logo=docker&logoColor=white)
![Gradle](https://img.shields.io/badge/Gradle-multi--module-02303A?logo=gradle&logoColor=white)

</div>

## ✨ Features

- **Scraper**: rank, title, points and comments of the first 30 HN entries (Jsoup).
- **Two filters + unfiltered option** based on the title word count.
- **Usage tracking**: one `usage_log` row per request, including failures.
- **In-memory cache** (Caffeine, 2 min TTL) so HN is hit at most once per TTL.
- **Web UI** (React): three buttons and a table at `http://localhost:3000`.
- **Health check** at `/actuator/health`.

## 🔌 API

Base URL `http://localhost:8081`. All responses use the envelope `{ data, message, code }`.

| Method | Endpoint | Filter | Order |
|---|---|---|---|
| `GET` | `/entries/long-titles` | Title with **more than 5 words** | `comments` desc |
| `GET` | `/entries/short-titles` | Title with **5 words or fewer** | `points` desc |
| `GET` | `/entries` | None (all entries) | `rank` asc |

```bash
curl http://localhost:8081/entries/long-titles
```

```json
{
  "data": [{ "rank": 3, "title": "Show HN: A tiny database in Rust", "points": 212, "comments": 87 }],
  "message": "OK",
  "code": 200
}
```

Errors keep the same envelope: `502` when HN is unreachable or its markup changed, `500` for unexpected errors.

> Words: whitespace-separated tokens containing at least one letter or digit. `"This is - a self-explained example"` → 5 words.

## 🚀 Run

### Docker (recommended)

```bash
cp .env.example .env      # set POSTGRES_PASSWORD
docker compose up --build
```

Starts PostgreSQL 17, the app on port `8081` and the UI on **http://localhost:3000** (nginx proxies `/entries` to the app). No local JDK or Node needed.

### Local

```bash
cp .env.example .env
docker compose up -d db                                   # PostgreSQL only
SPRING_PROFILES_ACTIVE=dev ./gradlew :app-base-services:bootRun
./gradlew build                                           # build + tests
```

Requires **JDK 21**. For the UI in development (needs Node 22+), with the backend running on `8081`:

```bash
cd web
npm install
npm run dev     # http://localhost:5173, proxies /entries to :8081
npm test        # Vitest + Testing Library
```

## 🧱 Stack

| Area | Technology |
|---|---|
| Language / framework | Java 21, Spring Boot 3.2 |
| Scraping | Jsoup |
| Cache | Caffeine |
| Persistence | PostgreSQL 17, Flyway, QueryDSL-JPA (Hibernate as JPA engine) |
| Frontend | React 19, Vite, TypeScript, served by nginx |
| Ops | Spring Boot Actuator, Docker multi-stage builds, Docker Compose |
| Tests | JUnit 5, Mockito, Testcontainers, Vitest, Testing Library |

## 🗂️ Architecture

Multi-module Gradle build (`com.ec.app`). Dependencies flow left to right:

```
app-base-vo  →  app-base-client  →  app-base-core  →  app-base-services
 VOs, Response    entities, enums,     scraper, filters,    Spring Boot app,
 envelope         I*Service/I*Repo     services, QueryDSL   controllers, Flyway
```

Business rules are plain Java (no Spring, no I/O); only the fetcher touches the network. Filters are defined once in the `EntryFilter` enum and reused by the service, the usage log and the tests.

## 🧠 Design decisions

- **Cache TTL 2 min**: HN's `robots.txt` sets `Crawl-delay: 30`; one request per 120 s respects it. Failed or empty fetches are never cached.
- **QueryDSL-JPA** over Spring Data: type-safe queries, repositories behind `I*Repository` contracts.
- **PostgreSQL for usage data**: durable and queryable (counts per filter, cache hit ratio, latency) with no extra infrastructure.
- **Descending order** for the filters (most popular first); ties broken by rank.
- **`X-Forwarded-For` ignored**: clients control it and could write arbitrary IPs into the log.
- **Logging never breaks the API**: a failure saving `usage_log` is logged and swallowed.

Full behavior spec: [`docs/business-rules.md`](docs/business-rules.md). Per-step specs: [`specs/`](specs).

## 🤖 robots.txt

Checked once on 2026-12-02 with `curl -A "HNCrawlerChallenge/1.0" https://news.ycombinator.com/robots.txt` (HTTP 200).

- **Front page `/`: allowed.** The only `Disallow` rules are `/collapse?`, `/context?`, `/fave?`, `/flag?`, `/hide?`, `/login`, `/logout`, `/r?`, `/reply?`, `/submitlink?`, `/vote?` and `/x?`. None of them is requested by this app.
- **`Crawl-delay: 30`** (seconds). The app only fetches `/`, and the parsed result is cached for 2 minutes, so HN receives at most one request per 120 s.
- The app identifies itself with `User-Agent: HNCrawlerChallenge/1.0`.
- `robots.txt` is not read at runtime; repeat this check if the target URL changes.

## 🧑‍💻 AI usage

Built with Claude Code following spec-driven steps: one spec per feature in `specs/`, one branch and pull request per spec, tests generated from each spec's acceptance criteria.
