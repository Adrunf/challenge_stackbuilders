Base project using spring boot con Java 21, PostgreSQL, Flyway.

## robots.txt

Checked once on 2026-12-02 with `curl -A "HNCrawlerChallenge/1.0" https://news.ycombinator.com/robots.txt` (HTTP 200).

- **Front page `/`: allowed.** The only `Disallow` rules are `/collapse?`, `/context?`, `/fave?`, `/flag?`, `/hide?`, `/login`, `/logout`, `/r?`, `/reply?`, `/submitlink?`, `/vote?` and `/x?`. None of them is requested by this app.
- **`Crawl-delay: 30`** (seconds). The app only fetches `/`, and the parsed result is cached for 2 minutes (see Caching in `docs/business-rules.md`), so HN receives at most one request per 120 s, well above the requested delay.
- The app identifies itself with `User-Agent: HNCrawlerChallenge/1.0`.
- `robots.txt` is not read at runtime; this check is manual and should be repeated if the target URL changes.
