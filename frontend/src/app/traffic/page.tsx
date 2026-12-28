"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { RequireRole } from "@/lib/auth";
import { api } from "@/lib/api";
import { classifyTrafficLevel, findShortestPath } from "@/lib/routing";
import {
  addMinutes,
  DEFAULT_TEST_REFERENCE_INDEX,
  formatUtcDateTime,
  formatUtcShort,
  indexToInstant,
  MIN_REFERENCE_INDEX,
} from "@/lib/time";
import type {
  Edge,
  ModelType,
  ObservationSummary,
  ObservationWindow,
  PredictionResponse,
  Sensor,
} from "@/lib/types";
import { ErrorBanner } from "@/components/ErrorBanner";
import { LoadingSkeleton } from "@/components/LoadingSkeleton";
import { ReferenceTimePicker } from "@/components/ReferenceTimePicker";
import { SpeedLegend } from "@/components/SpeedLegend";
import { TrafficMapGraph } from "@/components/TrafficMapGraph";

interface TimelineFrame {
  label: string;
  timestamp: string;
  isForecast: boolean;
  speeds: Map<number, number>;
}

const DEFAULT_REF_TIME = indexToInstant(DEFAULT_TEST_REFERENCE_INDEX);

export default function TrafficPage() {
  return (
    <RequireRole roles={["ANALYSTE", "ADMIN"]}>
      <TrafficExplorer />
    </RequireRole>
  );
}

function TrafficExplorer() {
  const [sensors, setSensors] = useState<Sensor[]>([]);
  const [edges, setEdges] = useState<Edge[]>([]);
  const [summary, setSummary] = useState<ObservationSummary | null>(null);
  const [windowData, setWindowData] = useState<ObservationWindow | null>(null);
  const [loadingInit, setLoadingInit] = useState(true);
  const [errorObj, setErrorObj] = useState<unknown>(null);

  const [startSensorId, setStartSensorId] = useState<number>(1);
  const [endSensorId, setEndSensorId] = useState<number>(10);
  const [referenceTime, setReferenceTime] = useState<string>(DEFAULT_REF_TIME);
  const [modelType, setModelType] = useState<ModelType>("GCN_LSTM");

  const [predicting, setPredicting] = useState(false);
  const [pathPredictions, setPathPredictions] = useState<Map<number, PredictionResponse>>(new Map());
  const [frameIndex, setFrameIndex] = useState<number>(3);
  const [playing, setPlaying] = useState<boolean>(false);

  const minRefTime = useMemo(() => indexToInstant(MIN_REFERENCE_INDEX), []);
  const maxRefTime = useMemo(() => {
    if (!summary?.maxTimestamp) {
      return DEFAULT_REF_TIME;
    }
    return addMinutes(summary.maxTimestamp, -15);
  }, [summary]);

  // Chargement initial du graphe et du résumé
  useEffect(() => {
    let active = true;
    async function load() {
      setLoadingInit(true);
      setErrorObj(null);
      try {
        const [graph, obsSummary] = await Promise.all([
          api.getGraph(),
          api.getObservationsSummary(),
        ]);
        if (!active) return;
        setSensors(graph.sensors);
        setEdges(graph.edges);
        setSummary(obsSummary);
      } catch (err) {
        if (active) setErrorObj(err);
      } finally {
        if (active) setLoadingInit(false);
      }
    }
    load();
    return () => {
      active = false;
    };
  }, []);

  // Chargement de la fenêtre 48x50 à l'instant de référence
  useEffect(() => {
    if (sensors.length === 0) return;
    let active = true;
    async function loadWindow() {
      try {
        const win = await api.getObservationsWindow(48, referenceTime);
        if (!active) return;
        setWindowData(win);
        setPathPredictions(new Map());
        setFrameIndex(3);
        setPlaying(false);
      } catch (err) {
        if (active) setErrorObj(err);
      }
    }
    loadWindow();
    return () => {
      active = false;
    };
  }, [referenceTime, sensors.length]);

  const shortestPath = useMemo(
    () => findShortestPath(sensors, edges, startSensorId, endSensorId),
    [sensors, edges, startSensorId, endSensorId]
  );

  // Construction des 7 frames temporelles (t-15, t-10, t-5, t0, +5, +10, +15)
  const frames: TimelineFrame[] = useMemo(() => {
    if (!windowData || windowData.timestamps.length < 4) {
      return [];
    }
    const len = windowData.timestamps.length;
    const baseOffsets = [
      { idx: len - 4, label: "-15 min", isForecast: false },
      { idx: len - 3, label: "-10 min", isForecast: false },
      { idx: len - 2, label: "-5 min", isForecast: false },
      { idx: len - 1, label: "Réf. (t0)", isForecast: false },
    ];

    const result: TimelineFrame[] = baseOffsets.map(({ idx, label, isForecast }) => {
      const speeds = new Map<number, number>();
      const row = windowData.values[idx] ?? [];
      windowData.sensorIds.forEach((sid, col) => {
        if (row[col] !== undefined) {
          speeds.set(sid, row[col]);
        }
      });
      return {
        label,
        timestamp: windowData.timestamps[idx],
        isForecast,
        speeds,
      };
    });

    if (pathPredictions.size > 0) {
      const refSpeeds = result[result.length - 1].speeds;
      for (const step of [1, 2, 3]) {
        const speeds = new Map<number, number>(refSpeeds);
        pathPredictions.forEach((pred, sid) => {
          const val = pred.values.find((v) => v.stepIndex === step);
          if (val) {
            speeds.set(sid, val.speed);
          }
        });
        result.push({
          label: `+${step * 5} min`,
          timestamp: addMinutes(referenceTime, step * 5),
          isForecast: true,
          speeds,
        });
      }
    }

    return result;
  }, [windowData, pathPredictions, referenceTime]);

  const currentFrame = frames[Math.min(frameIndex, Math.max(0, frames.length - 1))] ?? null;

  // Animation Play / Pause sur la barre temporelle
  useEffect(() => {
    if (!playing || frames.length <= 1) {
      return;
    }
    const timer = window.setInterval(() => {
      setFrameIndex((prev) => (prev + 1) % frames.length);
    }, 1200);
    return () => window.clearInterval(timer);
  }, [playing, frames.length]);

  const handleAnalyzeRoute = useCallback(async () => {
    if (!shortestPath.found || shortestPath.sensorIds.length === 0) {
      return;
    }
    setPredicting(true);
    setErrorObj(null);
    setPlaying(false);
    try {
      const targetSensors = shortestPath.sensorIds.slice(0, 10);
      const responses = await Promise.all(
        targetSensors.map((sid) => api.createPrediction(sid, modelType, referenceTime))
      );
      const map = new Map<number, PredictionResponse>();
      for (const r of responses) {
        map.set(r.sensorId, r);
      }
      setPathPredictions(map);
      setFrameIndex(4); // Positionne directement sur +5 min prédit
    } catch (err) {
      setErrorObj(err);
    } finally {
      setPredicting(false);
    }
  }, [shortestPath, modelType, referenceTime]);

  // Calcul des vitesses moyennes sur l'itinéraire pour la recommandation de départ
  const routeSummary = useMemo(() => {
    if (!shortestPath.found || frames.length === 0) {
      return null;
    }
    const avgOnFrame = (frame: TimelineFrame): number | null => {
      const vals = shortestPath.sensorIds
        .map((id) => frame.speeds.get(id))
        .filter((v): v is number => v !== undefined);
      if (vals.length === 0) return null;
      return vals.reduce((a, b) => a + b, 0) / vals.length;
    };

    const refFrame = frames[3];
    const refAvg = refFrame ? avgOnFrame(refFrame) : null;
    const candidates = frames.slice(3).map((f) => ({
      label: f.label,
      timestamp: f.timestamp,
      avgSpeed: avgOnFrame(f),
    }));

    let best = candidates[0] ?? null;
    for (const c of candidates) {
      if (c.avgSpeed !== null && (best?.avgSpeed === null || c.avgSpeed > (best?.avgSpeed ?? -1))) {
        best = c;
      }
    }

    return {
      refAvg,
      best,
      candidates,
    };
  }, [shortestPath, frames]);

  if (loadingInit) {
    return (
      <div className="mx-auto max-w-7xl px-4 py-6 sm:px-6">
        <LoadingSkeleton heightClass="h-96" label="Chargement du réseau et du trafic..." />
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-7xl space-y-5 px-4 py-6 sm:px-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold text-slate-900">Trafic &amp; Itinéraire sur le graphe</h1>
          <p className="text-xs text-slate-600">
            Visualisation dynamique des 50 capteurs et 456 tronçons PeMSD7 (sans coordonnées GPS ; vitesses dans l&apos;unité du jeu de données).
          </p>
        </div>
        <div className="rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs text-slate-700 shadow-sm">
          Instant : <span className="font-semibold text-slate-900">{formatUtcDateTime(currentFrame?.timestamp ?? referenceTime)}</span>
        </div>
      </div>

      {Boolean(errorObj) && <ErrorBanner error={errorObj} onDismiss={() => setErrorObj(null)} />}

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        {/* Panneau gauche : Itinéraire & Recommandation */}
        <section className="space-y-4 rounded-2xl border border-slate-200 bg-white p-5 shadow-sm lg:col-span-4">
          <div className="flex items-center justify-between">
            <h2 className="text-base font-bold text-slate-900">Votre itinéraire</h2>
            <button
              type="button"
              onClick={() => {
                const tmp = startSensorId;
                setStartSensorId(endSensorId);
                setEndSensorId(tmp);
              }}
              className="rounded-lg border border-slate-200 px-2.5 py-1 text-xs font-medium text-slate-700 hover:bg-slate-50"
              title="Inverser départ et arrivée"
            >
              ⇅ Inverser
            </button>
          </div>

          <div className="space-y-3">
            <div>
              <label htmlFor="start-sensor" className="block text-xs font-semibold text-slate-700">
                Départ
              </label>
              <select
                id="start-sensor"
                value={startSensorId}
                onChange={(e) => setStartSensorId(Number(e.target.value))}
                className="mt-1 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-emerald-600 focus:outline-none"
              >
                {sensors.map((s) => (
                  <option key={s.id} value={s.id}>
                    Capteur #{s.id} — ext. {s.externalId}
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label htmlFor="end-sensor" className="block text-xs font-semibold text-slate-700">
                Arrivée
              </label>
              <select
                id="end-sensor"
                value={endSensorId}
                onChange={(e) => setEndSensorId(Number(e.target.value))}
                className="mt-1 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-emerald-600 focus:outline-none"
              >
                {sensors.map((s) => (
                  <option key={s.id} value={s.id}>
                    Capteur #{s.id} — ext. {s.externalId}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <ReferenceTimePicker
            valueIso={referenceTime}
            minIso={minRefTime}
            maxIso={maxRefTime}
            onChange={setReferenceTime}
          />

          <div>
            <span className="block text-xs font-semibold text-slate-700">Modèle d&apos;inférence</span>
            <div className="mt-1 grid grid-cols-2 gap-2">
              {(["GCN_LSTM", "LSTM"] as ModelType[]).map((m) => (
                <button
                  key={m}
                  type="button"
                  onClick={() => setModelType(m)}
                  className={`rounded-lg border px-3 py-2 text-xs font-semibold transition-colors ${
                    modelType === m
                      ? "border-emerald-600 bg-emerald-50 text-emerald-800"
                      : "border-slate-200 bg-white text-slate-700 hover:bg-slate-50"
                  }`}
                >
                  {m}
                </button>
              ))}
            </div>
          </div>

          <button
            type="button"
            disabled={predicting || !shortestPath.found}
            onClick={handleAnalyzeRoute}
            className="w-full rounded-xl bg-emerald-700 px-4 py-2.5 text-sm font-semibold text-white shadow-sm transition-colors hover:bg-emerald-800 disabled:cursor-not-allowed disabled:opacity-50"
          >
            {predicting
              ? "Calcul des prévisions..."
              : "Prévoir le trafic sur l'itinéraire"}
          </button>

          {/* Résultat itinéraire */}
          {!shortestPath.found ? (
            <div className="rounded-xl border border-amber-200 bg-amber-50 p-3 text-xs text-amber-800">
              Aucun chemin connecté entre le capteur #{startSensorId} et le capteur #{endSensorId} (ex. capteur #43 isolé dans PeMSD7).
            </div>
          ) : (
            <div className="space-y-3 rounded-xl border border-emerald-200 bg-emerald-50/70 p-4">
              <div className="flex items-center justify-between text-xs text-emerald-900">
                <span className="font-semibold">
                  {shortestPath.edges.length} tronçon(s) · {shortestPath.sensorIds.length} capteurs
                </span>
                <span>Distance PeMSD7 : {shortestPath.totalDistance.toFixed(0)}</span>
              </div>

              {routeSummary?.best && (
                <div>
                  <div className="text-xs font-medium text-emerald-800">Départ conseillé (fenêtre +0 à +15 min)</div>
                  <div className="mt-0.5 text-2xl font-bold text-emerald-950">
                    {formatUtcShort(routeSummary.best.timestamp)} UTC{" "}
                    <span className="text-sm font-semibold text-emerald-700">({routeSummary.best.label})</span>
                  </div>
                  <div className="mt-1 text-xs text-emerald-800">
                    Vitesse moyenne sur le trajet :{" "}
                    <span className="font-semibold">
                      {routeSummary.best.avgSpeed !== null ? routeSummary.best.avgSpeed.toFixed(1) : "—"}
                    </span>{" "}
                    ({classifyTrafficLevel(routeSummary.best.avgSpeed)})
                  </div>
                </div>
              )}

              <div className="text-[11px] text-emerald-800">
                Chemin : {shortestPath.sensorIds.map((id) => `#${id}`).join(" → ")}
              </div>
            </div>
          )}
        </section>

        {/* Panneau droit : Carte graphe + barre temporelle */}
        <section className="space-y-4 lg:col-span-8">
          <div className="rounded-2xl border border-slate-200 bg-white p-4 shadow-sm">
            <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-3 text-xs">
                <span className="inline-flex items-center gap-1.5 font-medium text-slate-700">
                  <span className="h-2.5 w-2.5 rounded-full bg-green-600" /> Fluide (≥ 55)
                </span>
                <span className="inline-flex items-center gap-1.5 font-medium text-slate-700">
                  <span className="h-2.5 w-2.5 rounded-full bg-yellow-500" /> Dense (30–55)
                </span>
                <span className="inline-flex items-center gap-1.5 font-medium text-slate-700">
                  <span className="h-2.5 w-2.5 rounded-full bg-red-600" /> Très lent (&lt; 30)
                </span>
              </div>
              <SpeedLegend />
            </div>

            <TrafficMapGraph
              sensors={sensors}
              edges={edges}
              speedsBySensor={currentFrame?.speeds ?? new Map()}
              pathSensorIds={shortestPath.sensorIds}
              startSensorId={startSensorId}
              endSensorId={endSensorId}
              onSelectSensor={(sid) => {
                if (sid !== startSensorId) {
                  setEndSensorId(sid);
                }
              }}
            />

            {/* Barre temporelle Play / Pause */}
            {frames.length > 0 && (
              <div className="mt-4 rounded-xl border border-slate-200 bg-slate-50 px-4 py-3">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div className="flex items-center gap-3">
                    <button
                      type="button"
                      onClick={() => setPlaying((p) => !p)}
                      className="flex h-9 w-9 items-center justify-center rounded-full bg-emerald-700 text-sm font-bold text-white shadow hover:bg-emerald-800"
                      aria-label={playing ? "Pause" : "Lecture"}
                    >
                      {playing ? "❚❚" : "▶"}
                    </button>
                    <div>
                      <div className="text-xs font-semibold text-slate-900">
                        {currentFrame?.isForecast ? "Prévision" : "Observé"} à {formatUtcShort(currentFrame?.timestamp ?? referenceTime)} UTC{" "}
                        <span className="ml-1 rounded bg-slate-200 px-1.5 py-0.5 text-[11px] font-medium text-slate-700">
                          {currentFrame?.label}
                        </span>
                      </div>
                      <div className="text-[11px] text-slate-500">
                        {pathPredictions.size === 0
                          ? "Cliquez sur « Prévoir le trafic sur l'itinéraire » pour ajouter les horizons +5/+10/+15 min."
                          : `Modèle ${modelType} actif sur ${pathPredictions.size} capteur(s) de l'itinéraire.`}
                      </div>
                    </div>
                  </div>
                </div>

                <div className="mt-3">
                  <input
                    type="range"
                    min={0}
                    max={frames.length - 1}
                    value={Math.min(frameIndex, frames.length - 1)}
                    onChange={(e) => {
                      setPlaying(false);
                      setFrameIndex(Number(e.target.value));
                    }}
                    className="w-full accent-emerald-700"
                    aria-label="Curseur temporel du trafic"
                  />
                  <div className="mt-1 flex justify-between text-[11px] text-slate-600">
                    {frames.map((f, i) => (
                      <button
                        key={f.label}
                        type="button"
                        onClick={() => {
                          setPlaying(false);
                          setFrameIndex(i);
                        }}
                        className={`rounded px-1 py-0.5 ${
                          i === frameIndex ? "bg-emerald-100 font-bold text-emerald-900" : "hover:text-slate-900"
                        }`}
                      >
                        {f.label}
                      </button>
                    ))}
                  </div>
                </div>
              </div>
            )}
          </div>
        </section>
      </div>
    </div>
  );
}
