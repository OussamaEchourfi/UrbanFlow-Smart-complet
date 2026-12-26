"use client";

import { useMemo, useState } from "react";
import { forceCenter, forceLink, forceManyBody, forceSimulation, type SimulationLinkDatum, type SimulationNodeDatum } from "d3-force";
import { speedToColor } from "@/lib/colors";
import type { Edge, Sensor } from "@/lib/types";
import { SpeedLegend } from "./SpeedLegend";

export const GRAPH_WIDTH = 620;
export const GRAPH_HEIGHT = 480;
const SIMULATION_TICKS = 300;

interface SimNode extends SimulationNodeDatum {
  id: number;
  x: number;
  y: number;
}

interface SimLink extends SimulationLinkDatum<SimNode> {
  source: number | SimNode;
  target: number | SimNode;
}

export interface NodePosition {
  x: number;
  y: number;
}

export interface UndirectedEdge {
  key: string;
  a: number;
  b: number;
}

export function deduplicateUndirectedEdges(edges: Edge[]): UndirectedEdge[] {
  const seen = new Set<string>();
  const result: UndirectedEdge[] = [];
  const sorted = [...edges].sort((e1, e2) => {
    const a1 = Math.min(e1.sourceId, e1.targetId);
    const b1 = Math.max(e1.sourceId, e1.targetId);
    const a2 = Math.min(e2.sourceId, e2.targetId);
    const b2 = Math.max(e2.sourceId, e2.targetId);
    return a1 !== a2 ? a1 - a2 : b1 - b2;
  });

  for (const edge of sorted) {
    if (edge.sourceId === edge.targetId) {
      continue;
    }
    const a = Math.min(edge.sourceId, edge.targetId);
    const b = Math.max(edge.sourceId, edge.targetId);
    const key = `${a}-${b}`;
    if (!seen.has(key)) {
      seen.add(key);
      result.push({ key, a, b });
    }
  }
  return result;
}

/**
 * Calcule une disposition d3-force 100 % déterministe :
 * positions initiales sur un cercle selon l'indice trié, puis 300 itérations synchrones.
 */
export function computeDeterministicLayout(
  sensors: Sensor[],
  edges: Edge[]
): Map<number, NodePosition> {
  const sortedSensors = [...sensors].sort((a, b) => a.id - b.id);
  const count = sortedSensors.length;
  const cx = GRAPH_WIDTH / 2;
  const cy = GRAPH_HEIGHT / 2;
  const radius = Math.min(GRAPH_WIDTH, GRAPH_HEIGHT) * 0.36;

  const nodes: SimNode[] = sortedSensors.map((sensor, index) => {
    const angle = count > 0 ? (2 * Math.PI * index) / count : 0;
    return {
      id: sensor.id,
      x: cx + radius * Math.cos(angle),
      y: cy + radius * Math.sin(angle),
    };
  });

  const undirected = deduplicateUndirectedEdges(edges);
  const links: SimLink[] = undirected.map((e) => ({
    source: e.a,
    target: e.b,
  }));

  const sim = forceSimulation<SimNode>(nodes)
    .force(
      "link",
      forceLink<SimNode, SimLink>(links)
        .id((d) => d.id)
        .distance(55)
        .strength(0.75)
    )
    .force("charge", forceManyBody<SimNode>().strength(-145))
    .force("center", forceCenter(cx, cy))
    .stop();

  for (let i = 0; i < SIMULATION_TICKS; i += 1) {
    sim.tick();
  }

  // Normalisation douce dans le viewBox avec marge de sécurité
  const padding = 34;
  let minX = Infinity;
  let maxX = -Infinity;
  let minY = Infinity;
  let maxY = -Infinity;
  for (const n of nodes) {
    if (n.x < minX) minX = n.x;
    if (n.x > maxX) maxX = n.x;
    if (n.y < minY) minY = n.y;
    if (n.y > maxY) maxY = n.y;
  }

  const spanX = Math.max(1, maxX - minX);
  const spanY = Math.max(1, maxY - minY);
  const usableW = GRAPH_WIDTH - 2 * padding;
  const usableH = GRAPH_HEIGHT - 2 * padding;

  const positions = new Map<number, NodePosition>();
  for (const n of nodes) {
    const nx = padding + ((n.x - minX) / spanX) * usableW;
    const ny = padding + ((n.y - minY) / spanY) * usableH;
    positions.set(n.id, {
      x: Math.round(nx * 100) / 100,
      y: Math.round(ny * 100) / 100,
    });
  }
  return positions;
}

interface NetworkGraphProps {
  sensors: Sensor[];
  edges: Edge[];
  selectedSensorId: number | null;
  speedBySensorId: Map<number, number>;
  onSelectSensor: (sensorId: number) => void;
}

export function NetworkGraph({
  sensors,
  edges,
  selectedSensorId,
  speedBySensorId,
  onSelectSensor,
}: NetworkGraphProps) {
  const [hoveredId, setHoveredId] = useState<number | null>(null);

  const positions = useMemo(() => computeDeterministicLayout(sensors, edges), [sensors, edges]);
  const undirectedEdges = useMemo(() => deduplicateUndirectedEdges(edges), [edges]);

  const neighborIds = useMemo(() => {
    const set = new Set<number>();
    if (selectedSensorId === null) {
      return set;
    }
    for (const edge of undirectedEdges) {
      if (edge.a === selectedSensorId) set.add(edge.b);
      if (edge.b === selectedSensorId) set.add(edge.a);
    }
    return set;
  }, [undirectedEdges, selectedSensorId]);

  const hoveredSensor = useMemo(
    () => (hoveredId !== null ? sensors.find((s) => s.id === hoveredId) ?? null : null),
    [hoveredId, sensors]
  );

  return (
    <div className="relative">
      <div className="overflow-hidden rounded-xl border border-slate-200 bg-slate-50">
        <svg
          viewBox={`0 0 ${GRAPH_WIDTH} ${GRAPH_HEIGHT}`}
          className="h-auto w-full select-none"
          role="img"
          aria-label="Graphe routier PeMSD7 des 50 capteurs"
        >
          <g aria-label="Arêtes du réseau">
            {undirectedEdges.map((edge) => {
              const p1 = positions.get(edge.a);
              const p2 = positions.get(edge.b);
              if (!p1 || !p2) return null;

              const isHighlighted =
                selectedSensorId !== null &&
                (edge.a === selectedSensorId || edge.b === selectedSensorId);
              const dimmed = selectedSensorId !== null && !isHighlighted;

              return (
                <line
                  key={edge.key}
                  x1={p1.x}
                  y1={p1.y}
                  x2={p2.x}
                  y2={p2.y}
                  stroke={isHighlighted ? "#1d4ed8" : "#94a3b8"}
                  strokeWidth={isHighlighted ? 2.4 : 1.1}
                  strokeOpacity={dimmed ? 0.2 : isHighlighted ? 0.95 : 0.55}
                />
              );
            })}
          </g>

          <g aria-label="Capteurs">
            {sensors.map((sensor) => {
              const pos = positions.get(sensor.id);
              if (!pos) return null;

              const isSelected = sensor.id === selectedSensorId;
              const isNeighbor = neighborIds.has(sensor.id);
              const dimmed = selectedSensorId !== null && !isSelected && !isNeighbor;
              const speed = speedBySensorId.get(sensor.id);
              const fill = speedToColor(speed);

              return (
                <g
                  key={sensor.id}
                  data-testid={`sensor-node-${sensor.id}`}
                  transform={`translate(${pos.x}, ${pos.y})`}
                  onClick={() => onSelectSensor(sensor.id)}
                  onMouseEnter={() => setHoveredId(sensor.id)}
                  onMouseLeave={() => setHoveredId(null)}
                  onKeyDown={(e) => {
                    if (e.key === "Enter" || e.key === " ") {
                      e.preventDefault();
                      onSelectSensor(sensor.id);
                    }
                  }}
                  tabIndex={0}
                  role="button"
                  aria-label={`Capteur ${sensor.id} (PeMSD7 #${sensor.externalId})`}
                  aria-pressed={isSelected}
                  className="cursor-pointer focus:outline-none"
                  style={{ opacity: dimmed ? 0.3 : 1 }}
                >
                  {isSelected && (
                    <circle
                      r={14}
                      fill="none"
                      stroke="#1d4ed8"
                      strokeWidth={3}
                    />
                  )}
                  <circle
                    r={isSelected ? 9.5 : isNeighbor ? 8 : 7}
                    fill={fill}
                    stroke={isSelected ? "#0f172a" : isNeighbor ? "#1d4ed8" : "#ffffff"}
                    strokeWidth={isSelected ? 2 : 1.5}
                  />
                  <text
                    y={3.2}
                    textAnchor="middle"
                    fontSize={8.5}
                    fontWeight="700"
                    fill="#0f172a"
                    pointerEvents="none"
                  >
                    {sensor.id}
                  </text>
                </g>
              );
            })}
          </g>
        </svg>
      </div>

      {hoveredSensor && (
        <div
          role="status"
          className="pointer-events-none absolute left-3 top-3 rounded-lg border border-slate-300 bg-white/95 px-3 py-2 text-xs shadow-md"
        >
          <p className="font-semibold text-slate-900">
            Capteur #{hoveredSensor.id} (PeMSD7 {hoveredSensor.externalId})
          </p>
          <p className="text-slate-600">
            Vitesse observée :{" "}
            <span className="font-semibold text-slate-900">
              {speedBySensorId.has(hoveredSensor.id)
                ? `${speedBySensorId.get(hoveredSensor.id)!.toFixed(1)} (unité du jeu de données)`
                : "indisponible"}
            </span>
          </p>
        </div>
      )}

      <SpeedLegend />
    </div>
  );
}
