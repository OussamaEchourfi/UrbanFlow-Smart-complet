import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import LoginPage from "@/app/login/page";
import { AuthProvider } from "@/lib/auth";
import { ApiError } from "@/lib/errors";
import { api } from "@/lib/api";

const replaceMock = vi.fn();

vi.mock("next/navigation", () => ({
  useRouter: () => ({ replace: replaceMock, push: vi.fn() }),
  usePathname: () => "/login",
}));

describe("LoginPage", () => {
  beforeEach(() => {
    window.sessionStorage.clear();
    replaceMock.mockReset();
    vi.restoreAllMocks();
  });

  it("displays 401 error message and disables submit button while pending", async () => {
    let rejectLogin!: (err: unknown) => void;
    const pendingPromise = new Promise<never>((_, reject) => {
      rejectLogin = reject;
    });
    vi.spyOn(api, "login").mockReturnValue(pendingPromise);

    render(
      <AuthProvider>
        <LoginPage />
      </AuthProvider>
    );

    fireEvent.change(screen.getByLabelText("Identifiant"), { target: { value: "analyste" } });
    fireEvent.change(screen.getByLabelText("Mot de passe"), { target: { value: "mauvais" } });

    const submitBtn = screen.getByRole("button", { name: "Se connecter" });
    expect(submitBtn).toBeEnabled();

    fireEvent.click(submitBtn);
    await waitFor(() => {
      expect(submitBtn).toBeDisabled();
    });

    rejectLogin(
      new ApiError({
        status: 401,
        code: "INVALID_CREDENTIALS",
        message: "Identifiants invalides",
        traceId: "tr-login-401",
      })
    );

    expect(await screen.findByText("Identifiant ou mot de passe incorrect.")).toBeInTheDocument();
    expect(screen.getByText("Réf. : tr-login-401")).toBeInTheDocument();
    expect(submitBtn).toBeEnabled();
  });
});
