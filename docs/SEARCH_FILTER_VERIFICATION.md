# Exact test.3 compact native search and type filtering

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
clearing each back to the full baseline. This document defines the gate before
the run; it does not predeclare a pass.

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
