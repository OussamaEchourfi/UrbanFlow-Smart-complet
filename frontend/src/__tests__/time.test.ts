import { describe, expect, it } from "vitest";
import {
  DEFAULT_TEST_REFERENCE_INDEX,
  getReferenceBounds,
  indexToInstant,
  instantToIndex,
  isAlignedTo5Min,
} from "@/lib/time";

describe("time helpers", () => {
  it("converts index 10818 to 2012-06-07T13:30:00Z and round-trips", () => {
    const iso = indexToInstant(DEFAULT_TEST_REFERENCE_INDEX);
    expect(iso).toBe("2012-06-07T13:30:00Z");
    expect(instantToIndex(iso)).toBe(10818);
  });

  it("validates 5-minute alignment", () => {
    expect(isAlignedTo5Min("2012-06-07T13:30:00Z")).toBe(true);
    expect(isAlignedTo5Min("2012-06-07T13:32:00Z")).toBe(false);
    expect(isAlignedTo5Min("2012-06-07T13:30:15Z")).toBe(false);
  });

  it("computes min and max reference bounds", () => {
    const bounds = getReferenceBounds("2012-06-13T23:55:00Z");
    expect(bounds.minIso).toBe("2012-05-01T03:55:00Z");
    expect(bounds.maxIso).toBe("2012-06-13T23:55:00Z");
    expect(bounds.maxComparisonIso).toBe("2012-06-13T23:40:00Z");
  });
});
