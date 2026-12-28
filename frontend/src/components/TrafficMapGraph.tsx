"use client";

import { useMemo, useState } from "react";
import { speedToColor } from "@/lib/colors";
import type { Edge, Sensor } from "@/lib/types";
import {
  computeDeterministicLayout,
  deduplicateUndirectedEdges,
  GRAPH_HEIGHT,
  GRAPH_WIDTH,
} from "./NetworkGraph";

interface TrafficMapGraphProps {
  sensors: Sensor[];
  edges: Edge[];
  speedsBySensor: Map<number, number>;
  pathSensorIds: number[];
  startSensorId: number;
  endSensorId: number;
  onSelectSensor?: (sensorId: number) => void;
}

export function TrafficMapGraph({
  sensors,
  edges,
  speedsBySensor,
  pathSensorIds,
  startSensorId,
  endSensorId,
  onSelectSensor,
}: TrafficMapGraphProps) {
  const [hoveredId, setHoveredId] = useState<number | null>(null);

  const layout = useMemo(() => computeDeterministicLayout(sensors, edges), [sensors, edges]);
  const undirectedEdges = useMemo(() => deduplicateUndirectedEdges(edges), [edges]);

  const pathSensorSet = useMemo(() => new Set(pathSensorIds), [pathSensorIds]);
  const pathEdgeKeys = useMemo(() => {
    const keys = new Set<string>();
    for (let i = 0; i < pathSensorIds.length - 1; i += 1) {
      const a = Math.min(pathSensorIds[i], pathSensorIds[i + 1]);
      const b = Math.max(pathSensorIds[i], pathSensorIds[i + 1]);
      keys.add(`${a}-${b}`);
    }
    return keys;
  }, [pathSensorIds]);

  const hoveredSensor = useMemo(
    () => sensors.find((s) => s.id === hoveredId) ?? null,
    [sensors, hoveredId]
  );

  function edgeAverageSpeed(a: number, b: number): number | null {
    const sa = speedsBySensor.get(a);
    const sb = speedsBySensor.get(b);
    if (sa !== undefined && sb !== undefined) {
      return (sa + sb) / 2;
    }
    return sa ?? sb ?? null;
  }

  return (
    <div className="relative overflow-hidden rounded-2xl border border-slate-200 bg-slate-50">
      <svg
        viewBox={`0 0 ${GRAPH_WIDTH} ${GRAPH_HEIGHT}`}
        className="h-[460px] w-full select-none"
        role="img"
        aria-label="Carte du trafic sur le graphe des 50 capteurs PeMSD7"
      >
        <defs>
          <pattern id="traffic-grid" width="32" height="32" patternUnits="userSpaceOnUse">
            <path d="M 32 0 L 0 0 0 32" fill="none" stroke="#e2e8f0" strokeWidth="0.7" />
          </pattern>
        </defs>
        <rect width={GRAPH_WIDTH} height={GRAPH_HEIGHT} fill="url(#traffic-grid)" />

        {/* Arêtes de fond colorées par vitesse moyenne */}
        <g>
          {undirectedEdges.map((edge) => {
            if (pathEdgeKeys.has(edge.key)) {
              return null;
            }
            const posA = layout.get(edge.a);
            const posB = layout.get(edge.b);
            if (!posA || !posB) {
              return null;
            }
            const avg = edgeAverageSpeed(edge.a, edge.b);
            return (
              <line
                key={edge.key}
                x1={posA.x}
                y1={posA.y}
                x2={posB.x}
                y2={posB.y}
                stroke={avg !== null ? speedToColor(avg) : "#cbd5e1"}
                strokeWidth={2}
                strokeOpacity={0.55}
                strokeLinecap="round"
              />
            );
          })}
        </g>

        {/* Itinéraire sélectionné (halo + tronçons colorés par trafic) */}
        <g>
          {undirectedEdges.map((edge) => {
            if (!pathEdgeKeys.has(edge.key)) {
              return null;
            }
            const posA = layout.get(edge.a);
            const posB = layout.get(edge.b);
            if (!posA || !posB) {
              return null;
            }
            const avg = edgeAverageSpeed(edge.a, edge.b);
            return (
              <g key={`route-${edge.key}`}>
                <line
                  x1={posA.x}
                  y1={posA.y}
                  x2={posB.x}
                  y2={posB.y}
                  stroke="#0f172a"
                  strokeWidth={8}
                  strokeOpacity={0.22}
                  strokeLinecap="round"
                />
                <line
                  x1={posA.x}
                  y1={posA.y}
                  x2={posB.x}
                  y2={posB.y}
                  stroke={avg !== null ? speedToColor(avg) : "#2563eb"}
                  strokeWidth={5}
                  strokeLinecap="round"
                />
              </g>
            );
          })}
        </g>

        {/* Nœuds capteurs */}
        <g>
          {sensors.map((sensor) => {
            const pos = layout.get(sensor.id);
            if (!pos) {
              return null;
            }
            const speed = speedsBySensor.get(sensor.id);
            const isStart = sensor.id === startSensorId;
            const isEnd = sensor.id === endSensorId;
            const onPath = pathSensorSet.has(sensor.id);
            const isHovered = sensor.id === hoveredId;

            const radius = isStart || isEnd ? 10 : onPath ? 7.5 : isHovered ? 8.5 : 5.8;
            const fill = speedToColor(speed);
            const stroke = isStart
              ? "#047857"
              : isEnd
              ? "#1d4ed8"
              : onPath
              ? "#0f172a"
              : "#ffffff";

            return (
              <g
                key={sensor.id}
                transform={`translate(${pos.x}, ${pos.y})`}
                className="cursor-pointer"
                onClick={() => onSelectSensor?.(sensor.id)}
                onMouseEnter={() => setHoveredId(sensor.id)}
                onMouseLeave={() => setHoveredId(null)}
              >
                {(isStart || isEnd) && (
                  <circle
                    r={radius + 4}
                    fill="none"
                    stroke={isStart ? "#10b981" : "#3b82f6"}
                    strokeWidth={2}
                    strokeOpacity={0.6}
                  />
                )}
                <circle
                  r={radius}
                  fill={fill}
                  stroke={stroke}
                  strokeWidth={isStart || isEnd || onPath ? 2.4 : 1.3}
                />
                {(isStart || isEnd) && (
                  <text
                    y={-15}
                    textAnchor="middle"
                    className="fill-slate-900 text-[10px] font-bold"
                  >
                    {isStart ? `Départ #${sensor.id}` : `Arrivée #${sensor.id}`}
                  </text>
                )}
              </g>
            );
          })}
        </g>
      </svg>

      {/* Info-bulle au survol */}
      {hoveredSensor && (
        <div className="pointer-events-none absolute right-3 top-3 rounded-lg border border-slate-200 bg-white/95 px-3 py-2 text-xs shadow-md">
          <div className="font-semibold text-slate-900">
            Capteur #{hoveredSensor.id} (ext. {hoveredSensor.externalId})
          </div>
          <div className="text-slate-600">
            Vitesse :{" "}
            <span className="font-semibold text-slate-900">
              {speedsBySensor.has(hoveredSensor.id)
                ? `${speedsBySensor.get(hoveredSensor.id)!.toFixed(1)} (unité jeu de données)`
                : "indisponible"}
            </span>
          </div>
        </div>
      )}
    </div>
  );
}
