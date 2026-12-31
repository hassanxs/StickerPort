// Calls to the StickerPort Web api (same origin, under /api).

export type Quality = "best" | "balanced" | "small";

export interface SourceSticker {
  emoji: string;
  animated: boolean | null;
  preview: boolean;
}

export interface Source {
  id: string;
  kind: "telegram" | "signal";
  title: string;
  author: string;
  stickers: SourceSticker[];
}

export interface JobFile {
  name: string;
  kind: "wastickers" | "zip";
  count: number;
}

export interface JobStatus {
  status: "queued" | "running" | "done" | "failed";
  total: number;
  done: number;
  failed: number;
  error: string | null;
  files: JobFile[] | null;
  animated: boolean | null;
}

export class ApiError extends Error {
  /** True when the server couldn't be reached at all (no connection), not when it said no. */
  offline: boolean;

  constructor(message: string, offline = false) {
    super(message);
    this.offline = offline;
  }
}

async function call<T>(url: string, init?: RequestInit): Promise<T> {
  let res: Response;
  try {
    res = await fetch(url, init);
  } catch {
    throw new ApiError("Can't reach the server. Check your connection and try again.", true);
  }
  const body = await res.json().catch(() => null);
  if (!res.ok) {
    const detail = body && typeof body.detail === "string" ? body.detail : null;
    throw new ApiError(detail ?? "Something went wrong. Try again.");
  }
  return body as T;
}

function post<T>(url: string, data: unknown): Promise<T> {
  return call<T>(url, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(data),
  });
}

export const openPack = (link: string) => post<Source>("/api/sources", { link });

export const previewUrl = (sourceId: string, index: number) =>
  `/api/sources/${sourceId}/preview/${index}`;

export const startJob = (job: {
  source: string;
  indices: number[];
  quality: Quality;
  title: string;
  author: string;
}) => post<{ id: string }>("/api/jobs", job);

export const jobStatus = (id: string) => call<JobStatus>(`/api/jobs/${id}`);

export const fileUrl = (jobId: string, name: string) =>
  `/api/jobs/${jobId}/files/${encodeURIComponent(name)}`;
