import { afterEach, describe, expect, it, vi } from "vitest";
import { ApiError, fetchEntries, UNREACHABLE_MESSAGE } from "./api";
import type { Entry } from "./types";

const entry: Entry = { rank: 1, title: "A title", points: 10, comments: 2 };

function mockFetch(body: unknown, status = 200) {
  const fn = vi.fn().mockResolvedValue(
    new Response(typeof body === "string" ? body : JSON.stringify(body), { status }),
  );
  vi.stubGlobal("fetch", fn);
  return fn;
}

afterEach(() => vi.unstubAllGlobals());

describe("fetchEntries", () => {
  it.each([
    ["long", "/entries/long-titles"],
    ["short", "/entries/short-titles"],
    ["all", "/entries"],
  ] as const)("requests the %s endpoint once", async (filter, path) => {
    const fn = mockFetch({ data: [entry], message: "OK", code: 200 });
    await fetchEntries(filter);
    expect(fn).toHaveBeenCalledTimes(1);
    expect(fn).toHaveBeenCalledWith(path);
  });

  it("returns the entries in the order received", async () => {
    const second = { ...entry, rank: 2 };
    mockFetch({ data: [second, entry], message: "OK", code: 200 });
    expect(await fetchEntries("all")).toEqual([second, entry]);
  });

  it("returns an empty list as is", async () => {
    mockFetch({ data: [], message: "OK", code: 200 });
    expect(await fetchEntries("long")).toEqual([]);
  });

  it("throws the envelope message on an error status", async () => {
    mockFetch({ data: null, message: "Source unavailable", code: 502 }, 502);
    await expect(fetchEntries("all")).rejects.toThrow(new ApiError("Source unavailable"));
  });

  it("throws the unreachable message when fetch rejects", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("network")));
    await expect(fetchEntries("all")).rejects.toThrow(UNREACHABLE_MESSAGE);
  });

  it("throws the unreachable message on a non-JSON body", async () => {
    mockFetch("<html>Bad Gateway</html>", 502);
    await expect(fetchEntries("all")).rejects.toThrow(UNREACHABLE_MESSAGE);
  });

  it("throws the unreachable message when the body is not the envelope", async () => {
    mockFetch({ foo: "bar" });
    await expect(fetchEntries("all")).rejects.toThrow(UNREACHABLE_MESSAGE);
  });
});
