import type { ApiErrorBody } from "./types";

const API_BASE = (import.meta.env.VITE_API_BASE_URL ?? "").replace(/\/$/, "");

export class ApiError extends Error {
  readonly status: number;
  readonly errorCode?: string;
  readonly fieldErrors: { field: string; message: string }[];
  readonly correlationId?: string;

  constructor(status: number, body: ApiErrorBody | null, fallback: string) {
    super(readableMessage(status, body, fallback));
    this.status = status;
    this.errorCode = body?.errorCode;
    this.fieldErrors = body?.fieldErrors ?? [];
    this.correlationId = body?.correlationId;
  }
}

function readableMessage(status: number, body: ApiErrorBody | null, fallback: string): string {
  if (body?.fieldErrors?.length) {
    return body.fieldErrors.map((item) => `${item.field}: ${item.message}`).join("; ");
  }
  if (body?.message && !looksLikeHtml(body.message)) {
    return body.message;
  }
  if (status === 401) {
    return "Authentication required. Sign in with Spotify again.";
  }
  if (status === 403) {
    return "The request was rejected. Refresh the page and try again.";
  }
  return fallback;
}

export async function csrfHeaders(): Promise<Record<string, string>> {
  const response = await fetch(`${API_BASE}/api/v1/csrf`, { credentials: "include" });
  if (!response.ok) {
    return {};
  }
  const body = (await response.json()) as { headerName?: string; token?: string };
  if (!body.headerName || !body.token) {
    return {};
  }
  return { [body.headerName]: body.token };
}

export async function apiRequest<T>(path: string, init: RequestInit = {}): Promise<T> {
  const method = (init.method ?? "GET").toUpperCase();
  const headers = new Headers(init.headers);
  if (init.body && !headers.has("Content-Type")) {
    headers.set("Content-Type", "application/json");
  }
  if (method !== "GET" && method !== "HEAD") {
    const csrf = await csrfHeaders();
    Object.entries(csrf).forEach(([key, value]) => headers.set(key, value));
  }

  const response = await fetch(`${API_BASE}${path}`, {
    ...init,
    method,
    headers,
    credentials: "include"
  });

  if (response.status === 204) {
    return undefined as T;
  }

  const text = await response.text();
  const parsed = text ? safeJson(text) : null;

  if (!response.ok) {
    throw new ApiError(response.status, parsed as ApiErrorBody | null, `Request failed (${response.status})`);
  }
  return parsed as T;
}

function safeJson(text: string): unknown {
  try {
    return JSON.parse(text);
  } catch {
    return { message: looksLikeHtml(text) ? undefined : text };
  }
}

function looksLikeHtml(value: string): boolean {
  return /<\/?[a-z][\s\S]*>/i.test(value);
}

export function apiBaseUrl(): string {
  return API_BASE;
}
