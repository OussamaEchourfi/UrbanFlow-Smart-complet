import { describe, expect, it } from "vitest";
import { classifyTrafficLevel, findShortestPath } from "@/lib/routing";
import type { Edge, Sensor } from "@/lib/types";

const sensors: Sensor[] = [
  { id: 1, externalId: 9, name: "S1", displayX: null, displayY: null, active: true },
  { id: 2, externalId: 18, name: "S2", displayX: null, displayY: null, active: true },
  { id: 3, externalId: 20, name: "S3", displayX: null, displayY: null, active: true },
  { id: 43, externalId: 167, name: "Isolé", displayX: null, displayY: null, active: true },
];

const edges: Edge[] = [
  { id: 1, sourceId: 1, targetId: 2, distance: 1200, weight: 0.8 },
  { id: 2, sourceId: 2, targetId: 3, distance: 1400, weight: 0.7 },
  { id: 3, sourceId: 1, targetId: 3, distance: 5000, weight: 0.5 },
];

describe("findShortestPath & classifyTrafficLevel", () => {
  it("choisit le chemin le plus court en distance cumulée", () => {
    const res = findShortestPath(sensors, edges, 1, 3);
    expect(res.found).toBe(true);
    expect(res.sensorIds).toEqual([1, 2, 3]);
    expect(res.edges).toHaveLength(2);
    expect(res.totalDistance).toBe(2600);
  });

  it("retourne found=false pour un capteur isolé", () => {
    const res = findShortestPath(sensors, edges, 1, 43);
    expect(res.found).toBe(false);
    expect(res.sensorIds).toEqual([]);
  });

  it("gère départ == arrivée", () => {
    const res = findShortestPath(sensors, edges, 2, 2);
    expect(res.found).toBe(true);
    expect(res.sensorIds).toEqual([2]);
    expect(res.totalDistance).toBe(0);
  });

  it("classe correctement les niveaux de trafic", () => {
    expect(classifyTrafficLevel(65)).toBe("Fluide");
    expect(classifyTrafficLevel(42)).toBe("Dense");
    expect(classifyTrafficLevel(18)).toBe("Très lent");
    expect(classifyTrafficLevel(null)).toBe("Inconnu");
  });
});
