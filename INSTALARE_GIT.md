# Înlocuire V5.3 → V6.0 (repository existent)

**Nu șterge repository-ul, branch-ul main, istoricul Git sau secretele de semnare.** Salvează/exportă orice raport V5 dorit înainte de upgrade. V6 nu accesează datele V5 și nu le șterge automat.

## 1. Șterge din working tree (toate fișierele din aceste directoare)

- `app/src/main/java/` — toate clasele vechi (incl. AdaptivePopulation, Engine, Lab, NeuralEvolution, StatisticalEdition etc.). Directorul va fi recreat de pachet.
- `app/src/main/physical/` — MainActivity vechi, PhysicalEngine, ResearchLab, .gitkeep.
- `app/src/main/physicalAssets/` — CSV vechi cu 404 extrageri și .gitkeep.
- `tests/` — toate testele vechi; pachetul aduce două teste noi.

Nu șterge `app` în întregime dacă faci modificările manual. Înlocuiește `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `.github/workflows/android.yml`, `.github/workflows/android-signed.yml`, `README.md` și `.gitignore` cu versiunile din pachet. `build.gradle.kts` și `settings.gradle.kts` de la rădăcină sunt identice cu cele existente și pot fi păstrate sau copiate din pachet.

## 2. Copiază toate fișierele din interiorul folderului NeuroProbability_V6 în rădăcina repository-ului

Inclusiv directorul ascuns `.github`! Nu pune folderul NeuroProbability_V6 ca subfolder în repository. Asigură-te că în rădăcină vezi `app`, `tests`, `.github`, `scripts`, `research`, `build.gradle.kts`, `settings.gradle.kts` și README.

Noi fișiere principale:
- `app/src/main/java/com/neuroprobability/RankEngine.kt`
- `app/src/main/java/com/neuroprobability/ResearchStore.kt`
- `app/src/main/java/com/neuroprobability/MainActivity.kt`
- `app/src/main/java/com/neuroprobability/SyncJob.kt`
- `app/src/main/assets/modern_ordered.csv` (51 linii, antet + 50)
- `tests/RankSmoke.kt`, `tests/test_rolling_csv.py`
- `scripts/update_csv.py`
- `.github/workflows/update-csv.yml`
- `research/` (fișe ale experimentelor reproductibile anterioare, nu arhivă de extrageri)

Ideal, folosește GitHub Desktop: clonează/deschide repository-ul existent → șterge cele patru directoare indicate → copiază conținutul ZIP → verifică lista de modificări → commit unic „NeuroProbability V6 statistical research” → Push origin. Dacă folosești interfața GitHub web, poți face modificările într-un branch separat și apoi merge în main, evitând compilări intermediare cu fișiere lipsă.

## 3. Compilare și semnare

1. În GitHub → Actions → Android debug, verifică rularea verde. Testele Kotlin și build Android rulează în workflow. 
2. Actions → Android signed release → Run workflow (main).
3. Descarcă artifact `NeuroProbability-signed-release` și extrage APK-ul. Workflow-ul folosește exact secretele și variabila de certificat existente. Nu le modifica. Instalează APK-ul release semnat peste versiunea 5.3. Identitatea aplicației rămâne `com.neuroprobability`; Android permite actualizarea dacă certificatul coincide. Nu dezinstala înainte de test.
4. Dacă build-ul nu este verde, nu șterge alte fișiere și nu instala debug peste release. Consultă logul erorii.

## 4. CSV automat și manual

GitHub → Actions → `Update rolling 50 draws` → Run workflow. Lasă câmpul `manual_draw` gol pentru import online sau introdu data, șase numere și Superzahl verificate, separate prin virgule. Sursa online poate avea întârzieri. Workflow-ul scrie numai CSV-ul nou cu 50 rânduri active; trebuie să poată face push cu GITHUB_TOKEN (Settings → Actions → General → Workflow permissions, dacă politica repo permite). Configurația programată intră în vigoare pe main. Nu expune token GitHub în APK.

Pe telefon: actualizarea online/manuală menține fișierul local la 50; o extragere introdusă numai pe telefon nu este publicată automat pe GitHub. Pentru sincronizarea repo, folosește același rând verificat în workflow. Datele locale mai noi nu sunt suprascrise de un CSV GitHub întârziat.

**Limită de verificare:** motorul pur Kotlin și actualizatorul CSV au fost testate local. Build-ul Android și semnarea nu au fost executate în mediul de pregătire; trebuie validate prin Actions și pe telefon.
