import { describe, expect, it } from "vitest";
import { computeMae, computePersistencePredictions, computeRmse } from "@/lib/metrics";

describe("metrics helpers", () => {
  it("computes exact MAE and RMSE for errors [1, -2, 2]", () => {
    const observed = [51, 48, 52];
    const predicted = [50, 50, 50];
    expect(computeMae(observed, predicted)).toBeCloseTo(5 / 3, 10);
    expect(computeRmse(observed, predicted)).toBeCloseTo(Math.sqrt(3), 10);
  });

  it("repeats reference speed for persistence baseline", () => {
    expect(computePersistencePredictions(62.4, 3)).toEqual([62.4, 62.4, 62.4]);
  });
});
