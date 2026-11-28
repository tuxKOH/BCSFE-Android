# Ticket and account-record parsing investigation (2026-11-16)

The supplied diagnostic bundle contains a valid TW 15.7.0 save and seven other
session snapshots. Upstream parses and round-trips them without changing bytes.
The player's save and credentials stay outside this repository.

## Platinum tickets

`gamatotoSkinOffset` previously assumed an empty ItemPack purchases dictionary:
two markers `54` were expected eight bytes apart. The diagnostic save instead
contains 13 pack groups, with one or two string-keyed purchase flags per group.
The correct layout is `[54][group count][pack ID][purchase count][string, bool]…
[54][Gamatoto skin][platinum tickets]`. The parser now walks both nested counts
and each length-prefixed string, checks bounds and purchase booleans, and
requires the second marker before returning the field. Unknown IDs, keys and
purchase state are retained. Malformed lengths reject writes.

## Refresh token and legend tickets

The upload diagnostic was subsequently supplied. Its TW 15.7.0 save contains
19 lineup names; the first has 13,852 bytes of opaque binary data, including a
second 90900/91000/account/item marker chain. Both token candidates pass the
short and complete suffix checks. Selecting the first or last candidate without
understanding string boundaries would risk changing the wrong account bytes.

The locator now walks each validated 90900 lineup-name record, respecting its
length-prefixed native byte strings, and excludes token candidates contained
inside those strings. Binary names are retained verbatim, including embedded
account-like data. Legend-ticket lookup uses the same outer name boundaries.
Two different candidate account records outside such bounded fields still
reject writes. A complete synthetic embedded record in an opaque name is a
regression fixture for all four regions; no player save is checked in.

A separate valid fixture, `uiil1 = [(1, 91000), (2, 0)]`, also reproduces the
original 1.5.1 ambiguity by resolving the same token twice. Identical offsets
are deduplicated; the full 100300/100400/100600 item/capsule/shard chain rejects
short false records. Legend tickets resolve from the preceding 90900 names
rather than the first 91000 found backwards in a list. Names use native byte
lengths, retaining upstream's legacy UTF-8 character-count fallback only when
the byte-counted record cannot reach a valid account boundary.

Unmodified Python upstream cannot decode the diagnostic's binary name as UTF-8.
For an independent comparison, only its lineup-name reader/writer was adapted
to retain the original name bytes. With that adaptation, all three snapshots
in the upload diagnostic round-trip exactly, and token/ticket edits match Java
byte for byte. A local mock server completes replacement-account creation and
upload on the actual save; its output exactly matches the adapted upstream
serializer and the source stays unchanged. No game-server request is made for
this player's account.

## Verification

- `./gradlew test assembleDebug assembleRelease` passes, including release lint.
  Each JVM variant has 130 passing tests, 97 missing-fixture skips, no failures.
- 20,406 independent upstream/data comparisons and 96 item-record comparisons
  pass across all four regions, including populated purchases and a 100 KB
  later dictionary. Unicode lineup names and purchase keys pass additional
  byte comparisons in all four regions.
- All eight diagnostic snapshots import without changing bytes. Platinum-ticket,
  legend-ticket, platinum-shard and token edits match the upstream serializer
  byte for byte; the diagnostic data itself is not bundled in tests.
- Core regressions cover nested purchase dictionaries, malformed string lengths,
  short account-record decoys, two complete distinct candidate records, and
  repeated marker values that point to the same token. Failed writes preserve
  source bytes.
- The optimized Release APK installs over the debug package with the existing
  signing certificate. Chinese emulator UI imports the supplied diagnostic
  save and displays normal/rare/platinum/legend counts 2/19/0/0. Setting platinum
  to 6 and legend to 2, then exporting through the system document picker,
  matches the independently generated upstream output byte for byte.

- Updated upload-diagnostic QA: the optimized Release APK writes the real outer
  refresh token on the actual save, with every opaque lineup-name byte retained.
  Its export through the system document picker matches the independently
  generated, byte-preserving upstream output. Both replacement creation and
  upload pass using a local mock server; no player credentials are sent to game
  servers during these checks.
