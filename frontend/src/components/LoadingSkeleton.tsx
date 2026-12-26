"use client";

export function LoadingSkeleton({
  heightClass = "h-48",
  label = "Chargement en cours...",
}: {
  heightClass?: string;
  label?: string;
}) {
  return (
    <div
      role="status"
      aria-label={label}
      className={`w-full animate-pulse rounded-xl border border-slate-200 bg-slate-100 p-4 ${heightClass}`}
    >
      <span className="sr-only">{label}</span>
    </div>
  );
}
