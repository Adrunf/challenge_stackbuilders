import { useState } from "react";
import { ApiError, fetchEntries, UNREACHABLE_MESSAGE } from "./api";
import EntryTable from "./EntryTable";
import type { FilterKey, ViewState } from "./types";

const BUTTONS: { filter: FilterKey; label: string }[] = [
  { filter: "long", label: "Long titles" },
  { filter: "short", label: "Short titles" },
  { filter: "all", label: "All" },
];

export default function App() {
  const [view, setView] = useState<ViewState>({ status: "idle" });
  const loading = view.status === "loading";

  async function load(filter: FilterKey) {
    setView({ status: "loading", filter });
    try {
      const entries = await fetchEntries(filter);
      setView({ status: "success", filter, entries });
    } catch (error) {
      const message = error instanceof ApiError ? error.message : UNREACHABLE_MESSAGE;
      setView({ status: "error", filter, message });
    }
  }

  return (
    <main>
      <h1>HN Crawler</h1>
      <p className="subtitle">First 30 entries of Hacker News</p>
      <div className="buttons">
        {BUTTONS.map(({ filter, label }) => (
          <button key={filter} type="button" disabled={loading} onClick={() => load(filter)}>
            {label}
          </button>
        ))}
      </div>

      {view.status === "idle" && <p className="hint">Pick a filter to load the entries.</p>}
      {view.status === "loading" && (
        <p role="status" className="hint">
          Loading…
        </p>
      )}
      {view.status === "error" && (
        <p role="alert" className="error">
          {view.message}
        </p>
      )}
      {view.status === "success" &&
        (view.entries.length === 0 ? (
          <p className="hint">No entries match this filter.</p>
        ) : (
          <EntryTable entries={view.entries} />
        ))}
    </main>
  );
}
