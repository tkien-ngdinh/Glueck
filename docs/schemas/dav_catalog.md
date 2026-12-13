# DAV catalog snapshot — Issue #31 / C03

- **Owner:** G2 Medication. This is a separate immutable SQLite lookup database, not T03's Room outbox or a patient medication record.
- **Schema version:** `1`; **FTS:** SQLite FTS5 only. No FTS4/LIKE fallback.
- **Snapshot:** 55,030 unique DAV `source_id` values from `thuoc_dav.jsonl`, collected 2026-11-27. Input SHA-256: `714c589d5f332cf7fefef9a3cdc95798d6191a87ab709d19db1da774a0e17e19`.
- **Generated output:** `../raw-datasets/GlueckFamily_DAV_Catalog/generated/dav_catalog.sqlite` and `.sqlite.sha256`, outside Git. The builder creates the `generated` directory. The source package's `data/thuoc_dav.sqlite` uses FTS4. Build from `data/thuoc_dav.jsonl` and keep the source package and generated pair outside Git.

## Tables and source mapping

`medicines.source_id INTEGER PRIMARY KEY` is the stable source identity; duplicate names or ingredients are separate rows. The other columns are copied unchanged from JSONL: `medicine_name TEXT NOT NULL`, `normalized_name TEXT NOT NULL`, `registration_number TEXT NOT NULL`, `active_ingredient_text TEXT NULL`, `strength_text TEXT NULL`, `dosage_form TEXT NULL`, `manufacturer_name TEXT NULL`, `source_url TEXT NOT NULL`, `retrieved_at_utc TEXT NOT NULL`. The four nullable columns retain source `null`; empty strings also remain empty. The builder checks every required input field and rejects malformed JSON, IDs, types, missing values in non-null fields, duplicate IDs, the wrong input SHA or row count. `retrieved_at_utc` is per-row source provenance, not a claim that registration remains valid.

`medicines_fts` is a real FTS5 contentless table, with `rowid = source_id` and five indexed columns: normalized name, ingredient, strength, form and manufacturer. Its `unicode61 remove_diacritics 2` tokenizer and the builder's NFKC/NFKD, case-fold and Vietnamese `đ` normalization affect only the search index. Empty string substitutes for `null` **in the index only**. No source column is overwritten, and no dose, strength, dosage form or circulation status is inferred. `catalog_metadata(key,value)` stores schema/FTS versions, input SHA, row/unique-ID counts, first/last retrieved UTC and null counts.

The DAO converts a user query to at most eight distinct literal Unicode tokens, then binds a quoted-token `AND` expression as one `MATCH ?` parameter. Every supplied token must match at least one of the five indexed attributes; punctuation and FTS operators entered by the user cannot become query syntax. `AND` also avoids ranking the very large union produced by broad `OR` terms. Empty/punctuation-only input returns an empty list without opening the DB. Search joins FTS `rowid` to `medicines.source_id`, sorts by `bm25(medicines_fts, 8, 4, 3, 2, 1)` ascending and `source_id` ascending, and returns at most five rows. Weights prioritize name, ingredient, strength, form, then manufacturer. Scores are relative FTS ranks, not clinical confidence. The repository dispatches both search and ID lookup to `Dispatchers.IO`. DTOs include all original fields, nullable values, source URL and retrieved timestamp. ID lookup returns `null` when absent.

## Build, checksum and Android supply

Run from the repo root in PowerShell with the source package beside the repo.

```powershell
$dav = '../raw-datasets/GlueckFamily_DAV_Catalog'
$catalog = "$dav/generated/dav_catalog.sqlite"
python -B scripts/build_dav_catalog.py --input "$dav/data/thuoc_dav.jsonl" --output $catalog
Get-FileHash -Algorithm SHA256 $catalog
```

`python -B scripts/build_dav_catalog.py --help` documents optional snapshot overrides for **test fixtures**; production defaults require the exact 55,030-row source SHA above. The builder streams JSONL, writes to a temporary DB in the output directory, uses DELETE journaling, commits and closes the connection, hashes the stable file, atomically replaces the output, then writes the checksum sidecar. On input failure, the published output is untouched. For this build the output SHA-256 is `2f68deece7b910b95f970b9a19276e5bf56c0cf0b146bb1c5a1667f52226890c` (35,139,584 bytes). Rebuilds should be checked against the sidecar; different SQLite engine builds may produce different bytes, so inspect schema/data and record the resulting hash rather than assuming cross-engine byte identity.

The debug app reads the external pair from `filesDir/dav_catalog.sqlite` and `filesDir/dav_catalog.sqlite.sha256`. S03 prepares the catalog on IO and enables lookup after SHA-256 and schema/FTS verification. Other DAO callers verify on first use. Replace the read-only catalog only while the app is stopped. The DAO opens the catalog read-only with AndroidX `BundledSQLiteDriver` from `androidx.sqlite:sqlite-bundled:2.5.2`. This dependency supplies its own SQLite engine, separate from the app's Room `glueck.db` and Android's platform SQLite.

The `app/build.gradle.kts` change adds that runtime dependency. The final review configuration uses the same build toolchain as `main`, AGP 9.4.1 and KSP 2.2.10-2.0.2. [AndroidX SQLite release notes](https://developer.android.com/jetpack/androidx/releases/sqlite)

Use an API 24 or API 37 device or AVD, an `adb` on the PATH and the generated pair above. Replace the serial with the entry for the intended test device.

```powershell
.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest
adb devices -l
$serial = 'emulator-5554'
adb -s $serial shell getprop ro.build.version.sdk
adb -s $serial install -r app/build/outputs/apk/debug/app-debug.apk
adb -s $serial install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
python -B scripts/provision_dav_catalog.py --serial $serial $catalog
adb -s $serial shell am instrument -w -e davSnapshot true -e class com.glueck.app.features.g2_medication.data.DavCatalogInstrumentedTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
adb -s $serial shell am instrument -w -e davSnapshot true -e class com.glueck.app.features.g2_medication.ui.DavS03InstrumentedTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
adb -s $serial shell am instrument -w -e davRetry true -e class com.glueck.app.features.g2_medication.ui.DavS03RetryInstrumentedTest com.glueck.app.test/androidx.test.runner.AndroidJUnitRunner
adb -s $serial logcat -d -s DavCatalogTest:I DavS03Test:I '*:S'
```

Pass `--adb <path-to-adb>` to the provisioner if needed. It verifies the SHA-256 on the host, stops the debug app, transfers both files into its private files directory via `run-as` and verifies the transferred DB before moving the pair into place. Run instrumentation after provisioning finishes. For #56, use API 37 and require `OK (4 tests)` for `DavCatalogInstrumentedTest` and `OK (1 test)` for `DavS03InstrumentedTest`. The DAO suite checks the two 55,030-row counts, known top hits, source-ID lookup, missing/corrupt source handling and IO dispatch. Its timing output separates verification, a fresh DAO's first lookup with and without prior verification, and warm DAO/repository lookups. The S03 test measures text entry through rendered results, including the debounce, and selects a real candidate. Without `-e davSnapshot true` these cases are skipped. Run the separate `davRetry` test in its own instrumentation process on a test device. It temporarily withholds the provisioned DB, checks the in-app source error and manual entry, restores the DB, and requires a real S03 result after Retry. Require `OK (1 test)`. The catalog and sidecar stay outside both APKs. Production distribution and updates are outside Issue #31.

## Verification and limits

`test_build_dav_catalog.py` exercises the builder with synthetic rows. `test_dav_snapshot.py` compares all 55,030 rows and original fields against the real JSONL, checks null and empty fields, SQLite integrity, SHA-256 and FTS5, and verifies the top source IDs `65588`, `23235` and `1` for the first three queries below.

The repository's Android CI runs Gradle JVM unit tests, lint and debug build. The external snapshot and Android instrumentation are separate checks. To run the Python suites with full data, supply the exact external source and generated pair.

```powershell
$env:DAV_JSONL = (Resolve-Path "$dav/data/thuoc_dav.jsonl").Path
$env:DAV_CATALOG_DB = (Resolve-Path $catalog).Path
$env:DAV_CATALOG_SHA256 = (Resolve-Path "$catalog.sha256").Path
python -B -m unittest discover -s app/src/test/python -v
```

With no external inputs, only the five synthetic tests run and the real snapshot suite reports a skip. A full-data CI job would need these three files as external inputs and must require the three snapshot tests to run. Tests use a fixed snapshot and make no requests to DAV.

### Final review run on 2026-12-03

| Check | Result |
| --- | --- |
| Python builder and full snapshot | **PASS**, 5 synthetic and 3 snapshot tests. Python 3.15.2 and SQLite 3.53.4 on Windows. Python-only p95 peaked at 49.249 ms. |
| Gradle JDK 21, Windows | **PASS**, `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest --offline --no-daemon --rerun-tasks --no-build-cache`. All 48 JVM tests passed, including both DAV query tests and the T01/T02a suites. Lint recorded 6 warnings and zero errors. |
| API 37 debug app and DAO | **PASS**, 2 instrumentation tests on AVD `Medium_Phone`, Google `sdk_gphone16k_x86_64`, x86_64, build `CP41.260831.015/16516427`. Bundled SQLite reported 3.46.0 and FTS5 enabled. |
| API 24 debug app and DAO | **NOT RUN**, no API 24 AVD image or attached API 24 device. |
| GitHub Actions | **NOT RUN** for these local changes. |

Before instrumentation, the installed APK SHA-256 values matched this Gradle run.

- `app-debug.apk` — `67ba17fd6768a877062281743feae8ef15fc78a1b182572ed6cdda90235503d3`
- `app-debug-androidTest.apk` — `100b95a22907dc011ab3d0edb15b3a9c7da294efe3caab78dab0f59be91294a7`

The API 37 test measured each query after 30 warm-ups, with 100 timed calls per query, using the catalog SHA-256 above. The timed call includes opening a read-only connection, executing the search and mapping results. The first-call measurement uses a fresh DAO and includes its checksum and schema checks. The emulator and OS page cache were already running.

| Search input | First DAO call ms | Warm median ms | Warm p95 ms | Warm max ms |
| --- | ---: | ---: | ---: | ---: |
| `cephalothin 2000mg` | 66.024 | 1.985 | 3.144 | 4.318 |
| `cefixime 200mg` | 51.260 | 2.020 | 3.096 | 5.245 |
| `chymotrypsin 5000iu` | 36.166 | 1.422 | 2.193 | 2.815 |
| `thuoc a` | 45.550 | 1.975 | 6.645 | 10.462 |
| `200mg` | 40.442 | 7.144 | 8.519 | 19.527 |

All five API 37 warm p95 measurements passed the 50 ms threshold. The first DAO call exceeded 50 ms for two queries.


### Issue #56 integration and acceptance

S03 injects `DavCatalogRepository`, prepares the external pair on `Dispatchers.IO` before enabling lookup, and uses `searchTopFive` with 200 ms debounce and latest-query-wins cancellation. Source failures show Error/Retry while manual entry remains available. Original source IDs, nulls, empty strings and provenance are retained. Catalog selection and receipt drafts do not create doses or schedules.

The query ranks and limits FTS candidates before materializing original fields. Read-only connections use `immutable=1` and a 64 MiB mmap limit. SHA-256 remains mandatory before first use. Replace the immutable pair with the app stopped.

The reviewer-facing [Issue #56 acceptance report](../qa/issue56_acceptance.md) records the step-8 run on **emulator-5580, API 37, Glueck56Acceptance**, with committed, selected demo evidence. Its highest p95 values are **36.015 ms warm DAO**, **85.474 ms first lookup including checksum**, and **681.668 ms UI including debounce**. Prepared/warm query p95 is below 50 ms. Cold including verification and UI do not meet 50 ms. The reviewer must confirm which measurement the acceptance threshold covers.

Earlier development logs/measurements on **Medium_Phone/emulator-5554** are a separate run, retained locally, and are not evidence for the step-8 figures. The historical Issue #31 section above is also not #56 acceptance. GitHub Actions was **NOT RUN at local acceptance**; use the PR Checks at its current head SHA for subsequent CI results. No full performance PASS is claimed.

The source metadata says DAV data includes original registrations and may omit later corrections or withdrawals. A catalog match is a suggestion for human review, not proof of current authorization or medication instructions. OCR, UI and #37 are outside this schema.

### PR #86 review hardening

The [review response and fresh API37 measurements](../qa/issue56_review.md) supersede step-8 figures for the revised APK. The provisioner now creates files/.dav_provisioning before stopping readers, checks pid termination before transfer and before publishing the pair, and removes the guard only after success. DAO preparation checks this guard even after checksum verification was cached. Interrupted provisioning keeps the guard and fails closed; stop the app, verify no process remains, inspect the pair/incoming files, then explicitly remove the guard to reprovision. Do not bypass the guard in the app. Native tests include whitespace/Unicode paths; Windows/JVM BundledSQLite has not been run.
