import EntryTable from "./EntryTable";

export default function App() {
  return (
    <main>
      <h1>HN Crawler</h1>
      <p className="subtitle">First 30 entries of Hacker News</p>
      <div className="buttons">
        <button type="button">Long titles</button>
        <button type="button">Short titles</button>
        <button type="button">All</button>
      </div>
      <EntryTable />
    </main>
  );
}
