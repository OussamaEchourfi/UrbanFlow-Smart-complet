"use client";

import {
  CartesianGrid,
  Legend,
  Line,
  LineChart,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { computePersistencePredictions } from "@/lib/metrics";
import { formatUtcDateTime, formatUtcShort } from "@/lib/time";
import type { ComparisonPoint, ObservationItem, PredictionResponse } from "@/lib/types";

interface ForecastChartProps {
  referenceTime: string;
  historyObservations: ObservationItem[];
  futureObservedPoints: ComparisonPoint[];
  gcnLstmPrediction: PredictionResponse | null;
  lstmPrediction: PredictionResponse | null;
}

interface ChartPoint {
  timestamp: string;
  label: string;
  observed?: number;
  gcnLstm?: number;
  lstm?: number;
  persistence?: number;
}

export function ForecastChart({
  referenceTime,
  historyObservations,
  futureObservedPoints,
  gcnLstmPrediction,
  lstmPrediction,
}: ForecastChartProps) {
  const map = new Map<string, ChartPoint>();

  const ensurePoint = (ts: string): ChartPoint => {
    const existing = map.get(ts);
    if (existing) {
      return existing;
    }
    const created: ChartPoint = {
      timestamp: ts,
      label: formatUtcShort(ts),
    };
    map.set(ts, created);
    return created;
  };

  for (const obs of historyObservations) {
    const pt = ensurePoint(obs.timestamp);
    pt.observed = Number(obs.speed.toFixed(3));
  }

  for (const fpt of futureObservedPoints) {
    const pt = ensurePoint(fpt.targetTime);
    pt.observed = Number(fpt.observed.toFixed(3));
  }

  const refObs = historyObservations.find((o) => o.timestamp === referenceTime);
  const refSpeed = refObs?.speed;

  if (refSpeed !== undefined) {
    const refPoint = ensurePoint(referenceTime);
    refPoint.persistence = Number(refSpeed.toFixed(3));
    if (gcnLstmPrediction) {
      refPoint.gcnLstm = Number(refSpeed.toFixed(3));
    }
    if (lstmPrediction) {
      refPoint.lstm = Number(refSpeed.toFixed(3));
    }

    const targets =
      gcnLstmPrediction?.values.map((v) => v.targetTime) ??
      lstmPrediction?.values.map((v) => v.targetTime) ??
      futureObservedPoints.map((p) => p.targetTime);

    const persValues = computePersistencePredictions(refSpeed, targets.length);
    targets.forEach((ts, idx) => {
      const pt = ensurePoint(ts);
      pt.persistence = Number(persValues[idx].toFixed(3));
    });
  }

  if (gcnLstmPrediction) {
    for (const val of gcnLstmPrediction.values) {
      const pt = ensurePoint(val.targetTime);
      pt.gcnLstm = Number(val.speed.toFixed(3));
    }
  }

  if (lstmPrediction) {
    for (const val of lstmPrediction.values) {
      const pt = ensurePoint(val.targetTime);
      pt.lstm = Number(val.speed.toFixed(3));
    }
  }

  const data = Array.from(map.values()).sort(
    (a, b) => Date.parse(a.timestamp) - Date.parse(b.timestamp)
  );

  const refLabel = formatUtcShort(referenceTime);

  return (
    <div className="h-80 w-full">
      <ResponsiveContainer width="100%" height="100%">
        <LineChart data={data} margin={{ top: 12, right: 18, left: 6, bottom: 12 }}>
          <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
          <XAxis
            dataKey="label"
            tick={{ fontSize: 11, fill: "#475569" }}
            label={{ value: "Heure (UTC)", position: "insideBottom", offset: -6, fontSize: 11, fill: "#475569" }}
          />
          <YAxis
            tick={{ fontSize: 11, fill: "#475569" }}
            domain={["auto", "auto"]}
            label={{
              value: "vitesse (unité du jeu de données)",
              angle: -90,
              position: "insideLeft",
              style: { textAnchor: "middle", fontSize: 11, fill: "#475569" },
            }}
          />
          <Tooltip
            labelFormatter={(_, payload) => {
              const first = payload?.[0]?.payload as ChartPoint | undefined;
              return first ? formatUtcDateTime(first.timestamp) : "";
            }}
          />
          <Legend verticalAlign="top" height={32} wrapperStyle={{ fontSize: "12px" }} />
          <ReferenceLine
            x={refLabel}
            stroke="#0f172a"
            strokeDasharray="4 4"
            label={{ value: "Réf.", position: "top", fontSize: 11, fill: "#0f172a" }}
          />
          <Line
            type="monotone"
            dataKey="observed"
            name="Observé"
            stroke="#0f172a"
            strokeWidth={2.2}
            dot={{ r: 3 }}
            connectNulls={false}
          />
          {gcnLstmPrediction && (
            <Line
              type="monotone"
              dataKey="gcnLstm"
              name="GCN-LSTM"
              stroke="#1d4ed8"
              strokeWidth={2.4}
              dot={{ r: 4 }}
            />
          )}
          {lstmPrediction && (
            <Line
              type="monotone"
              dataKey="lstm"
              name="LSTM"
              stroke="#0d9488"
              strokeWidth={2.4}
              dot={{ r: 4 }}
            />
          )}
          <Line
            type="monotone"
            dataKey="persistence"
            name="Référence : persistance"
            stroke="#64748b"
            strokeWidth={1.8}
            strokeDasharray="5 5"
            dot={{ r: 2.5 }}
          />
        </LineChart>
      </ResponsiveContainer>
    </div>
  );
}
