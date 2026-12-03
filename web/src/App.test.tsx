import { afterEach, describe, expect, it, vi } from "vitest";
import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import App from "./App";

const entries = [
  { rank: 1, title: "First", points: 100, comments: 10 },
  { rank: 2, title: "Second", points: 50, comments: 5 },
];

function jsonResponse(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status });
}

function mockFetch(response: Response | Promise<Response>) {
  const fn = vi.fn().mockImplementation(() => Promise.resolve(response).then((r) => r.clone()));
  vi.stubGlobal("fetch", fn);
  return fn;
}

afterEach(() => vi.unstubAllGlobals());

describe("App", () => {
  it("shows the three buttons and no rows before any click", () => {
    render(<App />);
    expect(screen.getByRole("button", { name: "Long titles" })).toBeEnabled();
    expect(screen.getByRole("button", { name: "Short titles" })).toBeEnabled();
    expect(screen.getByRole("button", { name: "All" })).toBeEnabled();
    expect(screen.queryAllByRole("row")).toHaveLength(0);
  });

  it.each([
    ["Long titles", "/entries/long-titles"],
    ["Short titles", "/entries/short-titles"],
    ["All", "/entries"],
  ])("%s requests %s exactly once", async (label, path) => {
    const fn = mockFetch(jsonResponse({ data: entries, message: "OK", code: 200 }));
    render(<App />);
    await userEvent.click(screen.getByRole("button", { name: label }));
    await screen.findByRole("table");
    expect(fn).toHaveBeenCalledTimes(1);
    expect(fn).toHaveBeenCalledWith(path);
  });

  it("shows one row per entry in the API order", async () => {
    mockFetch(jsonResponse({ data: entries, message: "OK", code: 200 }));
    render(<App />);
    await userEvent.click(screen.getByRole("button", { name: "All" }));
    const rows = within(await screen.findByRole("table")).getAllByRole("row").slice(1);
    expect(rows).toHaveLength(2);
    expect(within(rows[0]).getAllByRole("cell").map((c) => c.textContent)).toEqual(["1", "First", "100", "10"]);
    expect(within(rows[1]).getAllByRole("cell").map((c) => c.textContent)).toEqual(["2", "Second", "50", "5"]);
  });

  it("shows an empty-state message and no rows for an empty list", async () => {
    mockFetch(jsonResponse({ data: [], message: "OK", code: 200 }));
    render(<App />);
    await userEvent.click(screen.getByRole("button", { name: "Long titles" }));
    expect(await screen.findByText("No entries match this filter.")).toBeInTheDocument();
    expect(screen.queryAllByRole("row")).toHaveLength(0);
  });

  it("shows the envelope message on an API error", async () => {
    mockFetch(jsonResponse({ data: null, message: "Source unavailable", code: 502 }, 502));
    render(<App />);
    await userEvent.click(screen.getByRole("button", { name: "All" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Source unavailable");
  });

  it("shows 'Could not reach the server' when fetch fails", async () => {
    vi.stubGlobal("fetch", vi.fn().mockRejectedValue(new TypeError("network")));
    render(<App />);
    await userEvent.click(screen.getByRole("button", { name: "All" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("Could not reach the server");
  });

  it("disables the buttons and shows a loading indicator while loading", async () => {
    let resolve!: (r: Response) => void;
    const pending = new Promise<Response>((r) => (resolve = r));
    mockFetch(pending);
    render(<App />);
    await userEvent.click(screen.getByRole("button", { name: "All" }));

    expect(screen.getByRole("status")).toHaveTextContent("Loading");
    for (const name of ["Long titles", "Short titles", "All"]) {
      expect(screen.getByRole("button", { name })).toBeDisabled();
    }

    resolve(jsonResponse({ data: entries, message: "OK", code: 200 }));
    await screen.findByRole("table");
    expect(screen.getByRole("button", { name: "All" })).toBeEnabled();
  });
});
