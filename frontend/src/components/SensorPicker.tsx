"use client";

import type { Sensor } from "@/lib/types";

interface SensorPickerProps {
  sensors: Sensor[];
  selectedSensorId: number | null;
  onChange: (sensorId: number) => void;
  disabled?: boolean;
}

export function SensorPicker({
  sensors,
  selectedSensorId,
  onChange,
  disabled = false,
}: SensorPickerProps) {
  return (
    <div>
      <label htmlFor="sensor-picker" className="block text-xs font-semibold uppercase tracking-wide text-slate-600">
        Capteur sélectionné
      </label>
      <select
        id="sensor-picker"
        aria-label="Sélectionner un capteur"
        disabled={disabled || sensors.length === 0}
        value={selectedSensorId ?? ""}
        onChange={(e) => {
          const id = Number.parseInt(e.target.value, 10);
          if (!Number.isNaN(id)) {
            onChange(id);
          }
        }}
        className="mt-1.5 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 shadow-sm focus:border-blue-600 focus:outline-none focus:ring-2 focus:ring-blue-600 disabled:bg-slate-100"
      >
        {sensors.map((sensor) => (
          <option key={sensor.id} value={sensor.id}>
            Capteur #{sensor.id} — PeMSD7 {sensor.externalId}
            {sensor.id === 43 ? " (isolé)" : ""}
          </option>
        ))}
      </select>
    </div>
  );
}
