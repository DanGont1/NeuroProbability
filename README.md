# NeuroProbability 6.0 — Statistical Research

Laborator de validare prospectivă virtuală pentru LOTTO 6aus49. Nu este un sistem cu avantaj predictiv demonstrat. Nu include integrare de cumpărare a biletelor. Superzahl este păstrat separat în CSV, nu evaluat de algoritm.

## Instalare și înlocuire în repository

Pachetul este un proiect complet de surse pentru repository-ul existent `DanGont1/NeuroProbability`, branch `main`, nu un APK. Vezi `INSTALARE_GIT.md`. Identitatea `com.neuroprobability`, Gradle 8.9, Android plugin 8.7.3, Kotlin 2.0.21, target/compile SDK 35 și fluxul de semnare existent sunt păstrate. VersionCode 60, versionName 6.0. Nu publica secretele de semnare și nu șterge repository-ul sau configurația Actions.

## Bază activă strictă de 50

- CSV inițial: `app/src/main/assets/modern_ordered.csv`, 50 extrageri (plus antet), 10.06.2026–28.11.2026, extras din CSV-ul ordonat al repository-ului original. Ordinea bilelor nu este relevantă; la salvare sunt sortate crescător.
- Sursa online publică verificată în cercetare: `https://raw.githubusercontent.com/daowa89/lottery-archive/main/de/lotto_6aus49/results.csv`. Este o arhivă terță, nu un serviciu oficial garantat. Ultima extragere accesibilă în momentul pregătirii: 28.11.2026; 02.12.2026 nu este inventată. Actualizează online sau introdu manual după verificarea rezultatului oficial.
- La import, datele sunt citite incremental, păstrând numai ultimele 50 distincte. Fiecare adăugare elimină cea mai veche dată. Duplicate identice ignorate; conflictele de numere sau Superzahl sunt refuzate. Motorul refuză orice intrare care nu are exact 50.
- Fișierul local `statistical-v6/active50.csv` este separat de `research.json`; acesta din urmă păstrează doar rapoartele datate, combinațiile virtuale, configurațiile, rezultatele și fotografia analizei numerelor. Nu este niciodată citit de motorul statistic ca sursă de frecvențe.
- Aplicația verifică sursa GitHub proprie și arhiva publică la deschidere (automat) sau prin buton. JobScheduler solicită verificare periodică aproximativ la 6 ore, în funcție de Android și conectivitate. Notificările necesită permisiune. Importul manual în aplicație actualizează local, nu scrie în GitHub.
- Workflow-ul `Update rolling 50 draws` actualizează fișierul Git programat după miercuri/sâmbătă, plus verificare de rezervă; poate fi lansat manual cu un rând verificat. Nu stochează arhiva integrală pe disc. Poate necesita permisiunea Actions de scriere; GitHub poate întârzia sarcinile programate. Istoricul commiturilor Git poate conserva versiunile vechi ale CSV; ele nu intră în calcul.

## Configurații înghețate

| Model | Ferestre | Combinații | Candidați | Max. comune |
|---|---|---|---|---|
| NP-01 | 25 | 10 | 2500 | 3 |
| NP-02 | 33 | 10 | 2500 | 3 |
| NP-03 | 25,33 | 10 | 2500 | 3 |
| NP-04 | 25,33,50 | 10 | 2500 | 3 |

Punctajul este NP-RANK-05: +0.22/+0.08/-0.12 pentru mișcare imediată, +0.18/+0.12/-0.10 pentru traiectorie 5, +0.17/-0.08 consens, +0.06 persistență fierbinte, +0.08 stabilitate în zonă, +0.10 ascensiune rece. Ranguri medii la egalitate și departajare numerică pentru zone; 16 fierbinți, 17 calde, 16 reci. Fereastra de 50 este trunchiată pentru stările anterioare, fără acces la extrageri din afara bazei. Punctajul combinației = media punctajelor individuale; fără familii, perechi sau triplete. LCG și Fisher-Yates parțial reproduc metoda de eșantionare a cercetării; seed fix derivat din data țintă, comun modelelor pentru comparație, nu identic cu semințele retrospective. Fiecare preset este implicit; orice modificare este o variantă distinctă, cu identificator stabil și configurație salvată. Restabilirea presetului nu șterge rapoartele.

## Flux de validare

1. Actualizează baza înainte de generare. Ținta este următoarea miercuri/sâmbătă după ultima dată. Ora de blocare conservatoare este 17:00 Europe/Berlin în ziua țintă (decizie metodologică, nu oră oficială de închidere). Dacă baza este întârziată, aplicația refuză generarea retrospectivă.
2. Alege modelul sau generează pentru toate 4, virtual. Pronosticul este salvat înaintea extragerii, cu seed, hash al bazei, data țintă, configurația, analiza și controlul aleatoriu. Nu se regenerează aceeași configurație pentru aceeași dată; variantele modificate sunt separate.
3. Importă rezultatul. Se verifică exclusiv pronosticul cu aceeași dată; nu se compară cu o extragere ulterioară. Se salvează histograma exactă 0–6 și numerele potrivite. Dacă o extragere lipsește, raportul rămâne neverificat; nu este inventat un rezultat.
4. Statistici: număr de runde, combinații, 0–6 potriviri, runde cu minimum 3, potriviri ≥3 la 1000, control aleatoriu cu aceeași mărime și limită de suprapunere. Variațiile în numărul pronosticurilor sunt raportate separat.
5. Meniul Frecvențe arată 49 de numere, grupate în culori, rang, frecvențele ferestrelor, F50, Δ1, Δ5 și punctaj. Rapoartele salvează fotografia fiecărei analize la data generării. Backup JSON combină datele V6; nu șterge datele V5 din telefon și nu le folosește.

## Teste

`kotlinc app/src/main/java/com/neuroprobability/RankEngine.kt tests/RankSmoke.kt -d /tmp/neuro-tests.jar`

`kotlin -classpath /tmp/neuro-tests.jar com.neuroprobability.RankSmokeKt`

`python3 tests/test_rolling_csv.py`

Testele locale au trecut pentru cele patru modele, reproducibilitate, unicitate, frecvențe, suprapunere, limita exactă de 50, înlocuirea celui mai vechi rând, refuzul conflictelor și histograme. Android SDK/Gradle nu sunt disponibile în mediul de pregătire: compilarea completă, permisiunile și testul UI pe telefon rămân de verificat prin Actions. Codul semnat nu a fost construit local. Pachetul nu conține APK și nu modifică GitHub automat până la instalarea workflow-ului.
