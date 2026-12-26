# Résultats des tests de charge JMeter — UrbanFlow Smart

- **Date d'exécution** : 2026-12-26 22:17:24 UTC
- **Outil** : Apache JMeter `5.6.3`
- **Ressources Docker hôte** : `4` CPU | `7.69 GiB` RAM
- **Limites** : JMeter, les services et TensorFlow en CPU partagent la même machine : valeurs indicatives, non représentatives d'une production.

## Profil `baseline`

| Libellé | Échantillons | Erreurs % | Moyenne (ms) | Médiane (ms) | p90 (ms) | p95 (ms) | p99 (ms) | Max (ms) | Débit (req/s) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| POST login (Prévisionnistes) | 1 | 0.00% | 502.0 | 502.0 | 502.0 | 502.0 | 502.0 | 502.0 | 1.99 |
| READ sensors | 20 | 0.00% | 96.5 | 93.0 | 178.1 | 214.1 | 216.0 | 216.0 | 0.35 |
| POST login (Lecteurs) | 1 | 0.00% | 505.0 | 505.0 | 505.0 | 505.0 | 505.0 | 505.0 | 1.98 |
| POST prediction LSTM | 20 | 0.00% | 526.5 | 367.5 | 1126.2 | 1496.9 | 1516.0 | 1516.0 | 0.36 |
| READ comparison GCN_LSTM | 20 | 0.00% | 139.9 | 89.5 | 287.6 | 559.0 | 573.0 | 573.0 | 0.37 |
| READ window | 19 | 0.00% | 116.1 | 80.0 | 359.0 | 464.0 | 464.0 | 464.0 | 0.35 |
| POST prediction GCN_LSTM | 21 | 0.00% | 686.9 | 567.0 | 1319.0 | 2214.6 | 2305.0 | 2305.0 | 0.36 |
| READ observations | 19 | 0.00% | 87.5 | 56.0 | 226.0 | 455.0 | 455.0 | 455.0 | 0.35 |
| READ graph | 19 | 0.00% | 114.7 | 74.0 | 295.0 | 343.0 | 343.0 | 343.0 | 0.35 |
| READ predictions list | 19 | 0.00% | 96.9 | 57.0 | 283.0 | 471.0 | 471.0 | 471.0 | 0.35 |
| Total | 159 | 0.00% | 242.6 | 104.0 | 658.0 | 871.0 | 1831.6 | 2305.0 | 2.67 |

## Profil `load`

| Libellé | Échantillons | Erreurs % | Moyenne (ms) | Médiane (ms) | p90 (ms) | p95 (ms) | p99 (ms) | Max (ms) | Débit (req/s) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| POST login (Prévisionnistes) | 4 | 0.00% | 296.2 | 278.5 | 433.0 | 433.0 | 433.0 | 433.0 | 0.27 |
| READ sensors | 168 | 0.00% | 264.0 | 127.5 | 601.3 | 976.9 | 2603.7 | 2801.0 | 1.43 |
| POST login (Lecteurs) | 6 | 0.00% | 353.5 | 349.5 | 692.0 | 692.0 | 692.0 | 692.0 | 0.35 |
| POST prediction LSTM | 66 | 21.21% | 907.5 | 455.5 | 2494.5 | 3123.4 | 6797.0 | 6797.0 | 0.59 |
| READ comparison GCN_LSTM | 66 | 22.73% | 275.1 | 141.5 | 590.3 | 999.0 | 3658.0 | 3658.0 | 0.59 |
| READ window | 166 | 0.00% | 355.2 | 175.5 | 894.6 | 1365.7 | 2272.8 | 2514.0 | 1.42 |
| POST prediction GCN_LSTM | 70 | 21.43% | 3842.6 | 2321.0 | 10495.0 | 19939.6 | 21202.0 | 21202.0 | 0.59 |
| READ observations | 165 | 0.00% | 226.0 | 133.0 | 452.2 | 560.3 | 2413.0 | 2516.0 | 1.42 |
| READ graph | 167 | 0.00% | 306.7 | 164.0 | 667.4 | 1087.2 | 2621.6 | 3133.0 | 1.42 |
| READ predictions list | 164 | 0.00% | 281.5 | 156.0 | 649.0 | 1014.2 | 2714.2 | 3725.0 | 1.42 |
| Total | 1042 | 4.22% | 564.6 | 178.0 | 1104.1 | 2205.7 | 6561.7 | 21202.0 | 8.65 |

## Profil `stress25`

| Libellé | Échantillons | Erreurs % | Moyenne (ms) | Médiane (ms) | p90 (ms) | p95 (ms) | p99 (ms) | Max (ms) | Débit (req/s) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| POST login (Prévisionnistes) | 10 | 0.00% | 555.3 | 381.0 | 1840.5 | 1937.0 | 1937.0 | 1937.0 | 0.35 |
| READ sensors | 327 | 0.00% | 388.6 | 169.0 | 871.2 | 1458.2 | 4973.0 | 6041.0 | 2.75 |
| POST login (Lecteurs) | 15 | 0.00% | 734.5 | 583.0 | 1648.0 | 1987.0 | 1987.0 | 1987.0 | 0.52 |
| POST prediction LSTM | 145 | 75.86% | 2130.3 | 1005.0 | 5324.8 | 9580.8 | 20381.4 | 23273.0 | 1.22 |
| READ comparison GCN_LSTM | 138 | 76.81% | 524.5 | 189.0 | 1183.4 | 2071.6 | 5590.0 | 5748.0 | 1.18 |
| READ window | 322 | 0.00% | 620.9 | 285.0 | 1598.7 | 2733.2 | 4737.7 | 5399.0 | 2.73 |
| POST prediction GCN_LSTM | 146 | 77.40% | 3124.2 | 1364.5 | 10311.8 | 10962.1 | 21854.2 | 22264.0 | 1.21 |
| READ observations | 321 | 0.00% | 457.9 | 221.0 | 1292.4 | 1791.7 | 3533.0 | 4150.0 | 2.73 |
| READ graph | 325 | 0.00% | 427.8 | 223.0 | 1095.2 | 1672.1 | 3089.5 | 4668.0 | 2.74 |
| READ predictions list | 313 | 0.00% | 428.7 | 172.0 | 1071.0 | 1626.1 | 4561.2 | 5867.0 | 2.70 |
| Total | 2062 | 15.96% | 776.5 | 253.5 | 1735.2 | 3267.8 | 10343.7 | 23273.0 | 16.99 |

## Profil `stress50`

| Libellé | Échantillons | Erreurs % | Moyenne (ms) | Médiane (ms) | p90 (ms) | p95 (ms) | p99 (ms) | Max (ms) | Débit (req/s) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| POST login (Prévisionnistes) | 20 | 0.00% | 644.2 | 610.0 | 1353.4 | 1494.8 | 1502.0 | 1502.0 | 0.69 |
| READ sensors | 684 | 0.00% | 343.4 | 182.0 | 990.0 | 1309.5 | 1827.4 | 2321.0 | 5.76 |
| POST login (Lecteurs) | 30 | 0.00% | 547.0 | 452.0 | 1274.3 | 1412.1 | 1554.0 | 1554.0 | 1.02 |
| POST prediction LSTM | 382 | 92.41% | 1421.5 | 742.0 | 3504.7 | 4991.4 | 10549.7 | 10888.0 | 3.22 |
| READ comparison GCN_LSTM | 373 | 89.81% | 461.7 | 293.0 | 1110.0 | 1500.8 | 2157.2 | 2495.0 | 3.17 |
| READ window | 674 | 0.00% | 619.0 | 280.0 | 1660.5 | 2411.0 | 4377.5 | 5077.0 | 5.71 |
| POST prediction GCN_LSTM | 388 | 90.21% | 2069.0 | 813.0 | 5803.7 | 10418.0 | 14343.0 | 20808.0 | 3.25 |
| READ observations | 664 | 0.00% | 402.7 | 202.5 | 1063.5 | 1531.5 | 2406.4 | 2763.0 | 5.65 |
| READ graph | 682 | 0.00% | 395.6 | 213.5 | 1011.4 | 1373.4 | 2270.8 | 2986.0 | 5.76 |
| READ predictions list | 657 | 0.00% | 364.8 | 205.0 | 878.6 | 1310.1 | 2171.0 | 3021.0 | 5.62 |
| Total | 4554 | 22.79% | 653.5 | 277.0 | 1484.5 | 2204.0 | 6636.4 | 20808.0 | 37.85 |

## Ressources (pics CPU / mémoire par conteneur)

### Profil `baseline`

| Conteneur | Pic CPU % | Pic Mémoire |
|---|---:|---:|
| `cranky_brown` | 173.82% | 150.4MiB |
| `proj_jeedeeplearning-ai-inference-1` | 157.36% | 444.4MiB |
| `proj_jeedeeplearning-api-gateway-1` | 145.44% | 249.1MiB |
| `proj_jeedeeplearning-frontend-1` | 22.93% | 48.95MiB |
| `proj_jeedeeplearning-postgres-1` | 32.04% | 136.2MiB |
| `proj_jeedeeplearning-road-network-service-1` | 31.07% | 335.8MiB |
| `proj_jeedeeplearning-traffic-data-service-1` | 38.85% | 349.8MiB |
| `proj_jeedeeplearning-traffic-forecast-service-1` | 30.89% | 385.4MiB |

### Profil `load`

| Conteneur | Pic CPU % | Pic Mémoire |
|---|---:|---:|
| `proj_jeedeeplearning-ai-inference-1` | 209.96% | 458.1MiB |
| `proj_jeedeeplearning-api-gateway-1` | 183.13% | 274.2MiB |
| `proj_jeedeeplearning-frontend-1` | 7.87% | 49.36MiB |
| `proj_jeedeeplearning-postgres-1` | 26.56% | 139.6MiB |
| `proj_jeedeeplearning-road-network-service-1` | 188.43% | 344.6MiB |
| `proj_jeedeeplearning-traffic-data-service-1` | 164.19% | 357MiB |
| `proj_jeedeeplearning-traffic-forecast-service-1` | 91.08% | 404.1MiB |
| `sweet_northcutt` | 206.47% | 177.5MiB |

### Profil `stress25`

| Conteneur | Pic CPU % | Pic Mémoire |
|---|---:|---:|
| `objective_nash` | 248.29% | 239.4MiB |
| `proj_jeedeeplearning-ai-inference-1` | 181.20% | 469MiB |
| `proj_jeedeeplearning-api-gateway-1` | 104.39% | 296.9MiB |
| `proj_jeedeeplearning-frontend-1` | 48.48% | 51.47MiB |
| `proj_jeedeeplearning-postgres-1` | 154.23% | 149.3MiB |
| `proj_jeedeeplearning-road-network-service-1` | 106.19% | 359.7MiB |
| `proj_jeedeeplearning-traffic-data-service-1` | 93.63% | 404.4MiB |
| `proj_jeedeeplearning-traffic-forecast-service-1` | 93.37% | 417.1MiB |

### Profil `stress50`

| Conteneur | Pic CPU % | Pic Mémoire |
|---|---:|---:|
| `proj_jeedeeplearning-ai-inference-1` | 154.79% | 473.1MiB |
| `proj_jeedeeplearning-api-gateway-1` | 172.97% | 469.8MiB |
| `proj_jeedeeplearning-frontend-1` | 16.43% | 50.46MiB |
| `proj_jeedeeplearning-postgres-1` | 75.23% | 155MiB |
| `proj_jeedeeplearning-road-network-service-1` | 85.73% | 363.5MiB |
| `proj_jeedeeplearning-traffic-data-service-1` | 127.83% | 575.7MiB |
| `proj_jeedeeplearning-traffic-forecast-service-1` | 89.61% | 468MiB |
| `sad_carson` | 184.66% | 441MiB |

## Erreurs observées

### Profil `load`

| Libellé | Code HTTP | Message | Occurrences |
|---|---|---|---:|
| POST prediction GCN_LSTM | `503` | Test failed: code expected to equal / ****** received : [[[503]]] ****** comparison: [[[201]]] / | 15 |
| READ comparison GCN_LSTM | `404` | Test failed: code expected to equal / ****** received : [[[404]]] ****** comparison: [[[200]]] / | 15 |
| POST prediction LSTM | `503` | Test failed: code expected to equal / ****** received : [[[503]]] ****** comparison: [[[201]]] / | 14 |

### Profil `stress25`

| Libellé | Code HTTP | Message | Occurrences |
|---|---|---|---:|
| POST prediction GCN_LSTM | `503` | Test failed: code expected to equal / ****** received : [[[503]]] ****** comparison: [[[201]]] / | 113 |
| POST prediction LSTM | `503` | Test failed: code expected to equal / ****** received : [[[503]]] ****** comparison: [[[201]]] / | 110 |
| READ comparison GCN_LSTM | `404` | Test failed: code expected to equal / ****** received : [[[404]]] ****** comparison: [[[200]]] / | 106 |

### Profil `stress50`

| Libellé | Code HTTP | Message | Occurrences |
|---|---|---|---:|
| POST prediction LSTM | `503` | Test failed: code expected to equal / ****** received : [[[503]]] ****** comparison: [[[201]]] / | 353 |
| POST prediction GCN_LSTM | `503` | Test failed: code expected to equal / ****** received : [[[503]]] ****** comparison: [[[201]]] / | 350 |
| READ comparison GCN_LSTM | `404` | Test failed: code expected to equal / ****** received : [[[404]]] ****** comparison: [[[200]]] / | 335 |
