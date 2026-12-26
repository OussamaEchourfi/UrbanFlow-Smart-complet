"use client";

import React, { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";
import { useRouter } from "next/navigation";
import {
  clearStoredSession,
  SESSION_ROLE_KEY,
  SESSION_TOKEN_KEY,
  SESSION_USER_KEY,
  setUnauthorizedHandler,
} from "./api";
import type { Role } from "./types";

export interface DecodedJwtClaims {
  sub?: string;
  role?: Role;
  exp?: number;
}

export interface AuthUser {
  username: string;
  role: Role;
  exp: number;
}

interface AuthContextValue {
  user: AuthUser | null;
  ready: boolean;
  loginWithToken: (token: string, fallbackUsername: string, fallbackRole: Role) => void;
  logout: () => void;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

/**
 * Décode la charge utile JWT côté client uniquement pour lire sub/role/exp
 * (la vérification cryptographique est effectuée par l'API Gateway).
 */
export function decodeJwtPayload(token: string): DecodedJwtClaims | null {
  try {
    const parts = token.split(".");
    if (parts.length < 2) {
      return null;
    }
    const base64 = parts[1].replace(/-/g, "+").replace(/_/g, "/");
    const padded = base64.padEnd(base64.length + ((4 - (base64.length % 4)) % 4), "=");
    const json = atob(padded);
    return JSON.parse(json) as DecodedJwtClaims;
  } catch {
    return null;
  }
}

export function isTokenExpired(expSeconds: number | undefined, nowMs = Date.now()): boolean {
  if (typeof expSeconds !== "number" || Number.isNaN(expSeconds)) {
    return true;
  }
  return expSeconds * 1000 <= nowMs;
}

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const [user, setUser] = useState<AuthUser | null>(null);
  const [ready, setReady] = useState(false);

  const logout = useCallback(() => {
    clearStoredSession();
    setUser(null);
    router.replace("/login");
  }, [router]);

  useEffect(() => {
    setUnauthorizedHandler(() => {
      setUser(null);
      router.replace("/login");
    });
    return () => setUnauthorizedHandler(null);
  }, [router]);

  useEffect(() => {
    if (typeof window === "undefined") {
      return;
    }
    const token = window.sessionStorage.getItem(SESSION_TOKEN_KEY);
    if (!token) {
      setReady(true);
      return;
    }
    const claims = decodeJwtPayload(token);
    if (!claims || isTokenExpired(claims.exp)) {
      clearStoredSession();
      setUser(null);
      setReady(true);
      return;
    }
    const storedUser = window.sessionStorage.getItem(SESSION_USER_KEY);
    const storedRole = window.sessionStorage.getItem(SESSION_ROLE_KEY) as Role | null;
    const username = claims.sub || storedUser || "utilisateur";
    const role = claims.role || storedRole;
    if (!role || (role !== "ADMIN" && role !== "ANALYSTE")) {
      clearStoredSession();
      setUser(null);
      setReady(true);
      return;
    }
    setUser({ username, role, exp: claims.exp! });
    setReady(true);
  }, []);

  useEffect(() => {
    if (!user) {
      return;
    }
    const remainingMs = user.exp * 1000 - Date.now();
    if (remainingMs <= 0) {
      logout();
      return;
    }
    const timer = window.setTimeout(() => {
      logout();
    }, remainingMs);
    return () => window.clearTimeout(timer);
  }, [user, logout]);

  const loginWithToken = useCallback((token: string, fallbackUsername: string, fallbackRole: Role) => {
    const claims = decodeJwtPayload(token);
    const username = claims?.sub || fallbackUsername;
    const role = claims?.role || fallbackRole;
    const exp = claims?.exp ?? Math.floor(Date.now() / 1000) + 3600;

    if (typeof window !== "undefined") {
      window.sessionStorage.setItem(SESSION_TOKEN_KEY, token);
      window.sessionStorage.setItem(SESSION_USER_KEY, username);
      window.sessionStorage.setItem(SESSION_ROLE_KEY, role);
    }
    setUser({ username, role, exp });
    setReady(true);
  }, []);

  const value = useMemo(
    () => ({ user, ready, loginWithToken, logout }),
    [user, ready, loginWithToken, logout]
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error("useAuth doit être utilisé à l'intérieur d'un AuthProvider.");
  }
  return ctx;
}

export function RequireRole({
  roles,
  children,
}: {
  roles: Role[];
  children: React.ReactNode;
}) {
  const { user, ready } = useAuth();
  const router = useRouter();

  useEffect(() => {
    if (ready && !user) {
      router.replace("/login");
    }
  }, [ready, user, router]);

  if (!ready || !user) {
    return (
      <div className="flex min-h-[40vh] items-center justify-center text-sm text-slate-600">
        Vérification de la session en cours...
      </div>
    );
  }

  if (!roles.includes(user.role)) {
    return (
      <div
        role="alert"
        className="mx-auto mt-10 max-w-lg rounded-xl border border-red-200 bg-red-50 p-6 text-center shadow-sm"
      >
        <h1 className="text-lg font-semibold text-red-900">Accès refusé (403)</h1>
        <p className="mt-2 text-sm text-red-800">
          Votre rôle actuel ({user.role}) ne permet pas d&apos;accéder à cette page.
        </p>
      </div>
    );
  }

  return <>{children}</>;
}
