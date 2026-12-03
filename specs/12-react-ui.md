# SPEC 12 — React UI

> **Status:** Implemented
> **Depends on:** SPEC 10, SPEC 11
> **Date:** 2026-12-03
> **Objective:** Add a one-page React UI in `web/` (Vite + TypeScript) with three buttons (long titles, short titles, all) and a table of entries, served by nginx as a `web` service in `docker-compose.yml` that proxies `/entries` to the app.

## Why this spec exists

Step 13 of `CLAUDE.md` describes an optional UI: "one page with two filter buttons and a table", written for Angular. This spec changes two things on purpose:

- **React instead of Angular.** The requirement is the page, not the framework. `CLAUDE.md` and the README are updated in the same change so they do not contradict the code.
- **A third button.** `GET /entries` (`NO_FILTER`, SPEC 08) already exists and would otherwise be unused by the UI.

The backend has no CORS configuration and SPEC 10 left CORS out of scope. The UI therefore calls the API through a same-origin proxy (Vite in development, nginx in Docker) and the Java code does not change.

## Scope

**In:**

- `web/` at the repository root: a Vite + React + TypeScript project, outside the Gradle modules so `./gradlew build` is not affected.
- One page with:
  - three buttons: `Long titles` (`/entries/long-titles`), `Short titles` (`/entries/short-titles`), `All` (`/entries`);
  - a table with columns `Rank`, `Title`, `Points`, `Comments`, rows in the order returned by the API;
  - states: idle (before any click), loading, success, empty list, error.
- `fetch` calls to relative paths (`/entries...`); the response is read as the `Response<T>` envelope (`data`, `message`, `code`).
- Error handling: on a non-2xx response the UI shows the envelope `message` (for example `Source unavailable`); on a network failure or a body that is not the envelope it shows `Could not reach the server`.
- Vite dev server on port `5173` with a proxy for `/entries` to `http://localhost:8081`.
- `web/Dockerfile` (multi-stage: Node builds, nginx serves the static files) and `web/nginx.conf` (serves `/`, proxies `/entries` to `http://app:8081`).
- `web` service in `docker-compose.yml`: `build: ./web`, `depends_on: app`, port `3000:80`.
- Tests with Vitest + Testing Library (jsdom, `fetch` mocked): `npm test`.
- `.gitignore` entries for `web/node_modules` and `web/dist`; `web/.dockerignore` excluding the same.
- Update `CLAUDE.md` (step 13 and stack line: React instead of Angular), `docs/business-rules.md` (section 4: UI and proxy; Running in Docker) and `README.md` (stack, run, endpoints).

**Out of scope (for future specs):**

- Any change to Java code, the API contract, CORS, `usage_log` or Flyway migrations.
- Client-side sorting, search, pagination, auto-refresh, or showing whether the data came from cache or live.
- UI library, CSS framework, router, state-management library, dark mode.
- Authentication, HTTPS, production deployment, CI pipeline.
- Browser end-to-end tests (Playwright, Cypress).
- A `HEALTHCHECK` for `web`.

## Data model

This feature introduces no new backend data. The UI mirrors the existing API contract in `web/src/types.ts` (shape only):

```ts
export interface Entry { rank: number; title: string; points: number; comments: number }
export interface ApiResponse<T> { data: T | null; message: string; code: number }

export type FilterKey = "long" | "short" | "all";

export const ENDPOINTS: Record<FilterKey, string> = {
  long: "/entries/long-titles",   // MORE_THAN_FIVE_WORDS
  short: "/entries/short-titles", // UP_TO_FIVE_WORDS
  all: "/entries",                // NO_FILTER
};

export type ViewState =
  | { status: "idle" }
  | { status: "loading"; filter: FilterKey }
  | { status: "success"; filter: FilterKey; entries: Entry[] }
  | { status: "error"; filter: FilterKey; message: string };
```

Files that appear (names are the contract):

```
web/
  package.json            vite.config.ts   tsconfig.json   index.html
  Dockerfile              nginx.conf       .dockerignore
  src/main.tsx            src/App.tsx      src/api.ts      src/types.ts
  src/EntryTable.tsx      src/styles.css
  src/App.test.tsx        src/api.test.ts
```

Rules (to be written in `docs/business-rules.md`, section 4):

- The UI never filters, counts words or sorts: it shows the list exactly as the endpoint returns it.
- The UI is served at `/` and the API at `/entries*` on the same origin (`http://localhost:3000` in Docker). nginx forwards `/entries` unchanged, including the client's `User-Agent`; the client IP stored in `usage_log` is the nginx container's address (same trade-off as any reverse proxy, see `client_ip` in SPEC 10).
- Every button click is one API call and therefore one `usage_log` row. Loading the page itself calls nothing.
- While a request is loading, the buttons are disabled so one click produces one request.

## Implementation plan

1. Create the Vite + React + TypeScript project in `web/` with an `App` that renders the three buttons and an empty table. Add `web/node_modules` and `web/dist` to `.gitignore`. Verify: `cd web && npm install && npm run build` succeeds; `npm run dev` shows the page on `http://localhost:5173`.
2. Add `types.ts` and `api.ts` (`fetchEntries(filter)` returns `Entry[]` or throws an error carrying the message to show). Add the dev proxy for `/entries` in `vite.config.ts`. Verify: with the backend running (`SPRING_PROFILES_ACTIVE=dev`), `npm run dev` and a click shows rows; no CORS error in the browser console.
3. Implement the `ViewState` handling in `App.tsx` and `EntryTable.tsx` (idle, loading with disabled buttons, success, empty message, error message). Verify: stop the backend and click: the error state appears; start it and click again: the table appears.
4. Add Vitest + Testing Library with `src/api.test.ts` and `src/App.test.tsx` (`fetch` mocked). Verify: `npm test` is green.
5. Add `web/Dockerfile`, `web/nginx.conf` and `web/.dockerignore`. Verify: `docker build -t hn-crawler-web ./web` succeeds from a tree without `web/node_modules` or `web/dist`.
6. Add the `web` service to `docker-compose.yml`. Verify: `docker compose config` is valid; `docker compose up --build -d` starts `db`, `app` and `web`; `http://localhost:3000` shows the page and a click returns rows through nginx.
7. Update `CLAUDE.md`, `docs/business-rules.md` and `README.md`. Verify: `./gradlew build` is green (Docker running) and no document still says Angular.

## Acceptance criteria

- [x] `./gradlew build` finishes without errors (Docker running) and the Java code is unchanged.
- [x] `cd web && npm ci && npm run build && npm test` succeed from a clean clone.
- [x] Before any click the page shows the three buttons and no table rows.
- [x] Clicking `Long titles`, `Short titles` and `All` requests exactly `/entries/long-titles`, `/entries/short-titles` and `/entries` (asserted in tests on the `fetch` mock), one request per click.
- [x] On success the table shows one row per entry with `rank`, `title`, `points` and `comments`, in the API's order.
- [x] An empty `data` list shows an empty-state message and no table rows.
- [x] A `502` envelope with `message: "Source unavailable"` shows that message in the error state.
- [x] A network failure (rejected `fetch`) or a non-JSON body shows `Could not reach the server`.
- [x] While loading, the three buttons are disabled and a loading indicator is visible.
- [x] The UI code contains no filtering, word counting or sorting of entries.
- [x] In development, `npm run dev` at `http://localhost:5173` loads data through the Vite proxy with no CORS error.
- [x] `docker compose up --build -d` starts `db`, `app` and `web`; `docker compose ps` shows the three running.
- [x] `curl http://localhost:3000/` returns the HTML page and `curl http://localhost:3000/entries` returns `200` with the envelope and 30 items.
- [x] After one click on each of the three buttons, `usage_log` has exactly 3 new rows, one per `filter_applied`; loading the page adds none.
- [x] `web/node_modules` and `web/dist` are not tracked by git and not copied into the image (`web/.dockerignore`).
- [x] `CLAUDE.md`, `docs/business-rules.md` and `README.md` describe the React UI, the `web` service and the proxy; none mentions Angular.

## Decisions

- **Yes:** React with Vite and TypeScript. Vite is the recommended way to start a plain React single-page app; TypeScript types the `Response<T>` envelope so a contract change shows up at build time.
- **No:** Angular, as `CLAUDE.md` said. The requirement is a page, not a framework, and the user chose React; the documents are updated so they stay consistent.
- **No:** Next.js. No server rendering or routing is needed for one page.
- **Yes:** same-origin proxy (Vite in development, nginx in Docker). The Java backend, its tests and SPEC 10 stay untouched and there is no allowed-origin setting to maintain.
- **No:** CORS in Spring. It changes the backend and needs per-environment configuration for something a proxy solves with a few lines.
- **Yes:** `web/` at the repository root, outside the Gradle modules. The Java build does not depend on Node and the reviewer can ignore the folder.
- **Yes:** nginx serving the built static files in the `web` container. The final image has no Node; the build stage is thrown away, the same idea as the multi-stage `Dockerfile` of SPEC 11.
- **Yes:** host port `3000` (nginx listens on `80` inside). Port `80` may be taken or need privileges on the reviewer's machine.
- **Yes:** a third button for `/entries`. The endpoint exists (SPEC 08) and showing all 30 entries makes the two filters easy to compare.
- **Yes:** data is loaded only on click, not on page load. Each click is one deliberate request, which keeps `usage_log` free of rows the user did not ask for.
- **Yes:** buttons disabled while loading. One click, one request, one `usage_log` row.
- **Yes:** show the envelope `message` on API errors. The backend already guarantees it is a fixed, safe text (SPEC 10).
- **No:** UI library, CSS framework, router or state library. One page and one piece of state do not need them; plain CSS in `styles.css`.
- **No:** sorting or filtering in the browser. The business rules (word counting, order) live only in the backend (`EntryFilter`); duplicating them would break the "no duplicated logic" convention.
- **Yes:** Vitest + Testing Library with `fetch` mocked. It verifies the state handling and the endpoint per button without a browser or a running backend.
- **No:** Playwright or Cypress. Heavy for one page; the manual smoke check through Docker covers the real wiring.

## Risks

| Risk | Mitigation |
| --- | --- |
| Reviewer has no Node installed | The Docker path (`docker compose up --build`) builds the UI inside the `web` image; Node is only needed for `npm run dev` and `npm test`. |
| nginx cannot resolve `app` when it starts before the app container exists | `depends_on: app` in compose; `app` and `web` share the default compose network, so the `app` hostname resolves. |
| `/entries` is both the API and a path nginx must not serve as a static file | `nginx.conf` has an explicit `location /entries` with `proxy_pass` before the static `location /`. |
| Behind nginx, `client_ip` in `usage_log` is the nginx container address | Accepted: `X-Forwarded-For` is ignored on purpose (SPEC 10); documented in `docs/business-rules.md`. |
| The proxy's default read timeout is shorter than a slow HN fetch (10 s Jsoup timeout) | The default nginx `proxy_read_timeout` is 60 s, above the app's 10 s; no change needed, checked in the smoke test. |
| `npm ci` in the image build is slow or fails offline | Copy `package.json` and the lockfile before the sources so Docker reuses the dependency layer; commit `package-lock.json`. |
| `web/` files are mistaken for part of the Gradle build | `settings.gradle` is not changed; acceptance criterion requires `./gradlew build` green with Java code unchanged. |

## What is **not** in this spec

- Changes to Java code, the API contract, CORS, `usage_log` or migrations.
- Sorting, search, pagination, auto-refresh, cache/live indicator.
- UI or CSS libraries, router, state management, dark mode.
- Authentication, HTTPS, production deployment, CI, browser end-to-end tests.
- A `HEALTHCHECK` for the `web` service.

Each of those goes in its own spec.
