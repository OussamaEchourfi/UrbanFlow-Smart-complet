export type Role = "ADMIN" | "ANALYSTE";

export interface LoginResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  role: Role;
}

export interface MeResponse {
  username: string;
  role: Role;
}

export interface Sensor {
  id: number;
  externalId: number;
  name: string;
  displayX: number | null;
  displayY: number | null;
  active: boolean;
}

export interface Edge {
  id: number;
  sourceId: number;
  targetId: number;
  distance: number;
  weight: number;
}

export interface GraphResponse {
  sensors: Sensor[];
  edges: Edge[];
}

export interface Neighbor {
  sensorId: number;
  distance: number;
  weight: number;
}

export interface ObservationSummary {
  minTimestamp: string | null;
  maxTimestamp: string | null;
  sensorCount: number;
  observationCount: number;
  stepMinutes: number;
}

export interface ObservationWindow {
  size: number;
  timestamps: string[];
  sensorIds: number[];
  values: number[][];
}

export interface ObservationItem {
  sensorId: number;
  timestamp: string;
  speed: number;
}

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
}

export type ModelType = "LSTM" | "GCN_LSTM";
export type ModelChoice = ModelType | "BOTH";
export type PredictionStatus = "SUCCESS" | "FAILED";

export interface PredictedValue {
  stepIndex: number;
  minutesAhead: number;
  targetTime: string;
  speed: number;
}

export interface PredictionResponse {
  id: number;
  sensorId: number;
  modelType: ModelType;
  modelVersion: string | null;
  horizonMinutes: number;
  referenceTime: string;
  requestedAt: string;
  latencyMs: number | null;
  totalLatencyMs: number | null;
  status: PredictionStatus;
  errorCode: string | null;
  requestedBy: string;
  values: PredictedValue[];
}

export interface PredictionSummary {
  id: number;
  sensorId: number;
  modelType: ModelType;
  modelVersion: string | null;
  referenceTime: string;
  requestedAt: string;
  latencyMs: number | null;
  totalLatencyMs: number | null;
  status: PredictionStatus;
  errorCode: string | null;
}

export interface ComparisonPoint {
  targetTime: string;
  observed: number;
  predicted: number;
}

export interface ComparisonResponse {
  predictionId: number;
  mae: number;
  rmse: number;
  nbPoints: number;
  computedAt: string;
  points: ComparisonPoint[];
}

export interface ImportJob {
  jobId: number;
  fileName: string;
  format: "CSV" | "JSON";
  status: "PENDING" | "RUNNING" | "COMPLETED" | "FAILED";
  totalRows: number;
  importedRows: number;
  rejectedRows: number;
  startedAt: string;
  finishedAt: string | null;
}

export interface ImportRejection {
  lineNumber: number;
  reason: string;
}

export interface ErrorPayload {
  timestamp?: string;
  status?: number;
  code?: string;
  message?: string;
  path?: string;
  traceId?: string;
}
