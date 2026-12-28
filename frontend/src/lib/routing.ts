import type { Edge, Sensor } from "./types";

export interface ShortestPathResult {
  found: boolean;
  sensorIds: number[];
  edges: Edge[];
  totalDistance: number;
}

export type TrafficLevel = "Fluide" | "Dense" | "Très lent" | "Inconnu";

export function classifyTrafficLevel(speed: number | null | undefined): TrafficLevel {
  if (speed === null || speed === undefined || Number.isNaN(speed)) {
    return "Inconnu";
  }
  if (speed >= 55) {
    return "Fluide";
  }
  if (speed >= 30) {
    return "Dense";
  }
  return "Très lent";
}

/**
 * Plus court chemin (Dijkstra) sur les arêtes orientées du graphe routier,
 * pondéré par `edge.distance`.
 */
export function findShortestPath(
  sensors: Sensor[],
  edges: Edge[],
  startId: number,
  endId: number
): ShortestPathResult {
  if (startId === endId) {
    const exists = sensors.some((s) => s.id === startId);
    return {
      found: exists,
      sensorIds: exists ? [startId] : [],
      edges: [],
      totalDistance: 0,
    };
  }

  const adjacency = new Map<number, Edge[]>();
  for (const s of sensors) {
    adjacency.set(s.id, []);
  }
  for (const edge of edges) {
    if (edge.sourceId === edge.targetId) {
      continue;
    }
    const list = adjacency.get(edge.sourceId);
    if (list) {
      list.push(edge);
    }
  }

  const dist = new Map<number, number>();
  const prevNode = new Map<number, number>();
  const prevEdge = new Map<number, Edge>();
  const unvisited = new Set<number>();

  for (const s of sensors) {
    dist.set(s.id, Infinity);
    unvisited.add(s.id);
  }
  if (!dist.has(startId) || !dist.has(endId)) {
    return { found: false, sensorIds: [], edges: [], totalDistance: 0 };
  }
  dist.set(startId, 0);

  while (unvisited.size > 0) {
    let current: number | null = null;
    let best = Infinity;
    for (const id of unvisited) {
      const d = dist.get(id) ?? Infinity;
      if (d < best) {
        best = d;
        current = id;
      }
    }

    if (current === null || best === Infinity || current === endId) {
      break;
    }
    unvisited.delete(current);

    const neighbors = adjacency.get(current) ?? [];
    for (const edge of neighbors) {
      if (!unvisited.has(edge.targetId)) {
        continue;
      }
      const alt = best + Math.max(0, edge.distance);
      if (alt < (dist.get(edge.targetId) ?? Infinity)) {
        dist.set(edge.targetId, alt);
        prevNode.set(edge.targetId, current);
        prevEdge.set(edge.targetId, edge);
      }
    }
  }

  const finalDist = dist.get(endId) ?? Infinity;
  if (finalDist === Infinity) {
    return { found: false, sensorIds: [], edges: [], totalDistance: 0 };
  }

  const sensorIds: number[] = [];
  const pathEdges: Edge[] = [];
  let cursor: number | undefined = endId;
  while (cursor !== undefined) {
    sensorIds.unshift(cursor);
    const e = prevEdge.get(cursor);
    if (e) {
      pathEdges.unshift(e);
    }
    cursor = prevNode.get(cursor);
  }

  return {
    found: true,
    sensorIds,
    edges: pathEdges,
    totalDistance: finalDist,
  };
}
