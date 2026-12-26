"use client";

import { ApiError, formatErrorWithTrace } from "@/lib/errors";

interface ErrorBannerProps {
  error: unknown;
  onDismiss?: () => void;
  className?: string;
}

export function ErrorBanner({ error, onDismiss, className = "" }: ErrorBannerProps) {
  if (!error) {
    return null;
  }

  let title = "Une erreur inattendue est survenue.";
  let traceRef: string | null = null;

  if (error instanceof ApiError) {
    const formatted = formatErrorWithTrace(error.code, error.traceId, error.retryAfter);
    title = formatted.title;
    traceRef = formatted.traceRef;
  } else if (error instanceof Error) {
    title = error.message;
  } else if (typeof error === "string") {
    title = error;
  }

  return (
    <div
      role="alert"
      className={`flex items-start justify-between gap-3 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-900 ${className}`}
    >
      <div>
        <p className="font-medium">{title}</p>
        {traceRef && <p className="mt-1 text-xs text-red-700">{traceRef}</p>}
      </div>
      {onDismiss && (
        <button
          type="button"
          onClick={onDismiss}
          aria-label="Fermer le message d'erreur"
          className="rounded px-2 py-0.5 text-xs font-medium text-red-700 hover:bg-red-100 focus:outline-none focus:ring-2 focus:ring-red-500"
        >
          Fermer
        </button>
      )}
    </div>
  );
}
