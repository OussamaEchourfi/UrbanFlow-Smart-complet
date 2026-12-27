# Scénario de démonstration — UrbanFlow Smart (8 à 10 minutes)

## Étape 0 — Avant la présentation (1 min)

- **Action** : exécuter le contrôle automatisé puis remettre la base de prévisions à zéro :
  ```powershell
  powershell -File scripts/demo_check.ps1
  powershell -File scripts/reset_demo.ps1 -Force
  ```
- **Ce qu'on vérifie** : 7 conteneurs `healthy`, `633 600` observations, prévisions de référence conformes.

---

## Déroulé chronométré

| Temps | Étape / Écran | Action | Ce qu'on doit voir | Phrase à dire |
|---|---|---|---|---|
| 0:00 – 0:45 | **1. Connexion analyste** (`/login`) | Se connecter avec `analyste` / `analyste123` | Redirection vers le tableau de bord, rôle `ANALYSTE` affiché | « L'accès est protégé par Spring Cloud Gateway via JWT HS256 et contrôle d'accès par rôle. » |
| 0:45 – 1:45 | **2. Réseau routier** (`/`) | Survoler le graphe, cliquer sur le capteur `1` puis montrer le capteur `43` (`ext. 167`) | 50 capteurs colorés par vitesse, 456 arêtes, capteur `43` isolé sans arête | « Voici les 50 capteurs PeMSD7 et leurs 456 relations pondérées par noyau gaussien ; le capteur 167 est isolé dans le graphe d'origine. » |
| 1:45 – 2:30 | **3. Sélection d'instant** (`/`) | Choisir capteur `1` et instant `2012-06-07 13:30 UTC` | Fenêtre historique de 48 pas (4 heures) affichée | « Nous nous plaçons dans la zone de test pour prédire à +5, +10 et +15 minutes à partir des 4 dernières heures. » |
| 2:30 – 3:45 | **4. Prévision `GCN_LSTM`** (`/`) | Cliquer sur **Lancer la prévision** (`GCN_LSTM`) | Courbe +5/+10/+15 (`49.04 / 48.88 / 48.58`), version `L48-...`, latence modèle & totale | « Le service forecast orchestre la fenêtre sur traffic-data, appelle TensorFlow en FastAPI et archive la prédiction et ses latences. » |
| 3:45 – 5:00 | **5. Comparaison des modèles** (`/`) | Cliquer sur **Comparer les deux** | `GCN_LSTM` (`MAE 4.339 / RMSE 5.649`), `LSTM` (`MAE 4.333 / RMSE 5.709`) et persistance | « On compare les deux architectures face à la persistance ; sur l'ensemble du jeu de test, GCN_LSTM réduit le RMSE à 3.251 contre 3.329 pour LSTM. » |
| 5:00 – 5:45 | **6. Historique** (`/history`) | Ouvrir l'onglet **Historique** | Liste paginée avec modèle, version, horodatage, latence et statut `SUCCESS` | « Chaque prévision est persistée avec sa version exacte de modèle et ses métriques de comparaison. » |
| 5:45 – 6:45 | **7. Administration** (`/admin`) | Se déconnecter, se connecter avec `admin` / `admin123`, ouvrir `/admin` | Job d'import `633 600` lignes (`0` rejet) | « Le rôle ADMIN accède à la gestion des imports CSV/JSON ; un analyste reçoit un HTTP 403. » |
| 6:45 – 8:00 | **8. Résilience** (Terminal + UI) | `docker compose stop ai-inference`, lancer une prévision, puis `docker compose start ai-inference` | Erreur `AI_UNAVAILABLE` puis `CIRCUIT_OPEN` archivée `FAILED`, reprise ~40 s après | « Grâce à Resilience4j, un service IA indisponible ouvre le circuit sans bloquer l'application, trace l'échec et se rétablit automatiquement. » |
| 8:00 – 8:45 | **9. Tests REST automatisés** (Terminal) | Lancer `powershell -File scripts/run_rest_tests.ps1` | **68 requêtes / 136 assertions** `0` échec (~20 s) | « Notre suite Postman/Newman rejoue en 20 secondes l'ensemble des contrats REST et de sécurité. » |
| 8:45 – 9:30 | **10. CI Jenkins & Charge** | Montrer Jenkins (`http://localhost:8090`, si démarré) et [RESULTS.md](../tests/jmeter/RESULTS.md) | Build vert (236 tests JUnit) et rapport HTML JMeter `ci` | « Jenkins exécute de bout en bout les tests unitaires, le déploiement isolé, Newman, JMeter et le scan de secrets. » |

---

## Plan B en cas d'imprévu

1. **Prévision ou interface bloquée** : exécuter `powershell -File scripts/reset_demo.ps1 -Force` puis `powershell -File scripts/demo_check.ps1`.
2. **Captures de secours** : consulter `docs/screenshots/` (captures manuelles à ajouter, voir [docs/screenshots/README.md](screenshots/README.md)).

---

## Questions probables du jury

- **Pourquoi une architecture microservices ?** Pour isoler les responsabilités (référentiel graphe, séries temporelles volumineuses, orchestration résiliente) et faire évoluer chaque brique indépendamment avec son propre schéma PostgreSQL.
- **Pourquoi séparer l'inférence en Python (FastAPI) ?** L'écosystème TensorFlow/Keras 3 est natif en Python ; l'isoler évite d'embarquer des dépendances natives lourdes dans les JVM Spring Boot.
- **Pourquoi comparer à la persistance ?** C'est la baseline minimale en prévision de séries temporelles (répéter la dernière vitesse observée) : tout modèle utile doit faire mieux que la persistance sur l'ensemble du jeu de test.
- **Que vaut `GCN_LSTM` face à `LSTM` ?** Sur l'ensemble de test PeMSD7, `GCN_LSTM` obtient `MAE 1.853 / RMSE 3.251` contre `MAE 1.867 / RMSE 3.329` pour `LSTM` et `1.919 / 3.533` pour la persistance (gain surtout visible sur les pics d'erreur grâce au voisinage spatial).
- **Quelles sont les principales limites ?** Horodatage synthétique (CSV PeMSD7 sans dates), vitesses dans l'unité brute du dataset, exécution CPU en local et limitation de débit en mémoire mono-instance sur la Gateway.
