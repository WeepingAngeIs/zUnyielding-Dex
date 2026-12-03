# Exact test.3 compact native search and type filtering

## Result: Run37 passed

[Run37](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/47015714507)
passed at verification commit `1f1eb933731d2002be137f32a6bb6ae2c95e686f`, using
the unchanged frozen test.3 JAR below. Actual client dimensions were 1024 x 768,
GUI3 (342 x 256 logical pixels), with no probe resize or GUI-scale mutation.
The job used standard `ubuntu-24.04`, runner `GitHub Actions 1000006002`.
Both product build jobs were skipped; only the separate probe was compiled.

| Observed stage | Native query | Native type | Exact result count |
| --- | --- | --- | ---: |
| Baseline | empty | all | 1,109 |
| Mouse hit and literal typing | `char` | all | 7 |
| Type button click | `char` | bug | 1: `cobblemon:charjabug` |
| Native Search clear | empty | bug | 99 |
| Native Shift-click Type reset | empty | all | 1,109 |

Every complete result ID list and its order matched the independent loaded
Cobblemon registry oracle. The seven search matches were Charmander, Charmeleon,
Charizard, Chimchar, Charjabug, Charcadet and Pecharunt. Clearing both controls
restored all 1,109 baseline IDs in exactly the original order and returned the
visible first page to Bulbasaur, Ivysaur and Venusaur. Charjabug remained selected
in the detail pane because it still matched the cleared filters; this is the
existing selection policy, not a lost selection or modified collection record.

All five native inputs (Search typing, Type click, Search clear, Type Shift-click
and Close) had matching PID/run/commit/request-digest/focus/pointer receipts and
independently observed outcomes. Native Close returned to the same actual TCP
world/connection. All stages retained progress filter All, empty biome, form
index 0, normal/non-shiny, art unpaused and detail scroll 0. Native synced species
progress remained unchanged across the entire baseline roster.

All four original filter frames were visually inspected. Search and type labels,
counts, list and bottom controls remain separate and readable below the retained
FancyMenu toolbar. Native widget bounds had no overlaps or out-of-canvas targets.
The existing translucent panels still show underlying world/HUD/chat; this is
not a new claim of perfect contrast for every background. No product/UI change
was necessary.

The client report contains 113 passing assertion records (69 distinct names);
the server report contains 15 passing checks. The runtime has no errors. After
the completed native Close and passing report, ordinary launcher cleanup recorded
client exit 143 and a graceful server stop with exit 0. **Run37 does not establish
a new clean client exit/restart pass**; that remains the separately retained
Run36 proof with both client exits 0. No new external early-window capture was
requested. Incidental startup/onboarding frames and inherited loading evidence
retain their actual phase and run; they are not another loader acceptance matrix.

### Original artifact

The [single cumulative artifact](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/47015714507/artifacts/15676452011)
is `unyielding-dex-production-evidence-1f1eb933731d2002be137f32a6bb6ae2c95e686f`.
Its original ZIP is 163,951,229 bytes with SHA-256
`5f8bfb4cf676ef2ca2861a9b2ebcb8d13f592009fd2dd227c477507104fb9da7`.

All captures below are unmodified in-game framebuffers from that exact
Run37/verification commit/test.3 JAR, under `runtime/` in the artifact.

| Original filename | Scenario | SHA-256 |
| --- | --- | --- |
| `production-filter-compact-search.png` | Native `char` search: 7 results | `04cda2155570a132781254da76c00095b27f19c482fdcd800f70a16fa0db9869` |
| `production-filter-compact-search-and-type.png` | Native bug type plus search: only Charjabug | `9233d6f5f3d1a53f38659eb4129c0b1d858fabb4cee09f61d79052f7ce359346` |
| `production-filter-compact-type-only.png` | Search cleared, bug retained: 99 results | `89d3900230dc70be89a74d7ae563081a022aee82ec9b99b5fca2f117221bea8b` |
| `production-filter-compact-baseline-restored.png` | Type reset to all: original 1,109 IDs/order restored | `e34e8a73d56f44886cb5cbe5dac62a1380025d6b5db397d9ef3bc93e4bc8c975` |

The read-only archive audit verified all 999 indexed payload hashes, with zero
collection/audit errors. All 952 files from the complete Run36 ZIP are preserved
byte-for-byte. The new artifact has 1,001 members, 47 current payloads, 15 Run37
originals and 489 originals across the retained batch (327,862,758 uncompressed
bytes, within the existing fixed 320 MiB collection budget).

The full ID/order comparisons, unchanged native progress, input receipts and
process/server observations are headless logs/results, with no screenshot of
their own. The four original frames support only their observed rendered states.
Run35/test.3 header/world visibility, Run36/test.3 warm restart, and
Run30/test.2 checksum recovery remain intact and separately attributed.

## Reconciliation before running

The branch was idle at `cdaa044b2104e81519964ae3ed1e833dbc30bcb3`; Run36 was
the latest completed run and passed. Its cumulative originals were inspected
before choosing this check. Run35/test.3 has actual compact native Search clear
and Bulbasaur typing, row/page/wheel controls, and original roster/model frames.
It has no Type button action. The native Type/Shift-click pass in Run27 uses
test.2 and checks the type index/label, not this combined result-list sequence.
Run36/test.3 directly proves warm cache reuse across a clean client restart.
Those passing results remain unchanged and are not rerun as matrices.

The only uncovered path selected here is compact native Search plus Type,
clearing each back to the full baseline. The method below was fixed before the
run; the actual result and original evidence are recorded above.

## Frozen candidate and approved fixture

- `unyielding-dex-0.1.0-test.3.jar`, 134,401 bytes.
- SHA-256: `00da2c3e83ea5e8c1fc58afb062a2b8310a52a9748eb5f254c965096ab75b9c6`.
- Product commit `390529eae6c8ff709577ae66232eef4343faead2`,
  [build Run31](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46947955318),
  artifact `15642741517`. Product build jobs are skipped; only the separate
  CI observation probe is compiled.
- Minecraft 1.21.1 / NeoForge 21.1.249 / Java 21 / Cobblemon 1.8.4+1.21.1.
- Same approved public Unyielding 1.0.14-derived fixture, both Drippy 3.1.5 JARs,
  FancyMenu 3.9.12, approved resource packs and original stack order.
- Saved GUI3, actual compact dimensions recorded by the running client. No
  runtime scale mutation, window resize or claim about Anya's personal settings.
- Standard free `ubuntu-24.04` GitHub-hosted Actions, disposable loopback
  dedicated server/client, only `work/unyielding-dex-0.1.0`.

Required companion `1766517/9598277` remains unavailable (approved source HTTP
403); EMIAccelerator `1542062/8443308` remains unavailable. EMI itself is
1.1.24+1.21.1+neoforge. Kotlin for Forge **5.13.0** remains the approved
substitute for **5.12.0**. The two FancyMenu `adventure-button-normal.png` and
`adventure-button-hover.png` images remain absent from the public fixture. No
private inputs, replacement assets or new dependencies are introduced.

## Narrow native interaction

After prerequisite actual installed-release startup, TCP join and native Ctrl+J:

1. Observe the unfiltered baseline and compact canvas. Independently enumerate
   Cobblemon's loaded species registry, translated names/IDs and standard/alternate
   form types, sorted by national number then ID. Never call the product filter
   to compute expected results. Require a discriminating fixture: `char` has at
   least five matches and combining it with `bug` leaves native Charjabug.
2. Use a real XTest mouse hit on Search, Ctrl+A/Backspace and literal `char`
   typing. Require the entire observed result list/order to match that oracle.
3. Click the actual Type button once to `bug`. Require the combined full result
   list to contain only `cobblemon:charjabug` and show it as the selected row.
4. Clear Search through a native field hit and Ctrl+A/Backspace. Require the
   `bug` type to remain active and the entire list to expand to the independently
   expected native bug roster, including alternate-form type matches.
5. Shift-click Type back to `all`. Require exact restoration of every baseline
   ID in order, with Search empty and page zero; count equality alone is insufficient.
6. Use actual native Close to return to the same joined world/connection.

These are five bounded native UI actions after entry, with one-send requests,
PID/run/commit/digest/focus/pointer acknowledgments and separate product-state
observations. No callbacks, filter setters, product-field writes, clipboard or
synthetic result injection are used. No full filter, normal/compact, scroll,
cache, reload, restart or visibility/header matrix is repeated.

At each stage the probe observes visible row IDs, total IDs/order, page, search,
type, selection and widget rectangles. Progress filter, biome field, form index,
shiny toggle, art pause and detail scroll must remain unchanged. The native
synced collection record for every baseline species must remain unchanged.
Selection may legitimately move to a remaining match and stay there when filters
clear; restoring the roster does not require resetting selection to Bulbasaur.
All visible widget rectangles must fit without overlap. Original pixels still
need inspection for external overlays; geometry alone is not visual proof.

## Original evidence and retained history

Four original framebuffers are requested: `production-filter-compact-search.png`,
`production-filter-compact-search-and-type.png`,
`production-filter-compact-type-only.png`, and
`production-filter-compact-baseline-restored.png`.
`runtime/production-search-filter.json` and the client/native-input reports bind
actual result sets, state observations, candidate, commit and run to those frames.
Headless registry comparisons, state assertions and server checks have logs/results
and no screenshot of their own. Startup/onboarding images retain their actual scope.

The collector pins and preserves the complete audited Run36 cumulative artifact
`15676076112`, including Run35 header/visibility and earlier test.2 recovery,
using its exact metadata and payload hashes. Original captures are not edited.
No worlds, player files, raw resource/cache assets, dependencies, private configs
or credentials are uploaded. Fixed time/file/count/collection budgets remain.

This check gives no full-pack or legacy replacement clearance. No TEST/live/PC
launch, local build, paid runner, user installation, merge or release is involved.
