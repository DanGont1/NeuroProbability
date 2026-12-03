# NeuroProbability — NP-ABL-02

Checkpoint experimental, 3 decembrie 2026. NP-REF-01 rămâne nemodificat.

## Protocol
- Sursa: https://github.com/daowa89/lottery-archive/blob/main/de/lotto_6aus49/results.csv
- 400 extrageri; 350 runde evaluate, 2023-07-26–2026-11-28.
- Maximum 50 extrageri anterioare; ferestre 25, 33, 50. Traiectoriile istorice sunt trunchiate la limita de 50.
- 2.500 combinații candidate uniforme distincte, 10 combinații finale de 6 numere; fără familii obligatorii.
- 5 repetări, seed LCG 20261203 + 811*rep, multiplicator 1664525, increment 1013904223, modulo 2^32. Aceleași candidate per rundă pentru toate modelele.
- Sortare descrescătoare după punctaj, apoi selecție greedy cu suprapunere maximă 1, 2 sau 3. Toate configurațiile au generat 10 combinații.
- Clasamentul compozit este midrank al sumei rangurilor celor trei ferestre; rang mic = frecvență mare. Zone 1–16/17–33/34–49, egalități la delimitarea zonelor rezolvate prin număr crescător.

## Punctaj de referință
Individual, suma componentelor:
1. Mișcare imediată v = rang anterior minus rang curent: |v| <= 0.5: +0.22; |v| <= 3: +0.08; altfel -0.12.
2. Traiectorie v5: |v5| <= 0.5: +0.18; 3 < v5 <= 8: +0.12; |v5| > 8: -0.10; altfel 0.
3. Consens ferestre: toate fierbinți +0.17; toate reci -0.08; altfel 0.
4. Persistență fierbinte: cel puțin 8 stări consecutive în aceeași zonă și zonă curentă fierbinte +0.12.
5. Stabilitate zonă: cel mult o schimbare în ultimele 10 tranziții +0.08.
6. Ascensiune rece: zonă rece și 0 < v <= 3: +0.10.
Perechi: semnul mișcării în fiecare din ultimele 10 tranziții (prag ±0.5); suma produselor semnelor celor două numere egală cu zero: +0.10, altfel 0.
Punctaj combinație = media celor 6 punctaje individuale + media celor 15 punctaje perechi.

## Rezultate medii
Fiecare celulă: combinații cu minimum 3 / exact 4 / runde cu minimum 3 într-o combinație.

| Eliminare | Max 1 | Max 2 | Max 3 |
|---|---:|---:|---:|
| Niciuna | 78.0 / 4.2 / 70.4 | 95.8 / 7.0 / 75.6 | 95.2 / 5.8 / 67.4 |
| Perechi | 83.8 / 3.2 / 77.2 | 94.0 / 7.4 / 74.2 | 98.0 / 6.2 / 71.8 |
| Mișcare 1 | 84.2 / 4.0 / 77.2 | 91.0 / 6.8 / 70.0 | 89.8 / 5.2 / 64.2 |
| Perechi + mișcare 1 | 84.4 / 5.0 / 73.8 | 92.0 / 6.2 / 71.0 | 93.0 / 5.8 / 66.4 |
| Stabilitate | 82.4 / 4.8 / 76.2 | 97.0 / 7.2 / 75.4 | 95.8 / 7.0 / 66.4 |
| Perechi + stabilitate | 85.0 / 5.4 / 78.4 | 93.6 / 7.0 / 75.4 | 96.8 / 6.4 / 70.2 |
| Mișcare 1 + stabilitate | 80.8 / 3.4 / 73.6 | 95.0 / 7.0 / 74.2 | 92.6 / 5.8 / 65.8 |
| Toate trei | 83.2 / 4.6 / 74.6 | 95.6 / 6.2 / 74.8 | 95.4 / 7.0 / 69.0 |
| Aleatoriu | 62.0 / 3.4 / 58.6 | 62.4 / 2.6 / 59.0 | 65.0 / 3.0 / 60.0 |

Nicio combinație de șase numere corecte. Rezultate retrospective pe același istoric utilizat pentru dezvoltarea ipotezelor; repetările nu sunt extrageri independente. Nu se confirmă avantaj predictiv. Nu s-a modificat aplicația sau repository-ul.

Următorul control propus: test de permutare/reconstrucție pe istorice sintetice uniforme, cu aceeași procedură de selecție a configurațiilor, apoi validare prospectivă a configurațiilor înghețate.
