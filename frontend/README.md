# Frontend (`frontend`)

Interface web **Next.js 15** (App Router), **React 19**, **TypeScript strict**, **Tailwind CSS 3.4**, **Recharts 3** et **d3-force**.

## Stack & Structure

- `src/app/login/page.tsx` : authentification JWT sans état via `POST /api/auth/login`.
- `src/app/page.tsx` : tableau de bord principal (`Réseau routier` SVG déterministe + panneau `Prévision` avec comparaison `GCN-LSTM` / `LSTM` / `Persistance`).
- `src/app/predictions/page.tsx` : historique paginé et filtrable des prévisions archivées avec volet de détail et comparaison.
- `src/app/admin/page.tsx` : vue en lecture seule pour le rôle `ADMIN` (résumé des observations, journaux d'import et rejets).
- `src/app/healthz/route.ts` : sonde de santé Docker (`GET /healthz` -> `200 {"status":"ok"}`).
- `src/lib/` : client `apiFetch` typé (ajout automatique de `Authorization` et `X-Trace-Id`), contexte `AuthProvider`, utilitaires temporels synthétiques (`step = 5 min` depuis `2012-05-01T00:00:00Z`), métriques (`MAE`, `RMSE`, persistance) et échelle de couleurs.

## Variables d'environnement

- `GATEWAY_INTERNAL_URL` : lue au moment du `next build` pour configurer le rewrite `/api/:path*` vers `api-gateway` (dans Docker : `http://api-gateway:8080` ; en local hors Docker : `http://localhost:8088`).

## Développement local

1. Créer `frontend/.env.local` (ignoré par Git) :
   ```env
   GATEWAY_INTERNAL_URL=http://localhost:8088
   ```
2. Lancer le serveur de développement sur `http://localhost:3000` :
   ```powershell
   npm run dev
   ```

## Tests & Qualité (via Docker)

```powershell
docker run --rm -v "${PWD}/frontend:/app" -w /app node:22-alpine sh -c "npm ci && npm run lint && npm test"
docker run --rm -v "${PWD}/frontend:/app" -w /app node:22-alpine npm run build
```
