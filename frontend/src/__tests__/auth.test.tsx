import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import { AuthProvider, decodeJwtPayload, isTokenExpired, RequireRole } from "@/lib/auth";
import { SESSION_ROLE_KEY, SESSION_TOKEN_KEY, SESSION_USER_KEY } from "@/lib/api";

const replaceMock = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: replaceMock, push: vi.fn() }),
  usePathname: () => "/admin",
}));

function makeFakeJwt(payload: Record<string, unknown>): string {
  const header = btoa(JSON.stringify({ alg: "HS256", typ: "JWT" }));
  const body = btoa(JSON.stringify(payload));
  return `${header}.${body}.sig`;
}

describe("auth context and RequireRole", () => {
  beforeEach(() => {
    window.sessionStorage.clear();
    replaceMock.mockReset();
  });

  it("decodes JWT claims and detects expiration", () => {
    const futureExp = Math.floor(Date.now() / 1000) + 3600;
    const token = makeFakeJwt({ sub: "analyste", role: "ANALYSTE", exp: futureExp });
    const claims = decodeJwtPayload(token);

    expect(claims?.sub).toBe("analyste");
    expect(claims?.role).toBe("ANALYSTE");
    expect(claims?.exp).toBe(futureExp);
    expect(isTokenExpired(futureExp)).toBe(false);
    expect(isTokenExpired(Math.floor(Date.now() / 1000) - 10)).toBe(true);
  });

  it("logs out automatically when stored token is expired", async () => {
    const expired = Math.floor(Date.now() / 1000) - 60;
    window.sessionStorage.setItem(
      SESSION_TOKEN_KEY,
      makeFakeJwt({ sub: "analyste", role: "ANALYSTE", exp: expired })
    );
    window.sessionStorage.setItem(SESSION_USER_KEY, "analyste");
    window.sessionStorage.setItem(SESSION_ROLE_KEY, "ANALYSTE");

    render(
      <AuthProvider>
        <RequireRole roles={["ANALYSTE", "ADMIN"]}>
          <div>Contenu protégé</div>
        </RequireRole>
      </AuthProvider>
    );

    await waitFor(() => {
      expect(replaceMock).toHaveBeenCalledWith("/login");
    });
    expect(window.sessionStorage.getItem(SESSION_TOKEN_KEY)).toBeNull();
  });

  it("renders Accès refusé (403) when ANALYSTE accesses ADMIN-only page", async () => {
    const futureExp = Math.floor(Date.now() / 1000) + 3600;
    window.sessionStorage.setItem(
      SESSION_TOKEN_KEY,
      makeFakeJwt({ sub: "analyste", role: "ANALYSTE", exp: futureExp })
    );
    window.sessionStorage.setItem(SESSION_USER_KEY, "analyste");
    window.sessionStorage.setItem(SESSION_ROLE_KEY, "ANALYSTE");

    render(
      <AuthProvider>
        <RequireRole roles={["ADMIN"]}>
          <div>Zone Admin</div>
        </RequireRole>
      </AuthProvider>
    );

    expect(await screen.findByText("Accès refusé (403)")).toBeInTheDocument();
    expect(screen.queryByText("Zone Admin")).not.toBeInTheDocument();
  });
});
