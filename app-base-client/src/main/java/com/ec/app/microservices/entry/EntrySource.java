package com.ec.app.microservices.entry;

/**
 * Where the entries of a request came from: a fresh fetch of HN or the cache.
 */
public enum EntrySource {
    LIVE,
    CACHE
}
