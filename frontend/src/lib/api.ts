import { ApiError } from "./errors";
import type {
  ComparisonResponse,
  ErrorPayload,
  GraphResponse,
  ImportJob,
  ImportRejection,
  LoginResponse,
  MeResponse,
  ModelType,
  Neighbor,
  ObservationItem,
  ObservationSummary,
  ObservationWindow,
  PageResponse,
  PredictionResponse,
  PredictionStatus,
  PredictionSummary,
} from "./types";

export const SESSION_TOKEN_KEY = "urbanflow_token";
export const SESSION_USER_KEY = "urbanflow_user";
export const SESSION_ROLE_KEY = "urbanflow_role";

let unauthorizedHandler: (() => void) | null = null;

export function setUnauthorizedHandler(handler: (() => void) | null): void {
  unauthorizedHandler = handler;
}

export function clearStoredSession(): void {
  if (typeof window === "undefined") {
    return;
  }
  window.sessionStorage.removeItem(SESSION_TOKEN_KEY);
  window.sessionStorage.removeItem(SESSION_USER_KEY);
  window.sessionStorage.removeItem(SESSION_ROLE_KEY);
}

function generateTraceId(): string {
  if (typeof globalThis.crypto !== "undefined" && typeof globalThis.crypto.randomUUID === "function") {
    return globalThis.crypto.randomUUID();
  }
  return `uf-${Date.now()}-${Math.random().toString(16).slice(2, 10)}`;
}

function getStoredToken(): string | null {
  if (typeof window === "undefined") {
    return null;
  }
  return window.sessionStorage.getItem(SESSION_TOKEN_KEY);
}

export interface RequestOptions {
  method?: "GET" | "POST" | "PUT" | "DELETE";
  body?: unknown;
  signal?: AbortSignal;
  skipAuthRedirect?: boolean;
}

export async function apiFetch<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const traceId = generateTraceId();
  const headers = new Headers();
  headers.set("X-Trace-Id", traceId);

  const token = getStoredToken();
  if (token) {
    headers.set("Authorization", `Bearer ${token}`);
  }

  let bodyPayload: string | undefined;
  if (options.body !== undefined) {
    headers.set("Content-Type", "application/json");
    bodyPayload = JSON.stringify(options.body);
  }

  const response = await fetch(path, {
    method: options.method ?? "GET",
    headers,
    body: bodyPayload,
    signal: options.signal,
  });

  if (response.ok) {
    if (response.status === 204) {
      return undefined as T;
    }
    return (await response.json()) as T;
  }

  let payload: ErrorPayload = {};
  try {
    payload = (await response.json()) as ErrorPayload;
  } catch {
    payload = {};
  }

  const retryAfterHeader = response.headers.get("Retry-After");
  const retryAfterParsed = retryAfterHeader ? Number.parseInt(retryAfterHeader, 10) : undefined;
  const retryAfter =
    retryAfterParsed !== undefined && !Number.isNaN(retryAfterParsed) ? retryAfterParsed : undefined;

  const isLoginRequest = path.startsWith("/api/auth/login");
  if (response.status === 401 && !isLoginRequest && !options.skipAuthRedirect) {
    clearStoredSession();
    if (unauthorizedHandler) {
      unauthorizedHandler();
    } else if (typeof window !== "undefined") {
      window.location.assign("/login");
    }
  }

  throw new ApiError({
    status: response.status,
    code: payload.code || (response.status === 401 ? "UNAUTHORIZED" : "HTTP_ERROR"),
    message: payload.message || `Erreur HTTP ${response.status}`,
    traceId: payload.traceId || response.headers.get("X-Trace-Id") || traceId,
    retryAfter,
  });
}

export const api = {
  login(username: string, password: string, signal?: AbortSignal): Promise<LoginResponse> {
    return apiFetch<LoginResponse>("/api/auth/login", {
      method: "POST",
      body: { username, password },
      signal,
      skipAuthRedirect: true,
    });
  },

  me(signal?: AbortSignal): Promise<MeResponse> {
    return apiFetch<MeResponse>("/api/auth/me", { signal });
  },

  getGraph(signal?: AbortSignal): Promise<GraphResponse> {
    return apiFetch<GraphResponse>("/api/graph", { signal });
  },

  getNeighbors(sensorId: number, signal?: AbortSignal): Promise<Neighbor[]> {
    return apiFetch<Neighbor[]>(`/api/sensors/${sensorId}/neighbors`, { signal });
  },

  getObservationsSummary(signal?: AbortSignal): Promise<ObservationSummary> {
    return apiFetch<ObservationSummary>("/api/observations/summary", { signal });
  },

  getObservationsWindow(size: number, endIso: string, signal?: AbortSignal): Promise<ObservationWindow> {
    const params = new URLSearchParams({ size: String(size), end: endIso });
    return apiFetch<ObservationWindow>(`/api/observations/window?${params.toString()}`, { signal });
  },

  getSensorObservations(
    sensorId: number,
    fromIso: string,
    toIso: string,
    size = 500,
    signal?: AbortSignal
  ): Promise<PageResponse<ObservationItem>> {
    const params = new URLSearchParams({ from: fromIso, to: toIso, page: "0", size: String(size) });
    return apiFetch<PageResponse<ObservationItem>>(`/api/observations/${sensorId}?${params.toString()}`, {
      signal,
    });
  },

  createPrediction(
    sensorId: number,
    modelType: ModelType,
    referenceTime: string,
    signal?: AbortSignal
  ): Promise<PredictionResponse> {
    return apiFetch<PredictionResponse>("/api/predictions", {
      method: "POST",
      body: { sensorId, modelType, referenceTime },
      signal,
    });
  },

  getPrediction(id: number, signal?: AbortSignal): Promise<PredictionResponse> {
    return apiFetch<PredictionResponse>(`/api/predictions/${id}`, { signal });
  },

  getPredictionComparison(id: number, signal?: AbortSignal): Promise<ComparisonResponse> {
    return apiFetch<ComparisonResponse>(`/api/predictions/${id}/comparison`, { signal });
  },

  listPredictions(
    filters: {
      sensorId?: number;
      status?: PredictionStatus;
      modelType?: ModelType;
      page?: number;
      size?: number;
    },
    signal?: AbortSignal
  ): Promise<PageResponse<PredictionSummary>> {
    const params = new URLSearchParams();
    if (filters.sensorId !== undefined) params.set("sensorId", String(filters.sensorId));
    if (filters.status) params.set("status", filters.status);
    if (filters.modelType) params.set("modelType", filters.modelType);
    params.set("page", String(filters.page ?? 0));
    params.set("size", String(filters.size ?? 20));
    return apiFetch<PageResponse<PredictionSummary>>(`/api/predictions?${params.toString()}`, { signal });
  },

  listImports(page = 0, size = 20, signal?: AbortSignal): Promise<PageResponse<ImportJob>> {
    const params = new URLSearchParams({ page: String(page), size: String(size) });
    return apiFetch<PageResponse<ImportJob>>(`/api/data/imports?${params.toString()}`, { signal });
  },

  listImportRejections(
    jobId: number,
    page = 0,
    size = 50,
    signal?: AbortSignal
  ): Promise<PageResponse<ImportRejection>> {
    const params = new URLSearchParams({ page: String(page), size: String(size) });
    return apiFetch<PageResponse<ImportRejection>>(`/api/data/imports/${jobId}/rejections?${params.toString()}`, {
      signal,
    });
  },
};
