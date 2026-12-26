export const SPEED_MIN = 0;
export const SPEED_MAX = 80;

export const SPEED_LEGEND_STOPS = [
  { label: "0", color: "#dc2626" },
  { label: "20", color: "#ea580c" },
  { label: "40", color: "#eab308" },
  { label: "60", color: "#84cc16" },
  { label: "80+", color: "#16a34a" },
];

export function speedToColor(speed: number | null | undefined): string {
  if (speed === null || speed === undefined || Number.isNaN(speed)) {
    return "#94a3b8"; // slate-400 pour absence de donnée
  }
  const clamped = Math.max(SPEED_MIN, Math.min(SPEED_MAX, speed));
  const ratio = (clamped - SPEED_MIN) / (SPEED_MAX - SPEED_MIN);

  // Interpolation linéaire rouge (#dc2626) -> jaune (#eab308) -> vert (#16a34a)
  let r: number;
  let g: number;
  let b: number;
  if (ratio < 0.5) {
    const t = ratio * 2;
    r = Math.round(220 + (234 - 220) * t);
    g = Math.round(38 + (179 - 38) * t);
    b = Math.round(38 + (8 - 38) * t);
  } else {
    const t = (ratio - 0.5) * 2;
    r = Math.round(234 + (22 - 234) * t);
    g = Math.round(179 + (163 - 179) * t);
    b = Math.round(8 + (74 - 8) * t);
  }
  return `rgb(${r}, ${g}, ${b})`;
}
