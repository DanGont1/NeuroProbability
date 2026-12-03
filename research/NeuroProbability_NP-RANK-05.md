# NeuroProbability — NP-RANK-05

Data: 2026-12-03. Experiment retrospectiv, exclusiv virtual.

## Configurație
- Sursă: https://github.com/daowa89/lottery-archive/blob/main/de/lotto_6aus49/results.csv
- 400 extrageri, 2023-02-01 – 2026-11-28. 350 ținte: 2023-07-26 – 2026-11-28.
- 50 extrageri maximum per predicție. Ferestre 25, 33, 50. Clasament pe frecvențe cu ranguri medii la egalitate; rang comun al sumei celor trei ranguri. Istoric ranguri la ultimele 11 stări, limitat strict la cele 50 de extrageri (fereastra de 50 este trunchiată pentru stările anterioare).
- Zone: poziții 1–16, 17–33, 34–49, ordonate după rang comun; departajare numerică ascendentă. Pentru consens și persistență se folosesc ranguri medii.
- Punctaj individual: mișcare v = rang anterior minus rang actual: +0.22 dacă |v|<=0.5, +0.08 dacă |v|<=3, altfel -0.12. Traiectorie v5: +0.18 dacă |v5|<=0.5, +0.12 dacă 3<v5<=8, -0.10 dacă |v5|>8, altfel 0. Consens: +0.17 dacă toate trei rangurile sunt în zona fierbinte, -0.08 dacă toate sunt în zona rece. Persistență fierbinte >=8 stări: +0.06. Cel mult o schimbare de zonă în ultimele 10 tranziții: +0.08. Număr rece cu 0<v<=3: +0.10. Fără perechi sau triplete. Punctaj combinație = media celor șase punctaje individuale.
- 2500 candidați uniformi distinctivi pe rundă, fără familii obligatorii. Generator LCG uint32: seed=1664525*seed+1013904223; eșantionare Fisher-Yates parțială; 5 repetări reale cu semințe 20261203+j*811. Sortare descrescătoare după punctaj, stabilă la egalitate. Selectare greedy a 10 combinații, cu suprapunere maximă 1, 2 sau 3. Control: 5 istorice sintetice uniforme de 400 extrageri, semințe 7319421+j*1299709 pentru extrageri; aceleași semințe pentru candidați ca în istoricul real.

## Clasament: minimum 3 potriviri la 1000 de combinații
| Rang | Real | Control |
|---|---:|---:|
| 1–10 | 29.142857 | 21.828571 |
| 11–20 | 25.771429 | 18.800000 |
| 21–50 | 23.714286 | 19.961905 |
| 51–100 | 23.531429 | 19.268571 |
| 101–500 | 20.887143 | 18.752857 |
| 501–1000 | 19.408000 | 18.808000 |
| 1001–1500 | 18.196571 | 18.629714 |
| 1501–2000 | 17.380571 | 18.582857 |
| 2001–2500 | 16.502857 | 18.501714 |

AUC (>=3 potriviri vs rest): real 0.5280953; control 0.5025823. Baseline teoretic ~18.64/1000.

## Selecție finală: media pe 350 runde
| Max comune | Exact 3 | Exact 4 | Exact 5 | >=3 | Runde >=3 | Rang mediu |
|---|---:|---:|---:|---:|---:|---:|
| 1 | 78.4 | 3.2 | 0 | 81.6 | 76.4 | 125.3402 |
| 2 | 85.8 | 6.6 | 0 | 92.4 | 74.2 | 13.7678 |
| 3 | 94.8 | 6.8 | 0.2 | 101.8 | 74.4 | 6.1903 |

Niciun rezultat cu 6 potriviri. Modelul fără restricții (primele 10 brute): 102.0 potriviri >=3, 7.2 exact 4. Toate rezultatele reutilizează aceleași 350 extrageri reale; candidații nu sunt observații independente. Nu se confirmă avantajul predictiv. Rularea anterioară de 100 istorice din conversație nu a putut fi verificată din ieșirea de execuție disponibilă; acest checkpoint nu se bazează pe ea. Recomandarea metodologică este înghețarea formulei și validarea prospectivă virtuală, fără optimizare suplimentară pe același eșantion.
