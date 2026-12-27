# Résultats des tests de charge JMeter — UrbanFlow Smart

- **Date d'exécution** : 2026-12-27 11:37:46 UTC
- **Outil** : Apache JMeter `5.6.3`
- **Ressources Docker hôte** : `4` CPU | `7.69 GiB` RAM
- **Limites** : JMeter, les services et TensorFlow en CPU partagent la même machine : valeurs indicatives, non représentatives d'une production.

## Profil `baseline`

| Libellé | Échantillons | Erreurs % | Moyenne (ms) | Médiane (ms) | p90 (ms) | p95 (ms) | p99 (ms) | Max (ms) | Débit (req/s) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| POST login (Prévisionnistes) | 1 | 0.00% | 297.0 | 297.0 | 297.0 | 297.0 | 297.0 | 297.0 | 3.37 |
| READ sensors | 22 | 0.00% | 39.3 | 31.5 | 84.4 | 94.3 | 96.0 | 96.0 | 0.38 |
| POST login (Lecteurs) | 1 | 0.00% | 297.0 | 297.0 | 297.0 | 297.0 | 297.0 | 297.0 | 3.37 |
| POST prediction LSTM | 28 | 0.00% | 308.6 | 248.0 | 582.8 | 762.0 | 807.0 | 807.0 | 0.48 |
| READ comparison GCN_LSTM | 27 | 0.00% | 72.5 | 60.0 | 159.8 | 186.4 | 202.0 | 202.0 | 0.48 |
| READ window | 21 | 0.00% | 48.8 | 41.0 | 89.2 | 121.5 | 125.0 | 125.0 | 0.38 |
| POST prediction GCN_LSTM | 28 | 0.00% | 246.5 | 194.5 | 436.2 | 564.4 | 609.0 | 609.0 | 0.48 |
| READ observations | 21 | 0.00% | 32.7 | 23.0 | 68.2 | 87.3 | 89.0 | 89.0 | 0.38 |
| READ graph | 22 | 0.00% | 59.4 | 51.0 | 124.5 | 186.0 | 194.0 | 194.0 | 0.38 |
| READ predictions list | 21 | 0.00% | 51.7 | 41.0 | 114.8 | 148.6 | 152.0 | 152.0 | 0.38 |
| Total | 192 | 0.00% | 120.1 | 62.5 | 297.0 | 398.7 | 714.0 | 807.0 | 3.21 |

## Profil `load`

| Libellé | Échantillons | Erreurs % | Moyenne (ms) | Médiane (ms) | p90 (ms) | p95 (ms) | p99 (ms) | Max (ms) | Débit (req/s) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| POST login (Prévisionnistes) | 4 | 0.00% | 312.2 | 355.0 | 445.0 | 445.0 | 445.0 | 445.0 | 0.27 |
| READ sensors | 227 | 0.00% | 80.9 | 47.0 | 190.0 | 265.2 | 439.7 | 642.0 | 1.93 |
| POST login (Lecteurs) | 6 | 0.00% | 255.5 | 228.0 | 404.0 | 404.0 | 404.0 | 404.0 | 0.37 |
| POST prediction LSTM | 151 | 0.00% | 589.0 | 379.0 | 1384.8 | 1720.0 | 2644.8 | 2675.0 | 1.29 |
| READ comparison GCN_LSTM | 148 | 0.00% | 123.3 | 71.0 | 322.0 | 410.9 | 639.4 | 734.0 | 1.27 |
| READ window | 225 | 0.00% | 111.9 | 68.0 | 239.8 | 339.5 | 642.5 | 672.0 | 1.93 |
| POST prediction GCN_LSTM | 151 | 0.00% | 745.9 | 533.0 | 1677.8 | 1920.8 | 2968.6 | 3251.0 | 1.29 |
| READ observations | 223 | 0.00% | 67.0 | 45.0 | 158.6 | 191.0 | 282.3 | 353.0 | 1.92 |
| READ graph | 226 | 0.00% | 88.2 | 54.5 | 234.2 | 271.9 | 403.3 | 478.0 | 1.92 |
| READ predictions list | 222 | 0.00% | 80.3 | 47.0 | 181.0 | 237.7 | 409.4 | 610.0 | 1.92 |
| Total | 1583 | 0.00% | 201.4 | 79.0 | 482.2 | 846.6 | 1791.8 | 3251.0 | 13.25 |

## Profil `stress25`

| Libellé | Échantillons | Erreurs % | Moyenne (ms) | Médiane (ms) | p90 (ms) | p95 (ms) | p99 (ms) | Max (ms) | Débit (req/s) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| POST login (Prévisionnistes) | 10 | 0.00% | 373.9 | 244.5 | 963.3 | 986.0 | 986.0 | 986.0 | 0.36 |
| READ sensors | 501 | 0.00% | 114.0 | 65.0 | 288.6 | 364.4 | 576.8 | 727.0 | 4.21 |
| POST login (Lecteurs) | 15 | 0.00% | 456.1 | 322.0 | 1207.4 | 1601.0 | 1601.0 | 1601.0 | 0.51 |
| POST prediction LSTM | 199 | 0.00% | 1693.3 | 1601.0 | 3278.0 | 4106.0 | 4724.0 | 4867.0 | 1.67 |
| READ comparison GCN_LSTM | 197 | 0.00% | 189.1 | 120.0 | 509.2 | 593.7 | 1021.3 | 1083.0 | 1.68 |
| READ window | 492 | 0.00% | 180.6 | 115.0 | 435.8 | 520.4 | 794.2 | 893.0 | 4.19 |
| POST prediction GCN_LSTM | 206 | 0.00% | 1866.1 | 1758.5 | 3322.7 | 3980.7 | 5061.5 | 5323.0 | 1.72 |
| READ observations | 491 | 0.00% | 104.1 | 62.0 | 254.0 | 334.4 | 544.2 | 1069.0 | 4.20 |
| READ graph | 498 | 0.00% | 140.2 | 87.0 | 324.5 | 469.1 | 777.0 | 904.0 | 4.20 |
| READ predictions list | 488 | 0.00% | 114.5 | 70.0 | 280.0 | 374.6 | 656.0 | 785.0 | 4.19 |
| Total | 3097 | 0.00% | 352.6 | 100.0 | 808.6 | 2095.3 | 3686.3 | 5323.0 | 25.66 |

## Profil `stress50`

| Libellé | Échantillons | Erreurs % | Moyenne (ms) | Médiane (ms) | p90 (ms) | p95 (ms) | p99 (ms) | Max (ms) | Débit (req/s) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| POST login (Prévisionnistes) | 20 | 0.00% | 969.9 | 700.0 | 2621.7 | 2885.3 | 2897.0 | 2897.0 | 0.69 |
| READ sensors | 905 | 0.00% | 150.6 | 79.0 | 392.4 | 536.4 | 827.2 | 1189.0 | 7.68 |
| POST login (Lecteurs) | 30 | 0.00% | 901.4 | 595.0 | 2296.5 | 2574.3 | 2593.0 | 2593.0 | 1.03 |
| POST prediction LSTM | 177 | 0.00% | 4884.9 | 4535.0 | 8128.8 | 9151.1 | 10845.8 | 10923.0 | 1.48 |
| READ comparison GCN_LSTM | 164 | 0.00% | 228.6 | 122.5 | 579.0 | 704.2 | 1523.7 | 1590.0 | 1.40 |
| READ window | 889 | 0.00% | 266.7 | 165.0 | 643.0 | 856.5 | 1342.0 | 1803.0 | 7.61 |
| POST prediction GCN_LSTM | 186 | 2.15% | 5053.5 | 4901.0 | 8323.5 | 9856.6 | 10699.6 | 10938.0 | 1.54 |
| READ observations | 883 | 0.00% | 173.6 | 88.0 | 485.6 | 608.8 | 1072.7 | 1373.0 | 7.60 |
| READ graph | 897 | 0.00% | 192.9 | 115.0 | 466.4 | 561.0 | 954.5 | 1386.0 | 7.64 |
| READ predictions list | 878 | 0.00% | 166.7 | 87.0 | 405.5 | 600.0 | 1110.7 | 1580.0 | 7.60 |
| Total | 5029 | 0.08% | 543.8 | 119.0 | 760.0 | 4046.5 | 7713.4 | 10938.0 | 41.37 |

## Ressources — CPU moyen par conteneur (régime établi)

> Fenêtre mesurée : de `début du JTL + rampUp` jusqu'à `début du JTL + duration` (hors démarrage et génération HTML). Capacité totale machine : `400%` (4 CPU).

### Profil `baseline` (somme moyenne des CPU : **113.42%** / 400%)

| Conteneur | CPU moyen % | Pic CPU % | Pic Mémoire |
|---|---:|---:|---:|
| `goofy_hofstadter` | 29.58% | 190.45% | 165.8MiB |
| `proj_jeedeeplearning-ai-inference-1` | 38.25% | 76.01% | 414.8MiB |
| `proj_jeedeeplearning-api-gateway-1` | 16.98% | 64.79% | 294.6MiB |
| `proj_jeedeeplearning-frontend-1` | 0.00% | 0.02% | 53.03MiB |
| `proj_jeedeeplearning-postgres-1` | 6.98% | 11.90% | 96.51MiB |
| `proj_jeedeeplearning-road-network-service-1` | 4.95% | 14.77% | 323.5MiB |
| `proj_jeedeeplearning-traffic-data-service-1` | 8.48% | 20.17% | 330.9MiB |
| `proj_jeedeeplearning-traffic-forecast-service-1` | 8.20% | 16.47% | 372.7MiB |

### Profil `load` (somme moyenne des CPU : **275.23%** / 400%)

| Conteneur | CPU moyen % | Pic CPU % | Pic Mémoire |
|---|---:|---:|---:|
| `hopeful_joliot` | 19.86% | 85.21% | 187.7MiB |
| `proj_jeedeeplearning-ai-inference-1` | 122.11% | 193.83% | 447.8MiB |
| `proj_jeedeeplearning-api-gateway-1` | 24.28% | 58.01% | 296.2MiB |
| `proj_jeedeeplearning-frontend-1` | 1.53% | 7.16% | 53.09MiB |
| `proj_jeedeeplearning-postgres-1` | 12.41% | 17.63% | 100.5MiB |
| `proj_jeedeeplearning-road-network-service-1` | 24.90% | 55.81% | 338.3MiB |
| `proj_jeedeeplearning-traffic-data-service-1` | 26.48% | 53.98% | 361.9MiB |
| `proj_jeedeeplearning-traffic-forecast-service-1` | 43.66% | 99.74% | 386.9MiB |

### Profil `stress25` (somme moyenne des CPU : **376.90%** / 400%)

| Conteneur | CPU moyen % | Pic CPU % | Pic Mémoire |
|---|---:|---:|---:|
| `proj_jeedeeplearning-ai-inference-1` | 165.80% | 233.67% | 466.2MiB |
| `proj_jeedeeplearning-api-gateway-1` | 41.45% | 79.18% | 300.9MiB |
| `proj_jeedeeplearning-frontend-1` | 0.86% | 10.31% | 53.09MiB |
| `proj_jeedeeplearning-postgres-1` | 22.81% | 48.56% | 107.2MiB |
| `proj_jeedeeplearning-road-network-service-1` | 36.54% | 79.03% | 356.3MiB |
| `proj_jeedeeplearning-traffic-data-service-1` | 41.67% | 71.65% | 363.7MiB |
| `proj_jeedeeplearning-traffic-forecast-service-1` | 44.03% | 76.42% | 421.7MiB |
| `zealous_cori` | 23.73% | 100.11% | 272.4MiB |

### Profil `stress50` (somme moyenne des CPU : **392.40%** / 400%)

| Conteneur | CPU moyen % | Pic CPU % | Pic Mémoire |
|---|---:|---:|---:|
| `pensive_dewdney` | 53.67% | 265.12% | 381.4MiB |
| `proj_jeedeeplearning-ai-inference-1` | 145.34% | 219.52% | 471.5MiB |
| `proj_jeedeeplearning-api-gateway-1` | 37.76% | 74.88% | 302.4MiB |
| `proj_jeedeeplearning-frontend-1` | 1.53% | 7.21% | 54.77MiB |
| `proj_jeedeeplearning-postgres-1` | 24.71% | 38.92% | 110.3MiB |
| `proj_jeedeeplearning-road-network-service-1` | 47.18% | 104.39% | 369.9MiB |
| `proj_jeedeeplearning-traffic-data-service-1` | 50.95% | 84.62% | 477.6MiB |
| `proj_jeedeeplearning-traffic-forecast-service-1` | 31.25% | 65.25% | 409.2MiB |

## Erreurs observées

### Profil `stress50`

| Libellé | Code HTTP | Message | Occurrences |
|---|---|---|---:|
| POST prediction GCN_LSTM | `503` | Test failed: code expected to equal / ****** received : [[[503]]] ****** comparison: [[[201]]] / | 4 |
