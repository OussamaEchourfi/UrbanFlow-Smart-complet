"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useAuth } from "@/lib/auth";

export function Navbar() {
  const pathname = usePathname();
  const { user, logout } = useAuth();

  if (!user) {
    return null;
  }

  const navLinks = [
    { href: "/", label: "Tableau de bord", show: true },
    { href: "/traffic", label: "Trafic & Itinéraire", show: true },
    { href: "/predictions", label: "Historique", show: true },
    { href: "/admin", label: "Administration", show: user.role === "ADMIN" },
  ].filter((item) => item.show);

  return (
    <header className="border-b border-slate-200 bg-white shadow-sm">
      <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-4 px-4 py-3 sm:px-6">
        <div className="flex items-center gap-6">
          <Link
            href="/"
            className="flex items-center gap-2 text-lg font-bold tracking-tight text-slate-900 focus:outline-none focus:ring-2 focus:ring-blue-600 rounded"
          >
            <span className="inline-block h-3 w-3 rounded-full bg-blue-600" aria-hidden="true" />
            <span>UrbanFlow Smart</span>
          </Link>

          <nav aria-label="Navigation principale" className="flex items-center gap-1">
            {navLinks.map((link) => {
              const active = pathname === link.href;
              return (
                <Link
                  key={link.href}
                  href={link.href}
                  className={`rounded-lg px-3 py-1.5 text-sm font-medium transition-colors focus:outline-none focus:ring-2 focus:ring-blue-600 ${
                    active
                      ? "bg-blue-50 text-blue-700"
                      : "text-slate-600 hover:bg-slate-100 hover:text-slate-900"
                  }`}
                >
                  {link.label}
                </Link>
              );
            })}
          </nav>
        </div>

        <div className="flex items-center gap-3">
          <div className="flex items-center gap-2 rounded-lg bg-slate-100 px-3 py-1 text-xs text-slate-700">
            <span className="font-semibold text-slate-900">{user.username}</span>
            <span className="rounded bg-blue-100 px-1.5 py-0.5 font-semibold text-blue-800">
              {user.role}
            </span>
          </div>
          <button
            type="button"
            onClick={logout}
            aria-label="Déconnexion"
            className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50 focus:outline-none focus:ring-2 focus:ring-blue-600"
          >
            Déconnexion
          </button>
        </div>
      </div>
    </header>
  );
}
