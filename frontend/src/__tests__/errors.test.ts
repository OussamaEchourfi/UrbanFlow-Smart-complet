import { describe, expect, it } from "vitest";
import { formatErrorWithTrace, getErrorMessage } from "@/lib/errors";

const KNOWN_CODES = [
  "WINDOW_INCOMPLETE",
  "NO_OBSERVATIONS",
  "OBSERVATIONS_MISSING",
  "PREDICTION_FAILED",
  "SENSOR_NOT_FOUND",
  "INVALID_REFERENCE_TIME",
  "AI_UNAVAILABLE",
  "AI_TIMEOUT",
  "CIRCUIT_OPEN",
  "AI_MODEL_NOT_LOADED",
  "SERVICE_UNAVAILABLE",
  "GATEWAY_TIMEOUT",
  "RATE_LIMITED",
  "FORBIDDEN",
  "UNAUTHORIZED",
  "INVALID_CREDENTIALS",
];

describe("errors mapping", () => {
  it("provides a distinct French message for every known backend/gateway code", () => {
    const generic = getErrorMessage("TOTALLY_UNKNOWN_CODE_XYZ");
    for (const code of KNOWN_CODES) {
      const msg = getErrorMessage(code);
      expect(msg).not.toBe(generic);
      expect(msg.length).toBeGreaterThan(10);
    }
  });

  it("returns generic message with trace reference for unknown code", () => {
    const formatted = formatErrorWithTrace("UNKNOWN_999", "trace-abc-123");
    expect(formatted.title).toContain("erreur inattendue");
    expect(formatted.traceRef).toBe("Réf. : trace-abc-123");
  });
});
