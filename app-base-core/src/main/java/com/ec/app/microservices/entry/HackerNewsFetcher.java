package com.ec.app.microservices.entry;

import org.jsoup.Jsoup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Downloads the HN front page HTML (see Fetching in docs/business-rules.md).
 * It does not parse: the service chains it with {@link HackerNewsParser}.
 */
@Component
public class HackerNewsFetcher {

    private final String url;
    private final String userAgent;
    private final int timeoutMs;

    public HackerNewsFetcher(@Value("${hn.url}") String url,
                             @Value("${hn.user-agent}") String userAgent,
                             @Value("${hn.timeout-ms}") int timeoutMs) {
        this.url = url;
        this.userAgent = userAgent;
        this.timeoutMs = timeoutMs;
    }

    /**
     * @return the raw HTML of the front page
     * @throws SourceUnavailableException on timeout, connection failure or any non-2xx status
     */
    public String fetch() {
        try {
            // ignoreHttpErrors defaults to false: a non-2xx status throws HttpStatusException (an IOException)
            return Jsoup.connect(url)
                    .userAgent(userAgent)
                    .timeout(timeoutMs)
                    .execute()
                    .body();
        } catch (IOException e) {
            throw new SourceUnavailableException("Could not fetch " + url + ": " + e.getMessage(), e);
        }
    }
}
