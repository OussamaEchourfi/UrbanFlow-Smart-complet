"use client";

import { SPEED_LEGEND_STOPS } from "@/lib/colors";

export function SpeedLegend() {
  return (
    <div className="mt-3 flex flex-wrap items-center justify-between gap-2 rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 text-xs text-slate-700">
      <span className="font-medium">Vitesse (unité du jeu de données) :</span>
      <div className="flex items-center gap-2">
        <div
          className="h-3 w-36 rounded-full border border-slate-300"
          style={{
            background: "linear-gradient(90deg, #dc2626 0%, #eab308 50%, #16a34a 100%)",
          }}
          aria-hidden="true"
        />
        <div className="flex items-center gap-2 text-[11px] text-slate-600">
          {SPEED_LEGEND_STOPS.map((stop) => (
            <span key={stop.label} className="inline-flex items-center gap-1">
              <span
                className="inline-block h-2 w-2 rounded-full"
                style={{ backgroundColor: stop.color }}
                aria-hidden="true"
              />
              {stop.label}
            </span>
          ))}
        </div>
      </div>
    </div>
  );
}
