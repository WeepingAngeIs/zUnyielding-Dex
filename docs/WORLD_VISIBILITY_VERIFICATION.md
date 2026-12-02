# Dex world visibility: focused packaged UI candidate

## Confirmed obstruction and narrow change

The exact test.2 recovery originals in Run30 show the world only faintly through
Dex. Its own full-screen gradient has alpha 245/255, approximately 96% opacity.
Those captures establish the obstruction; they cannot prove the new appearance.

Product commit `390529eae6c8ff709577ae66232eef4343faead2` builds
`unyielding-dex-0.1.0-test.3.jar`. Dex no longer paints a full-screen wash or
invokes vanilla background blur. Local dark panels and text backings use alpha
176/255, approximately 69%, while native controls and selected rows keep their
readable backing. The horizontal content is centered and capped at 480 GUI
pixels; its hit targets and detail scissor/scroll bounds use the same geometry.
The world remains visible around the content and through local panel backing.
The real visual result must be reviewed from this candidate's original captures.

The existing 48-physical-pixel FancyMenu top inset, compact portrait size,
visible-row bounds, detail scrolling, native controls and non-pausing screen
behavior are retained. There is no cache/network/server/API or dependency change.
The hosted candidate build compares every archive entry with Run24/test.2 and
rejects changes outside the DexScreen class family and mod version metadata.
That comparison is headless and has no screenshot.

## Single unfinished check

The production workflow downloads the immutable candidate artifact, verifies
its exact hash, size and build commit, and compiles only the separate CI probe.
It launches the installed `forgeclient` and `forgeserver` release entrypoints
and verifies physical product class origins. The approved public Unyielding
1.0.14-derived fixture remains unchanged: Minecraft 1.21.1, NeoForge 21.1.249,
Java 21, Cobblemon 1.8.4+1.21.1, both Drippy 3.1.5 JARs and FancyMenu 3.9.12.

The `world-visibility` profile opens Dex with real native Ctrl+J and observes
the actual key chord and resulting screen. It uses PID/focus/coordinate-checked
XTest mouse/keyboard events, with independent read-only product-state checks.
No Dex callback, field write, replacement screen or reconstructed image is used.

The focused 13 native actions cover search clearing/typing, second-row selection,
Next and list wheel at each size, then compact detail wheel down/up and Close.
Normal is 1024 x 768 / GUI scale 2. Compact is one explicitly synthetic
in-session resize to 960 x 720 / GUI scale 3. These are CI settings, not a claim
about Anya's personal settings. Native Bulbasaur must reach READY at both sizes.
Close must return to the same ticking joined world and TCP connection.

Original framebuffer scenarios are normal roster/model, compact roster/model,
compact detail scrolling and returned world. All are indexed with exact product
identity, verification commit/run, dimensions and capture scope. Their pixels
need visual review: geometry, native input acknowledgment or an alpha constant
alone does not establish visible world pixels. Dedicated-server and archive
checks are headless and have no screenshots.

## Preserved evidence and limits

The one named production evidence artifact retains the complete pinned Run30
batch and earlier originals with original identities and outcomes, including
the passing test.2 header, cold-profile and cache recovery results. No warm,
restart, resource-reload, damaged-entry, coexistence or map matrix is repeated.
This document specifies the check; only completed workflow reports and original
PNGs establish its outcome. It does not predeclare a visual/runtime pass.

Exact live-pack parity is still unavailable: required companion 1766517/9598277
returns HTTP 403 from the approved source; EMIAccelerator 1542062/8443308 is
unavailable. EMI itself is 1.1.24+1.21.1+neoforge. Kotlin for Forge 5.13.0 remains
the documented substitute for 5.12.0, and the two missing FancyMenu adventure
button PNGs remain absent. No new private input or substitute artwork is added.

Only the authorized isolated branch and standard free GitHub-hosted Ubuntu
runner are used. Evidence contains allowlisted original game captures and
bounded logs/results, without worlds, player records, raw artwork/dependencies,
private configs or secrets. No local build/game, live/TEST/PC change, installation,
paid runner, merge, release or repository-visibility change is part of this work.

## Exact hosted artifact and trigger visibility

[Build Run31](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46947955318)
passed at product/build commit `390529eae6c8ff709577ae66232eef4343faead2`.
Artifact `15642741517` contains `unyielding-dex-0.1.0-test.3.jar`, 134,401 bytes,
SHA-256 `00da2c3e83ea5e8c1fc58afb062a2b8310a52a9748eb5f254c965096ab75b9c6`.
The four changed ZIP members are the three DexScreen classes and mod-version
metadata; all 72 other members are byte-identical to the recovery-tested test.2
JAR. The downloaded binaries were also compared without executing code locally.

Initial API and public-workflow views did not expose the new Actions runs. The
queued external-app check was not an Actions build. Later views exposed passing
Run31 and two subsequent build-only jobs, Run32 (`46948983522`) and Run33
(`46949365637`), from the documentation/probe-preparation commits. Those extra
packaging jobs did not repeat any game/cache matrix. No credential handoff was
completed or is needed to continue. The first immutable Run31 artifact is reused;
there is no additional candidate build for the rendered verification.

The production workflow and separate probe are now pinned to that exact
Run31/test.3 artifact, including the descriptor's required version. The focused
profile refuses an older test.2 product. All prior recovery originals remain
attributed to Run30/test.2; only this new rendered run can establish test.3's
world-visibility outcome.

## Run34 partial result and narrow continuation

[Run34](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46952518379)
at `db3d8ee63ae0714bc9e531057e436d10f478fb1a` used the frozen Run31/test.3 JAR.
Production startup, the actual Drippy provider, real dedicated TCP join and
native Ctrl+J passed. Four GUI2 inputs had independently asserted outcomes:
Search clear, second-row selection, Next and list-wheel return. The original
GUI2 roster shows the joined world clearly around and through the panels and
the header below FancyMenu. The separate dedicated server passed 15 checks.

The client then stopped on `Native UI request timed out: search-bulbasaur`.
The helper recorded successful focused delivery of request 5 in 2.525 seconds;
its request digest matches the pending request. The original stop frame shows
the typed search, one matching Bulbasaur row and its rendered model. However,
the probe checked its deadline before reading the completed acknowledgment.
The normal model gate, compact checks and Close were not reached, so Run34 is
an incomplete attempt, not a complete visual pass. Its 37 originals, reports
and all 728 retained Run30 archive members were independently hash-checked.

The `world-visibility-resume` profile starts at the unfinished normal search
step, then performs the compact checks and Close: nine native actions total.
It reuses the four passing Run34 GUI2 actions without sending them again.
The probe now examines a matching completed acknowledgment before applying the
unchanged missing-acknowledgment deadline, records observation latency, and
also verifies its run, commit and product identity. One-send, focus, pointer,
settling and independent resulting-state checks remain. No product bytes change.
The full Run34 archive is pinned and retained inside the next evidence batch.
Fresh startup and TCP join are necessary prerequisites in a new disposable
runner; no passing cache or profile matrix is repeated.
