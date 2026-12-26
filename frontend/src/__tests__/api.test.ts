import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  apiFetch,
  SESSION_ROLE_KEY,
  SESSION_TOKEN_KEY,
  SESSION_USER_KEY,
  setUnauthorizedHandler,
} from "@/lib/api";
import { ApiError } from "@/lib/errors";

describe("api client", () => {
  beforeEach(() => {
    window.sessionStorage.clear();
  });

  afterEach(() => {
    vi.restoreAllMocks();
    setUnauthorizedHandler(null);
  });

  it("attaches Authorization and X-Trace-Id headers", async () => {
    window.sessionStorage.setItem(SESSION_TOKEN_KEY, "jwt-token-test");
    const fetchSpy = vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(JSON.stringify({ ok: true }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      })
    );

    const data = await apiFetch<{ ok: boolean }>("/api/sensors");
    expect(data.ok).toBe(true);
    expect(fetchSpy).toHaveBeenCalledTimes(1);

    const [, init] = fetchSpy.mock.calls[0];
    const headers = init?.headers as Headers;
    expect(headers.get("Authorization")).toBe("Bearer jwt-token-test");
    expect(headers.get("X-Trace-Id")).toBeTruthy();
  });

  it("clears session and invokes unauthorized handler on 401", async () => {
    window.sessionStorage.setItem(SESSION_TOKEN_KEY, "expired-token");
    window.sessionStorage.setItem(SESSION_USER_KEY, "analyste");
    window.sessionStorage.setItem(SESSION_ROLE_KEY, "ANALYSTE");

    const onUnauthorized = vi.fn();
    setUnauthorizedHandler(onUnauthorized);

    vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(
        JSON.stringify({
          status: 401,
          code: "UNAUTHORIZED",
          message: "Jeton expiré",
          traceId: "tr-401",
        }),
        { status: 401, headers: { "Content-Type": "application/json" } }
      )
    );

    await expect(apiFetch("/api/sensors")).rejects.toMatchObject({
      status: 401,
      code: "UNAUTHORIZED",
      traceId: "tr-401",
    });

    expect(window.sessionStorage.getItem(SESSION_TOKEN_KEY)).toBeNull();
    expect(onUnauthorized).toHaveBeenCalledTimes(1);
  });

  it("parses 429 RATE_LIMITED with Retry-After header", async () => {
    vi.spyOn(globalThis, "fetch").mockResolvedValue(
      new Response(
        JSON.stringify({
          status: 429,
          code: "RATE_LIMITED",
          message: "Trop de requêtes",
          traceId: "tr-429",
        }),
        {
          status: 429,
          headers: { "Content-Type": "application/json", "Retry-After": "42" },
        }
      )
    );

    try {
      await apiFetch("/api/auth/login", { method: "POST", body: {}, skipAuthRedirect: true });
      throw new Error("Expected ApiError");
    } catch (err) {
      expect(err).toBeInstanceOf(ApiError);
      const apiErr = err as ApiError;
      expect(apiErr.status).toBe(429);
      expect(apiErr.code).toBe("RATE_LIMITED");
      expect(apiErr.retryAfter).toBe(42);
      expect(apiErr.traceId).toBe("tr-429");
    }
  });
});
