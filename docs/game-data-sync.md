# Regional BCData snapshots

Snapshot checked on 2026-12-24 against BCSFE-Python `dedcc8c` and BCData
`e7e23f5`. Upstream source checkouts and caches stay outside this repository.

| Region | Game client | Save version | Data snapshot | unitbuy cat records | Known rank gifts |
| --- | --- | --- | --- | --- | --- |
| JP | 16.1.1 | 16.1.1 | 16.1.1 | 892 | 355 |
| EN | 16.0.1 | 16.0.0 | 16.0.0 | 888 | 352 |
| TW | 16.0.1 | 16.0.0 | 16.0.0 | 888 | 352 |
| KR | 16.0.1 | 16.0.0 | 16.0.0 | 888 | 352 |

Source: <https://git.battlecatsmodding.org/fieryhenry/BCData>.
Client versions were checked against Google Play and the APKPure version
index used by `apkdown`. `tools/game_data_sources.json` records the APK and
BCData sources. `tools/game_data_manifest.json` records the versions
and SHA-256 of every rule input. These hashes identify public game tables, never
player accounts or save files.

`tools/sync_game_data.py` emits compact Java tables for unitbuy, picture-book
availability/forms, drop slots, unit limits, rank gifts, talents, mission targets,
map crowns, scheme items, and Talent Orb grades/effects/attributes. Identical regional tables are deduplicated. Names
are regenerated independently into both Android locales. Historical 15.5/15.6
rules remain intact and are selected for saves of those versions. The previous
JP 15.7.4 snapshot is also retained: JP saves through 15.7.4 use its 882-cat and
349-reward tables. JP saves from 16.0.0 through 16.0.3 use the 16.0.4 snapshot
with 888 cats and 352 rewards. JP 16.1.0 and 16.1.1 use the 892-cat, 355-reward snapshot.
EN, KR and TW retain separate 15.7.1 snapshots for older saves and use their
regional 16.0.0 snapshots for 16.0 saves. The three 16.0.1 clients all write
header and terminal marker `160000` with the same trailer layout. Transfers
use client version `160001`. The 16.0.1 asset bundles include updated data
packs. Until a public 16.0.1 BCData snapshot is available, the editor uses
the 16.0.0 tables for these clients.

The shared 15.5 serialization layout is also supported for intermediate patch
versions, bounded by each region's latest snapshot above. As in upstream
`GameDataGetter.get_version`, a missing exact patch uses the next available
regional BCData snapshot. The original 15.5.0/15.6.0 rule tables remain selected
for those exact versions; intermediate patches use the bundled newer snapshot.
Importing or editing does not rewrite the save version. The conversion menu
includes JP 15.7.1 through 15.7.4 and 16.0.0 through 16.0.3, JP 16.1.0 and 16.1.1, and regional 15.6.1 and 15.5.1, with checksum and layout checks
retained. Future regional versions above the verified ceiling remain unsupported.

## Updating

1. Check upstream format changes before certifying any new revision. Compare
   `/tmp/BCSFE-Python/src/bcsfe/core/io/save.py`, not just the version number.
2. Download the official regional archives named in BCData metadata, extracting
   them safely to `~/.local/share/bcsfe/game_data/REGION/VERSION`.
3. Update `VERSIONS` in `tools/sync_game_data.py`, then run:

   ```sh
   python3 tools/sync_game_data.py
   python3 tools/generate_cat_names.py ~/.local/share/bcsfe/game_data
   python3 tools/generate_editor_catalog.py
   ./gradlew test assembleDebug
   python3 tools/verify_latest_game_data.py
   python3 tools/verify_item_records.py
   ```

4. Check the diff, supported-version notices in both locales, and emulator flows.
   The generator does not automatically certify unknown future save formats.

The verifier needs Python dependencies from the upstream project, the external
checkout at `/tmp/BCSFE-Python`, a JDK, and the BCData cache. It compares the Android
factory and representative edits byte for byte against the upstream serializer,
then compares all regional rule rows against the upstream readers. It uses only
bundled scrubbed templates and local game data, without account/transfer calls.
Ticket checks also use upstream-generated variable dialogue lists and MySale
dictionaries, including all four variable-integer widths. Normal/rare ticket
offsets follow the serialized prefix rather than searching for a nearby
cat-count integer. Platinum shards follow the validated account suffix rather
than the first 100600 marker, which can instead be an EN region record. Checks
cover normal, rare, platinum and legend tickets plus platinum shards; only the
requested ticket bytes may change.

## Account preparation choices

Upload, root import and root-write confirmation dialogs each offer a
replacement-account checkbox, enabled by default whenever the dialog opens.
Clearing it uses the existing account for upload, opens the original account's
copy on root import, or writes the original save for root loading.
An unchecked upload never falls back to creating a replacement account on
failure. The checkbox is a native control outside the advertisement WebView.

## New-save creation

The bundled scrubbed 15.5 templates remain immutable regression fixtures.
`SaveDocument.fromNewSaveTemplate` works on a copy, converts to the regional latest
version, and expands all nine per-cat serialized lists using upstream
`Cat.init` defaults. Existing template cat states and unknown bytes are preserved;
new cats start locked at level 1. The existing rank reward capacity is retained
or expanded as necessary. Native records after marker `150300` are generated
for the target version as well; Python upstream treats this area as opaque, so
serializer agreement alone cannot validate a new save. Account creation runs only after this structural
upgrade succeeds and uses the same regional version in its requests.

Normal import does not invoke the factory or resize/relabel an existing save.
The format core stays independent of Android UI classes.

The 1.4.3 investigation corrected incomplete trailers in earlier generated saves.
See [the native loading investigation](new-save-crash-2026-11.md) for the
version-specific fixtures and explicit repair behavior, and
[the emulator CLI](battlecats-cli.md) for reproducible game loading checks.
Future format updates must include native loading, beyond upstream comparisons.

## JP 16.1.1 update (1.5.7)

The 1601010 APK changes only `DataLocal/GatyaDataSetR1.csv` among the
extracted files. Editor rule tables match 16.1.0. The native save uses header
`160101` and retains the `160003` terminal record. Both 16.1 versions
serialize a four-byte field before marker `90100`. The factory and version
converter initialize it to the game's default of `-1` on upgrade from older layouts and preserve
it on conversion within 16.1. Upgrading a 16.1.0 save written by BCSFE 1.5.6
also fills in the field if the earlier layout is present.

## JP 16.1.0 update (1.5.6)

The 1601000 APK was extracted using the BCData workflow. The native game
writes header `160100` and retains the `160003` terminal record, so the
factory and converter reuse the verified 16.0.3 trailer structure. Transfer
requests use the 16.1.0 client version for reception and current JP saves.

## JP 16.0.4 update (1.5.5)

The 1600040 APK was extracted using the BCData workflow. Both DataLocal and
resLocal match JP 16.0.3 byte for byte. The native game writes header and
terminal marker `160003`. Transfers advertise client version `160004` for
reception and for current JP saves. The factory and converter use native
save version `160003`.

## TW 16.0.0 update on 2026-12-08 (1.5.4)

BCData had no TW 16.0.0 snapshot when checked. The 1600000 APK was obtained
through the apkdown provider API, merged with the BCData APKEditor, and extracted
with tbctk-asset. Factory saves and the version converter use the native
`160000` header. Transfers use 16.0.0 for reception and for 16.0.0 uploads.
The game writes a TW-specific tail. The factory builds that tail, and upgrades
from recognized 15.7 records append the 16.0 block while keeping the existing
records intact. See the [native trailer fixtures](../app/src/test/resources/native_tails/README.md).

## TW 15.7.1 update on 2026-11-28 (1.5.2)

Upstream BCData and Python parser revisions are unchanged. The official
TW 15.7.1 archive (1507010) was downloaded with apkdown, merged using BCData's
APKEditor and extracted with tbctk-asset. Both DataLocal (8,959 files) and
resLocal (1,131 files) match TW 15.7.0 byte for byte. Source archive digest,
tool revisions and extraction provenance are recorded in game_data_sources.json.
The supported ceiling, new-save factory, transfer requests and version conversion
support TW 15.7.1; its native save format remains 15.7.0 (150700), so the
factory and conversion menu use 150700 while network client metadata uses 150701.
A native test rejected a 150701 header with an update dialog even in 15.7.1.
JP remains 16.0.3 and EN/KR remain 15.7.0.

See [the consumable corruption investigation](consumable-layout-2026-11.md)
for the independently reproduced Catfruit offset bug and bounded-write tests.

## JP 16.0.3 update on 2026-11-13 (1.5.1)

Upstream BCData metadata and BCSFE-Python's save parser still have no newer
revision. JP 16.0.3 (APK version code 1600030) was therefore downloaded and
extracted using the same BCData APKEditor/tbctk workflow. Both DataLocal and
resLocal are byte-identical to the previously verified JP 16.0.1 packs: 888 cats,
352 rank gifts, and the existing names, talents, medals, maps and 310 orb rules
remain applicable. Archive provenance is recorded in game_data_sources.json.
EN/TW/KR remain at 15.7.0.

Native code does change the save format: after marker 160000, 16.0.3 serializes
two short-counted int lists and marker 160003. New saves now include their empty
defaults; conversion from a verified 16.0.0–16.0.2 trailer appends exactly eight
bytes. Existing 16.0.3 lists, including populated lists, are preserved through
editing and downgrade/re-upgrade. An upgrade with an unknown or malformed
native trailer is rejected before any mutation. Python's remaining_data is
opaque, so the new fixture is independently based on the native writer (see
native_tails/README.md), rather than inferring the format from Python agreement.

Debug and Release builds, including release lint checks, pass. Each JVM variant
has 126 passing tests and 97 skipped cases for unavailable historical fixtures,
with no failures. The independent tools pass 20,406 upstream/data comparisons
and 88 item-record comparisons. English/Simplified Chinese debug UI checks
cover JP 16.0.3 import, Cat Food edits, 16.0.3 → 16.0.1 → 16.0.3 conversion,
and system-picker export/reimport; full exported bytes match expected saves.
The JP 16.0.3 game also rewrites the new record with both empty lists intact.
A fresh QA account was created from the completed factory save, uploaded and
received through the native game's transfer form. Starting the received save
reaches the cat base with battle controls and its welcome message; the game
writes both new lists and marker 160003 normally. This uses a separate QA game
package, without replacing the original installed game or any player's save.
The game-written save imports losslessly into the Android core; seven item
values match the Python reader. The optimized Release APK also passes English
upgrade of a 16.0 trailer (ending at 160000), Cat Food editing and
system-picker export with exact expected bytes, plus Simplified Chinese
16.0.3 import/support-notice/export checks. The package retains the previous
signing certificate and installs over the debug build.

## Verification on 2026-11-11 (1.4.2)

JP 16.0.1 was downloaded from the APKPure version API used by `apkdown`, merged
with BCData's APKEditor, and decrypted with `tbctk-asset` at `c21e94c`. A small
standalone Rust wrapper calls the same `BCApk::new`, `GamePacks::from_pkg`, and
`extract_some` APIs as `tbctk-cli extract pkg`, selecting `DataLocal` and
`resLocal`; the CLI itself references unavailable developer-local Lua paths.
The archive hash and tool revisions are recorded in `tools/game_data_sources.json`.
Upstream `save.py` is unchanged from the previously verified revision and adds
no 16.0 serialization gate. New-save creation, conversions, intermediate-patch
editing and all current regional rules pass 20,398 upstream comparisons.

`./gradlew test assembleDebug` passes: 102 tests pass per build variant, with
97 historical tests skipped because their external fixtures are absent.
The item-record verifier adds 88 independent byte comparisons across four
regions, including 100 KB dictionaries, decoy version integers, all 62 S-grade
orbs, all 310 orbs, Leadership, all six endless items, reception token updates,
and Behemoth Culling edits. Every untouched culling stage is checked against
the upstream parser. Mock-server tests additionally cover replacement-account
creation followed by upload and reception without losing those edits/progress.
The additional Aku checks include nonempty adjacent dictionaries, progress,
single-stage and chapter edits. Aku layout lookup validates the complete
100700/100900/101000 record chain and caches the parsed dimensions; any save
splice invalidates that cache. Batch writes resolve it once, eliminating the
per-stage recursive offset scans that froze the editor. On the same desktop
JP fixture, a 49-stage update dropped from about 5.8 seconds to 2.3 milliseconds.

The orb parser now walks the native 90500/90700/90800 record boundaries rather
than searching for a plausible header in preceding data. Leadership requires
the complete 80000/80200/80300 record. Endless items follow the validated
refresh-token/date record; Behemoth Culling validates its dictionary, table and
110500/110600 continuation. Missing or ambiguous records reject edits before
writing. Batch orb actions use one resize and retain unknown orb IDs and the
following dictionaries.

English UI QA on emulator-5554 and Simplified Chinese QA on emulator-5556
imported JP 16.0.1, set all S orbs to one, opened the individual-orb editor and
exported through the system document picker. Both exports contain all 62 S
orbs and match each other and the upstream serializer byte for byte. The
Chinese export was reimported through the system document picker. The final
Chinese batch dialog displays “S级本能玉” rather than the internal grade number.
The Chinese UI also set Leadership to 117 and all six endless items to 90
minutes; the exported fields and complete bytes matched the upstream serializer
and retained the S orbs and culling records.
Aku Realm UI QA on emulator-5556 opened the editor and applied 49 clears at
count seven in Chinese, then ten clears at count one in English. Both exports
matched the upstream serializer byte for byte, with no ANR during either edit.
These are offline/template and mock-server checks; the reported reset after
reception has not been reproduced with a real affected account on game servers.

The process-start coffee notice was checked in English and Simplified Chinese:
the link opens the browser, dismissal survives navigation and locale recreation,
and a fresh process displays it again. System document export/import and a second
export preserve the working save byte for byte with the notice present.

## Verification on 2026-11-08

`./gradlew test assembleDebug` succeeds. Each JVM build variant runs 91 tests
successfully and skips 97 historical tests whose external save fixtures are
absent. The offline verifier passes 20,336 comparisons against the upstream
readers/serializer, including ticket reads and edits in variable-prefix saves,
intermediate-patch imports and edits, and the expanded conversion targets.

On emulator-5554, TW and JP new saves were created and exported, the JP export
was reimported, and the latest JP cat (ID 881) was visible in the editor. The
replacement controls were checked in English and Simplified Chinese. Root
confirmation dialogs were opened through temporary test instrumentation because
this emulator's su rejects the app UID; actual root file I/O is not claimed as
an emulator test. The unchecked preparation/write branches are covered by JVM
tests, with no account requests and unchanged source bytes.
The final APK also imported the upstream-generated EN variable-prefix fixture:
its UI shows normal/rare/platinum/legend ticket values 111/22/3/4 and platinum
shards 5, matching the upstream values exactly. The temporary instrumentation
APK was uninstalled after the confirmation checks.

Intermediate-patch QA on emulator-5554 converted JP 15.7.2 to 15.7.1 in
English and exported through the system document picker. That export matched
the offline expected save byte for byte. In Simplified Chinese, the export
was imported through the document picker, converted to 15.7.0, and its ticket
editor opened with the expected values before converting back to 15.7.2.
JVM tests also cover intermediate-patch root loading with both replacement
account choices and both explicit and auto-detected JP regions.

## Medal and stage display catalog

`tools/generate_editor_catalog.py` reads `medalname.tsv`, `Map_Name.csv` and
regional `StageName*.csv` from the same pinned caches. It generates
`res/values/editor_catalog.xml`; the source game region determines names,
independently of the app language. `tools/editor_catalog_manifest.json` records
versions and hashes of these public inputs. All 127 medal IDs include names and
requirements. Blank and unknown stage names fall back to the serialized ID.
Story labels use upstream's stage-ID order (reverse 0–45, preserve 46–47).
No game backgrounds or interactive battle simulation are included.

Bulk forced True/Fourth Form actions now skip cats hidden by picture-book
availability and cats without the requested form. Upstream's raw force mode can
produce fallback cat appearances when a form does not exist; those two force
actions intentionally differ and are covered by `BulkProgressEditTest` instead
of the historical upstream byte fixtures. Existing hidden-cat data is preserved.
Individual form editing remains available. Bulk User Rank reward marking only
updates known eligible claim flags and does not add inventory items.
