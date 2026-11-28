# Catfruit and Behemoth inventory offsets (2026-11-28)

The supplied diagnostic contains a JP 16.0.3 save and 19 other snapshots, with
repeated Catfruit edits. Player saves and credentials remain outside the repo.

The Catfruit array is preceded by an int count of 29. One actual inventory
amount is also 29. The old lookup chose the nearest count-like integer whose
following values fell within inventory limits, accepting an amount six items
into the real array as its count. Its independent fourth-form lookup still
found the correct field, even though the chosen arrays overlapped. Thus the
"Purple Behemoth Gem" row read 888 from the following fourth-form list count.
Setting it to zero overwrote the list count and desynchronized the game's
reader; this explains why unrelated progress and settings could be lost when
the game loaded the result.

Modern consumable lookup now requires one complete consecutive chain:
Catfruit count 29 → 29 ints → fourth-form count matching cat count → those ints
→ Catseyes-used count matching cat count → those ints → Catseye count 6 → six
ints → a valid Catamin list. Multiple complete candidates or a broken chain
reject editing. Independent nearest-count recovery no longer supplies a
fallback. Existing inventory values are preserved even outside current editing
limits; value validation applies to edits and cannot relocate the inventory.
The EN/ZH item names already match the game's Matatabi.tsv order.

All 20 diagnostic snapshots were checked with the upstream reader's actual
Catfruit position. For each snapshot, 29 separate zero edits plus a bulk edit
are compared against byte patches at the independently obtained offsets:
600 exact comparisons pass, changing only the requested item(s) and checksum.
Independent decoding retains audio flags, Talent Orbs, Aku and Behemoth progress.
Unknown source bytes are retained rather than normalized through Python's
serializer. No player save is added to the regression suite.

A scrubbed four-region test shortens the dialogue prefix by six ints and places
29 inside the Catfruit values. Every individual and bulk edit is checked for
exact writes, including an existing over-limit value and a malformed next-list
count. The malformed case rejects the edit without changing source bytes.

Verification for the combined 1.5.2 build: Debug and Release each run 132 passing
tests and skip 97 unavailable historical fixtures, with zero failures. Both
APKs build, including optimized Release lint/R8/resource shrinking. The English
emulator imports the diagnostic save, shows Purple Behemoth Gem as 0 rather
than 888, sets it to 1, and exports/reimports the exact expected bytes.

TW 15.7.1's DataLocal/resLocal match 15.7.0, but the native game still writes
150700 in the save header and rejects a manually assigned 150701 header.
`GameVersions.latestSaveVersion` separates the native format from the current
regional release used for client requests and data. The factory and conversion
menu use 150700 for TW. A new TW factory save using this header reaches the
native 15.7.1 title and is rewritten normally; the native game's own new save
also passes independent consumable-edit comparisons against Python upstream.
These are isolated QA-package local loading tests, not a player account transfer.

The Chinese optimized Release UI independently verifies the same diagnostic:
Purple Behemoth Gem displays 0, is set to 1, and the system-picker export
matches the independent expected file exactly. The final offline verification
passes 20,406 upstream/data comparisons and 96 item-record comparisons.
