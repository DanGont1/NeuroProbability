# NeuroProbability — NP-REF-01

Data cercetării: 3 decembrie 2026. Reper retrospectiv, nu validare predictivă independentă.

## Date și procedură reproductibilă
- Sursă: https://github.com/daowa89/lottery-archive/blob/main/de/lotto_6aus49/results.csv (ramura main, ultimele 400 de rânduri din intervalul 18.01.2023–03.12.2026 disponibile la rulare; ultimul rând 28.11.2026).
- 350 de runde evaluate, 26.07.2023–28.11.2026; fiecare folosește exclusiv ultimele 50 de extrageri precedente.
- 10 combinații de șase numere distincte, fără familii obligatorii. 2.500 de combinații candidate uniforme, distincte, pe rundă. Clasare descrescătoare după punctaj; selecție greedy, maximum 3 numere comune cu fiecare combinație deja selectată (test secundar: maximum 1).
- 5 repetări, seed inițial 20261203 + 811 * indicele repetării (0–4); generator LCG: seed=(1664525*seed+1013904223) mod 2^32, u=seed/2^32. Eșantionare Fisher–Yates parțială; sortare numerică a combinației. Egalități de punctaj rezolvate prin ordinea inițială a candidaților.
- Fiecare clasament al frecvențelor pe 25, 33, 50 de runde utilizează rang mediu la egalități. Clasamentul compozit este rangul sumei celor trei ranguri (mai mic = mai fierbinte). Istoric de 11 stări, de la 40 la 50 de rânduri din memoria fixă de 50; ferestrele istorice de 50 sunt trunchiate la datele disponibile. Zone: rang 1–16 fierbinte, 17–33 mediu, 34–49 rece; clasificarea curentă z folosește ordonarea cu departajare numerică.

## Punctaj
Pentru fiecare număr, v = rang anterior minus rang curent; v5 = rang de acum 5 runde minus rang curent. Viteza pozitivă indică ascensiune.
1. Mișcare 1: +0.22 dacă |v|<=0.5; +0.08 dacă 0.5<|v|<=3; altfel -0.12.
2. Traiectorie 5: +0.18 dacă |v5|<=0.5; +0.12 dacă 3<v5<=8; -0.10 dacă |v5|>8; altfel 0.
3. Consens: +0.17 dacă toate trei rangurile individuale sunt fierbinți; -0.08 dacă toate sunt reci; altfel 0.
4. Persistență: +0.12 dacă zona compozită curentă este fierbinte și durata zonei (pe ranguri medii istorice) >=8 stări; altfel 0.
5. Stabilitate: +0.08 dacă zona de rang mediu s-a schimbat cel mult o dată în ultimele 10 tranziții; altfel 0.
6. Ascensiune rece: +0.10 dacă zona curentă este rece și 0<v<=3; altfel 0.
7. Perechi: pentru fiecare dintre 15 perechi, +0.10 dacă suma produselor semnelor celor 10 mișcări individuale este 0; altfel 0. Semnul este 0 când |v|<=0.5.
Punctajul combinației = media celor șase punctaje individuale + media celor 15 punctaje de pereche.

## Rezultate medii: 350 de runde, 3.500 combinații finale per repetare
| Model | Max comune | Exact 3 | Exact 4 | Exact 5 | Exact 6 | Minimum 3 | Runde cu minimum 3 | Primele 175: min 3 | Ultimele 175: min 3 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Reper complet | 3 | 89.4 | 5.8 | 0 | 0 | 95.2 | 67.4 | 50.8 | 44.4 |
| Fără mișcare 1 | 3 | 84.6 | 5.2 | 0 | 0 | 89.8 | 64.2 | 40.8 | 49.0 |
| Fără traiectorie 5 | 3 | 82.8 | 4.2 | 0.4 | 0 | 87.4 | 64.6 | 45.4 | 42.0 |
| Fără consens | 3 | 87.4 | 6.2 | 0 | 0 | 93.6 | 69.0 | 48.0 | 45.6 |
| Fără persistență fierbinte | 3 | 87.4 | 6.0 | 0 | 0 | 93.4 | 68.0 | 50.2 | 43.2 |
| Fără stabilitate zonă | 3 | 88.6 | 7.0 | 0.2 | 0 | 95.8 | 66.4 | 49.6 | 46.2 |
| Fără ascensiune rece | 3 | 88.2 | 5.2 | 0 | 0 | 93.4 | 66.8 | 49.0 | 44.4 |
| Fără perechi | 3 | 91.6 | 6.2 | 0.2 | 0 | 98.0 | 71.8 | 48.6 | 49.4 |
| Aleatoriu | 3 | 61.8 | 3.0 | 0.2 | 0 | 65.0 | 60.0 | 30.4 | 34.6 |
| Reper complet | 1 | 73.8 | 4.2 | 0 | 0 | 78.0 | 70.4 | 40.0 | 38.0 |
| Fără mișcare 1 | 1 | 80.0 | 4.0 | 0.2 | 0 | 84.2 | 77.2 | 40.2 | 44.0 |
| Fără perechi | 1 | 80.4 | 3.2 | 0.2 | 0 | 83.8 | 77.2 | 40.4 | 43.4 |
| Aleatoriu | 1 | 58.6 | 3.4 | 0 | 0 | 62.0 | 58.6 | 32.2 | 29.8 |

## Limitări
Toate variantele au fost explorate pe același istoric; primele și ultimele 175 nu sunt validări independente. Repetările schimbă candidații, nu extragerile. Ponderile sunt euristice, iar selecția examinează un eșantion, nu toate combinațiile posibile. Diferențele nu justifică un avantaj predictiv sau cheltuieli de joc. Următoarele extrageri neutilizate pot fi folosite pentru o validare virtuală a configurațiilor înghețate. Aplicația și repository-ul nu au fost modificate.
