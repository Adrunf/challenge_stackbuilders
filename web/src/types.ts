export interface Entry {
  rank: number;
  title: string;
  points: number;
  comments: number;
}

export interface ApiResponse<T> {
  data: T | null;
  message: string;
  code: number;
}

export type FilterKey = "long" | "short" | "all";

export const ENDPOINTS: Record<FilterKey, string> = {
  long: "/entries/long-titles", // MORE_THAN_FIVE_WORDS
  short: "/entries/short-titles", // UP_TO_FIVE_WORDS
  all: "/entries", // NO_FILTER
};

export type ViewState =
  | { status: "idle" }
  | { status: "loading"; filter: FilterKey }
  | { status: "success"; filter: FilterKey; entries: Entry[] }
  | { status: "error"; filter: FilterKey; message: string };
