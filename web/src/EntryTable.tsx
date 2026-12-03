import type { Entry } from "./types";

export default function EntryTable({ entries }: { entries: Entry[] }) {
  return (
    <table>
      <thead>
        <tr>
          <th>Rank</th>
          <th>Title</th>
          <th>Points</th>
          <th>Comments</th>
        </tr>
      </thead>
      <tbody>
        {entries.map((entry) => (
          <tr key={entry.rank}>
            <td>{entry.rank}</td>
            <td>{entry.title}</td>
            <td>{entry.points}</td>
            <td>{entry.comments}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}
