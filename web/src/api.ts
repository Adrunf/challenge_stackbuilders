import { ENDPOINTS } from "./types";
import type { ApiResponse, Entry, FilterKey } from "./types";

export const UNREACHABLE_MESSAGE = "Could not reach the server";

export class ApiError extends Error {}

export async function fetchEntries(filter: FilterKey): Promise<Entry[]> {
  let body: ApiResponse<Entry[]>;
  let ok: boolean;
  try {
    const response = await fetch(ENDPOINTS[filter]);
    ok = response.ok;
    body = await response.json();
  } catch {
    throw new ApiError(UNREACHABLE_MESSAGE);
  }

  if (typeof body?.message !== "string" || typeof body?.code !== "number") {
    throw new ApiError(UNREACHABLE_MESSAGE);
  }
  if (!ok || !Array.isArray(body.data)) {
    throw new ApiError(body.message);
  }
  return body.data;
}
