import { describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import { computeDeterministicLayout, NetworkGraph } from "@/components/NetworkGraph";
import type { Edge, Sensor } from "@/lib/types";

function build50Sensors(): Sensor[] {
  return Array.from({ length: 50 }, (_, idx) => {
    const id = idx + 1;
    return {
      id,
      externalId: 100 + id,
      name: `Capteur ${id}`,
      displayX: null,
      displayY: null,
      active: true,
    };
  });
}

function buildSampleEdges(): Edge[] {
  // Le capteur 43 est volontairement laissé isolé (aucune arête)
  const edges: Edge[] = [];
  let eid = 1;
  for (let i = 1; i <= 49; i += 1) {
    if (i === 43 || i + 1 === 43) continue;
    edges.push({ id: eid++, sourceId: i, targetId: i + 1, distance: 100, weight: 0.9 });
    edges.push({ id: eid++, sourceId: i + 1, targetId: i, distance: 100, weight: 0.9 });
  }
  return edges;
}

describe("NetworkGraph", () => {
  it("renders all 50 sensors including isolated sensor 43", () => {
    const sensors = build50Sensors();
    const edges = buildSampleEdges();
    const speeds = new Map<number, number>([[1, 55.2], [43, 61.0]]);

    render(
      <NetworkGraph
        sensors={sensors}
        edges={edges}
        selectedSensorId={1}
        speedBySensorId={speeds}
        onSelectSensor={vi.fn()}
      />
    );

    for (let id = 1; id <= 50; id += 1) {
      expect(screen.getByTestId(`sensor-node-${id}`)).toBeInTheDocument();
    }
  });

  it("computes identical coordinates across two consecutive layout runs", () => {
    const sensors = build50Sensors();
    const edges = buildSampleEdges();

    const first = computeDeterministicLayout(sensors, edges);
    const second = computeDeterministicLayout(sensors, edges);

    expect(first.size).toBe(50);
    for (const s of sensors) {
      expect(first.get(s.id)).toEqual(second.get(s.id));
    }
  });
});
