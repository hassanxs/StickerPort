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

// --- make your own ---

export interface Uploaded {
  id: string;
  kind: "still" | "animated" | "video";
  /** Videos only; null when the file doesn't say. */
  duration_ms: number | null;
}

/** Sends one file, reporting progress from 0 to 1. Uses XHR: fetch can't report upload progress. */
export function uploadFile(
  file: File,
  onProgress: (fraction: number) => void,
  strip?: { durations: number[] },
): Promise<Uploaded> {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    xhr.open("POST", strip ? `/api/uploads?durations=${strip.durations.join(",")}` : "/api/uploads");
    xhr.responseType = "json";
    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable) onProgress(e.loaded / e.total);
    };
    xhr.onload = () => {
      const body = xhr.response;
      if (xhr.status >= 200 && xhr.status < 300 && body?.id) resolve(body as Uploaded);
      else reject(new ApiError(typeof body?.detail === "string" ? body.detail : "This file couldn't be added."));
    };
    xhr.onerror = () =>
      reject(new ApiError("Can't reach the server. Check your connection and try again.", true));
    const form = new FormData();
    form.append("file", file);
    xhr.send(form);
  });
}

export interface OwnItem {
  upload: string;
  emoji?: string;
  start_ms?: number;
  length_ms?: number;
}

export const startOwnJob = (job: {
  items: OwnItem[];
  quality: Quality;
  title: string;
  author: string;
}) => post<{ id: string }>("/api/own-jobs", job);

/** The subject of a picture cut out on the server: a PNG whose alpha keeps the subject. */
export async function cutout(picture: Blob): Promise<Blob> {
  const form = new FormData();
  form.append("file", picture, "picture.png");
  let res: Response;
  try {
    res = await fetch("/api/cutout", { method: "POST", body: form });
  } catch {
    throw new ApiError("Can't reach the server. Check your connection and try again.", true);
  }
  if (!res.ok) {
    const body = await res.json().catch(() => null);
    throw new ApiError(typeof body?.detail === "string" ? body.detail : "Background removal didn't work.");
  }
  return res.blob();
}

// --- My Packs and Telegram ---

export const jobStickers = (jobId: string) => call<{ n: number; emoji: string }[]>(`/api/jobs/${jobId}/stickers`);

export async function jobSticker(jobId: string, n: number): Promise<Blob> {
  const res = await fetch(`/api/jobs/${jobId}/stickers/${n}`);
  if (!res.ok) throw new ApiError("A sticker couldn't be saved. Convert the pack again.");
  return res.blob();
}

export const telegramBot = () => call<{ username: string }>("/api/telegram/bot");

export const telegramLogin = (user: Record<string, unknown>) =>
  post<{ session: string; name: string }>("/api/telegram/login", user);

export const telegramSend = (body: {
  session: string;
  title: string;
  items: { upload: string; emojis: string[] }[];
}) => post<{ id: string }>("/api/telegram/send", body);

export interface SendStatus {
  status: "queued" | "running" | "done" | "failed";
  done: number;
  total: number;
  link: string | null;
  error: string | null;
}

export const telegramSendStatus = (id: string) => call<SendStatus>(`/api/telegram/send/${id}`);

export const telegramCodeAvailable = () => call<{ available: boolean }>("/api/telegram/code");

export const telegramCode = (code: string) =>
  post<{ session: string; name: string }>("/api/telegram/code", { code });

/** The frames of an uploaded GIF or video clip, for the editor: a strip PNG and each frame's time. */
export async function editorFrames(
  uploadId: string,
  clip?: { start: number; length: number },
): Promise<{ strip: Blob; durations: number[] }> {
  const q = clip ? `?start_ms=${Math.round(clip.start)}&length_ms=${Math.round(clip.length)}` : "";
  let res: Response;
  try {
    res = await fetch(`/api/uploads/${uploadId}/frames${q}`);
  } catch {
    throw new ApiError("Can't reach the server. Check your connection and try again.", true);
  }
  if (!res.ok) {
    const body = await res.json().catch(() => null);
    throw new ApiError(typeof body?.detail === "string" ? body.detail : "This clip can't be opened for editing.");
  }
  const durations = (res.headers.get("X-Durations") ?? "").split(",").map(Number).filter((n) => n > 0);
  return { strip: await res.blob(), durations };
}

// --- occasion reminders ---

export const pushKey = () => call<{ key: string }>("/api/push/key");

export const pushSubscribe = (sub: PushSubscriptionJSON) => post<{ ok: boolean }>("/api/push/subscribe", sub);

export const pushUnsubscribe = (endpoint: string) => post<{ ok: boolean }>("/api/push/unsubscribe", { endpoint });
