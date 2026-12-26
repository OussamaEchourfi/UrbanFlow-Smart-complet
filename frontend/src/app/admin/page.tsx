"use client";

import { useEffect, useState } from "react";
import { api } from "@/lib/api";
import { RequireRole } from "@/lib/auth";
import { formatUtcDateTime } from "@/lib/time";
import type {
  ImportJob,
  ImportRejection,
  ObservationSummary,
  PageResponse,
} from "@/lib/types";
import { ErrorBanner } from "@/components/ErrorBanner";
import { LoadingSkeleton } from "@/components/LoadingSkeleton";

function AdminContent() {
  const [summary, setSummary] = useState<ObservationSummary | null>(null);
  const [importsPage, setImportsPage] = useState<PageResponse<ImportJob> | null>(null);
  const [page, setPage] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<unknown>(null);

  const [selectedJobId, setSelectedJobId] = useState<number | null>(null);
  const [rejections, setRejections] = useState<PageResponse<ImportRejection> | null>(null);
  const [rejectionsLoading, setRejectionsLoading] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setError(null);

    Promise.all([
      api.getObservationsSummary(controller.signal),
      api.listImports(page, 20, controller.signal),
    ])
      .then(([sum, imps]) => {
        setSummary(sum);
        setImportsPage(imps);
      })
      .catch((err) => {
        if (!controller.signal.aborted) {
          setError(err);
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setLoading(false);
        }
      });

    return () => controller.abort();
  }, [page]);

  useEffect(() => {
    if (selectedJobId === null) {
      return;
    }
    const controller = new AbortController();
    setRejectionsLoading(true);
    api
      .listImportRejections(selectedJobId, 0, 50, controller.signal)
      .then((res) => setRejections(res))
      .catch((err) => {
        if (!controller.signal.aborted) {
          setError(err);
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setRejectionsLoading(false);
        }
      });
    return () => controller.abort();
  }, [selectedJobId]);

  const totalPages = importsPage
    ? Math.max(1, Math.ceil(importsPage.totalElements / importsPage.size))
    : 1;

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-xl font-bold text-slate-900">Administration des données</h1>
        <p className="text-xs text-slate-500">
          Vue en lecture seule de l&apos;état du référentiel d&apos;observations et des journaux d&apos;import.
        </p>
      </div>

      <div className="rounded-xl border border-blue-200 bg-blue-50 px-4 py-3 text-xs text-blue-900">
        Note : cette page est en lecture seule et ne comporte aucun formulaire d&apos;import. L&apos;importation de fichiers CSV/JSON s&apos;effectue par script Python ou Postman via l&apos;endpoint <code className="font-mono font-semibold">POST /api/data/import</code>.
      </div>

      <ErrorBanner error={error} onDismiss={() => setError(null)} />

      {loading ? (
        <LoadingSkeleton heightClass="h-64" label="Chargement des données d'administration..." />
      ) : (
        <>
          {/* Résumé des observations */}
          {summary && (
            <section className="grid grid-cols-1 gap-4 sm:grid-cols-4">
              <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
                <p className="text-xs font-medium text-slate-500">Capteurs actifs avec données</p>
                <p className="mt-1 text-2xl font-bold text-slate-900">{summary.sensorCount}</p>
              </div>
              <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
                <p className="text-xs font-medium text-slate-500">Observations totales</p>
                <p className="mt-1 text-2xl font-bold text-slate-900">
                  {summary.observationCount.toLocaleString("fr-FR")}
                </p>
              </div>
              <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
                <p className="text-xs font-medium text-slate-500">Début de période</p>
                <p className="mt-1 text-sm font-semibold text-slate-900">
                  {formatUtcDateTime(summary.minTimestamp)}
                </p>
              </div>
              <div className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
                <p className="text-xs font-medium text-slate-500">Fin de période</p>
                <p className="mt-1 text-sm font-semibold text-slate-900">
                  {formatUtcDateTime(summary.maxTimestamp)}
                </p>
              </div>
            </section>
          )}

          {/* Liste des imports */}
          <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
            <div className="rounded-2xl border border-slate-200 bg-white shadow-sm lg:col-span-8">
              <div className="border-b border-slate-200 px-4 py-3">
                <h2 className="text-sm font-bold text-slate-900">Historique des imports</h2>
              </div>
              <div className="overflow-x-auto">
                <table className="min-w-full divide-y divide-slate-200 text-left text-xs">
                  <thead className="bg-slate-50 font-semibold text-slate-700">
                    <tr>
                      <th className="px-3 py-2.5">Job</th>
                      <th className="px-3 py-2.5">Fichier</th>
                      <th className="px-3 py-2.5">Format</th>
                      <th className="px-3 py-2.5">Statut</th>
                      <th className="px-3 py-2.5">Importées</th>
                      <th className="px-3 py-2.5">Rejetées</th>
                      <th className="px-3 py-2.5">Démarré le</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {importsPage && importsPage.content.length > 0 ? (
                      importsPage.content.map((job) => (
                        <tr
                          key={job.jobId}
                          onClick={() => setSelectedJobId(job.jobId)}
                          className={`cursor-pointer hover:bg-blue-50/50 ${
                            selectedJobId === job.jobId ? "bg-blue-50" : ""
                          }`}
                        >
                          <td className="px-3 py-2 font-semibold">{job.jobId}</td>
                          <td className="px-3 py-2 font-mono">{job.fileName}</td>
                          <td className="px-3 py-2">{job.format}</td>
                          <td className="px-3 py-2">
                            <span
                              className={`rounded px-2 py-0.5 font-semibold ${
                                job.status === "COMPLETED"
                                  ? "bg-emerald-100 text-emerald-800"
                                  : job.status === "FAILED"
                                  ? "bg-red-100 text-red-800"
                                  : "bg-slate-100 text-slate-700"
                              }`}
                            >
                              {job.status}
                            </span>
                          </td>
                          <td className="px-3 py-2 font-semibold text-emerald-700">
                            {job.importedRows.toLocaleString("fr-FR")}
                          </td>
                          <td className="px-3 py-2 font-semibold text-amber-700">
                            {job.rejectedRows.toLocaleString("fr-FR")}
                          </td>
                          <td className="px-3 py-2 text-slate-600">{formatUtcDateTime(job.startedAt)}</td>
                        </tr>
                      ))
                    ) : (
                      <tr>
                        <td colSpan={7} className="px-4 py-8 text-center text-slate-500">
                          Aucun import enregistré.
                        </td>
                      </tr>
                    )}
                  </tbody>
                </table>
              </div>

              {importsPage && (
                <div className="flex items-center justify-between border-t border-slate-200 px-4 py-3 text-xs text-slate-600">
                  <span>
                    Page {importsPage.page + 1} / {totalPages} ({importsPage.totalElements} imports)
                  </span>
                  <div className="flex gap-2">
                    <button
                      type="button"
                      disabled={page <= 0}
                      onClick={() => setPage((p) => Math.max(0, p - 1))}
                      className="rounded border border-slate-300 px-2.5 py-1 font-medium hover:bg-slate-50 disabled:opacity-50"
                    >
                      Précédent
                    </button>
                    <button
                      type="button"
                      disabled={page + 1 >= totalPages}
                      onClick={() => setPage((p) => p + 1)}
                      className="rounded border border-slate-300 px-2.5 py-1 font-medium hover:bg-slate-50 disabled:opacity-50"
                    >
                      Suivant
                    </button>
                  </div>
                </div>
              )}
            </div>

            {/* Détail des rejets */}
            <aside className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm lg:col-span-4">
              <h2 className="text-sm font-bold text-slate-900">Détail des rejets</h2>
              {selectedJobId === null ? (
                <p className="mt-3 text-xs text-slate-500">
                  Cliquez sur un import pour consulter les lignes rejetées.
                </p>
              ) : rejectionsLoading ? (
                <div className="mt-3">
                  <LoadingSkeleton heightClass="h-40" label="Chargement des rejets..." />
                </div>
              ) : rejections && rejections.content.length > 0 ? (
                <ul className="mt-3 max-h-80 space-y-2 overflow-y-auto text-xs">
                  {rejections.content.map((rej, idx) => (
                    <li
                      key={`${rej.lineNumber}-${idx}`}
                      className="rounded-lg border border-slate-200 bg-slate-50 px-3 py-2"
                    >
                      <span className="font-semibold text-slate-900">Ligne {rej.lineNumber} :</span>{" "}
                      <span className="text-slate-700">{rej.reason}</span>
                    </li>
                  ))}
                </ul>
              ) : (
                <p className="mt-3 text-xs text-slate-500">Aucun rejet enregistré pour cet import.</p>
              )}
            </aside>
          </div>
        </>
      )}
    </div>
  );
}

export default function AdminPage() {
  return (
    <RequireRole roles={["ADMIN"]}>
      <AdminContent />
    </RequireRole>
  );
}
