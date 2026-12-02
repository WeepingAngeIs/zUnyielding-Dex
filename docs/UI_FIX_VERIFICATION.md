# FancyMenu header fix and real native input verification

## Exact candidate

`unyielding-dex-0.1.0-test.2.jar`, 134,172 bytes, SHA-256
`c81115a98003e2ac7b29468e9bc61d3de57500bb56d440f7fb3a50aefb509c7f`.

Hosted build: [Run 24](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46831633356),
product commit `811bb8fa8eb2263771fe855a653786f9ec882b5f`.
The build artifact's `JAR_CHANGE_REPORT.json` compares every member with the
immutable test.1 baseline. Only `DexScreen` class-family bytes and the mod version
metadata changed; cache, networking, common/server code and other resources are
byte-identical. That archive comparison is headless and has no screenshot.

## Product change

When FancyMenu is loaded, the header starts at least 48 physical pixels down,
converted to logical coordinates at the current Minecraft GUI scale. This leaves
space below the approximately 35-pixel toolbar observed in the exact 3.9.12 pack
baseline. No FancyMenu class is linked and no map/viewer dependency is added.

Search, filters, summaries, rows and the detail area reflow from the same inset.
The visible row count comes from the remaining viewport. Compact windows use a
32-pixel logical portrait and tighter gaps, preserving at least three full detail
lines at 960 × 720 / GUI scale 3. Wheel handling is confined to the actual list and detail
viewports instead of extending into the footer.

This is a layout accommodation for the observed toolbar, not a general promise
that every future custom overlay reserves the same geometry. Anya's ordinary GUI
scale/resolution remains unconfirmed.

## Focused production verification

The production job downloads the immutable Run 24 candidate and checks its exact
hash/size/build commit. It compiles only the separate probe, launches installed
`forgeclient` and `forgeserver`, verifies actual packaged class origins, and uses
the established approved public derived fixture. Both Drippy 3.1.5 artifacts,
FancyMenu 3.9.12 and the original provider configuration remain installed.

The only automated setup mutations in the new UI scenario are changing the CI
window resolution/GUI scale between the two explicitly labeled test settings.
Dex opens through real external Ctrl+J. A separate PID/window-verified XTest
helper moves the pointer, checks its actual coordinates, clicks current widget
rectangles, sends wheel events, and types the literal search text. The Java probe
independently observes page, selected species, type index, search responder,
pause state and detail-scroll changes. It reads product fields without writing
them and never invokes a Dex widget callback. Input acknowledgments alone do not
count as successful product behavior.

GUI scale 2 at 1024 × 768 and compact GUI scale 3 at 960 × 720 each exercise Search, row selection,
Next/Previous, list wheel down/up, Type and Shift-click reversal, Pause/Resume and
the native Bulbasaur model. Compact mode additionally exercises overflowing
detail scrolling down/up and real mouse Close. The pointer is moved to a neutral
location after click/text actions; wheel input remains over its real viewport
until the result is observed. Original captures are not edited to remove UI. Audible narration, native title-menu mouse navigation,
all form/shiny variants and every biome condition are outside this narrow run.

Results are only established by the completed workflow's reports and original
PNGs; this document does not predeclare a runtime or visual pass. Each generated
evidence artifact records its exact verification commit/run and test JAR.

## Evidence retained without repeat testing

Passing production Run 23 and all earlier attempts remain byte-for-byte attributed
to their original test.1 JAR and outcomes. In particular, Run 23's GUI scale 2 header
defect is retained, not replaced by a new screenshot. The Run 17 cache/restart/
reload/coexistence matrix keeps its historical development-launcher scope. No
warm-cache matrix or actual Xaero adapter claim is added by this UI fix.

The public Unyielding 1.0.14-derived fixture still lacks the required original
companion 1766517/9598277 (approved-source HTTP 403) and EMI Accelerator 1542062/8443308.
EMI itself is present. Kotlin for Forge 5.13.0 substitutes the original 5.12.0.
The two FancyMenu adventure-button PNGs absent from the public overrides remain
missing, with supplier unknown. No private inputs or replacement artwork are used.

Only the existing isolated branch and standard free hosted Ubuntu runner are
used. There is no local game/build, live/TEST installation, paid runner, merge,
release or repository-visibility change. Captures and bounded logs/results are
consolidated; game assets, world/player files and credentials are excluded.

## First attempt and narrow continuation

Run 25 (`46833114149`, verification commit
`48c61f18a7f3334f3cb774e4a4ec78b3e308e218`) stopped before the client probe: the
separate probe's mod descriptor still required test.1. NeoForge rejected that
dependency against the actual test.2 JAR; a Drippy missing-overlay exception
followed the mod-loading rejection. Two original early-window frames and the
failure logs remain in the consolidated batch. No UI result is claimed for it.

The continuation changes only the probe's exact dependency range to test.2 and
checks that descriptor before installing/launching the runtime. The product JAR
and its hash remain unchanged. No previously passing cache matrix is repeated.

Run 26 (`46833848650`, verification commit
`c6ef027a2e17480c287f656e9780110e47bba3fd`) reached the real joined world and Dex.
Its original GUI-scale-2 header is readable below FancyMenu, and native row,
Next and Previous clicks passed. Its first list-wheel attempt did not change
the page. XTest recorded delivery and then moved the pointer away; without a
client scroll-event trace this does not establish why scrolling failed.

The next probe continuation retains the pointer over the wheel viewport and
waits at least 500 ms and three client ticks after each input acknowledgment.
Read-only NeoForge scroll-event observers record coordinates, deltas and observed
cancellation state. They do not cancel events, call Dex callbacks or write its
state. A single input sequence is sent once; the same expected product outcomes
remain required. The frozen test.2 product is unchanged, and Run 26 stays in the
batch with its actual partial scope.

## Passing native-input verification: Run 27

[Run 27](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46835880181)
at `5d36e6c254a8d44de749c42284815a585706b021` passed with the same frozen test.2 JAR.
All25 actual native UI actions and6 observed wheel events produced their required
state changes. GUI2 at1024×768 and compact GUI3 at960×720 both put the header at
physicalY48; original pixels show it clear below the retained FancyMenu toolbar.
Compact detail scrolling exposed the final line and reverse scrolling restored
the top. There were210 passing client check records and15 passing headless
server checks. The actual production TCP join and Drippy provider passed.

Artifact `15583510431` contains43 current original PNGs and223 retained originals,
with514 indexed payloads, no collection errors, and all439 prior-archive files
retained byte-for-byte. Its ZIP is79,410,656bytes, SHA-256
`0b38a5ff94bb90548552f6c47a417972e91d818e838bb254039048bcc6117031`.

## One uncovered startup profile

Run27 started with saved GUI2 and changed to GUI3 after Dex was already open.
The focused continuation uses `--profile cold-gui3`: a fresh synthetic options
file has GUI3 before the client JVM starts. The existing public derived pack,
both Drippy artifacts, FancyMenu, exact packaged test.2 JAR and production
entrypoints remain identical. No user options/configuration are imported.

The probe observes the configured setting on every client tick and records
actual window/scale snapshots at startup, title, joined world and first Ctrl+J
Dex opening. It does not resize the window or mutate the GUI scale. FancyMenu
may use its own title-screen scale; the configured GUI3 option and actual Dex
scale are checked independently. Requested launcher dimensions are not assumed
to override the early provider's actual window size.

Only the first native search-field mouse hit/typing, visible Bulbasaur model and
Close hit are exercised. Original first-open and model frames are captured.
The completed25-action mouse/wheel suite and cache/restart/reload matrix are
retained without rerun. The cold-start and input-signal timings keep their
shared-host/helper-scheduling scope; no isolated Dex microbenchmark is claimed.

The continuation changes only CI/probe/documentation, not product bytes.
Its outcome is established by its own completed reports and original captures;
this section does not predeclare a pass. The cumulative artifact retains the
complete pinned Run27 archive. Its total byte bound rises to256MiB solely to
accommodate the already179.5MB uncompressed history plus one focused profile
attempt; the32MiB per-file bound and privacy allowlist are unchanged.

## Passing saved-GUI3 cold profile: Run 28

[Run 28](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46848288227)
at `e902aa06279b0a71897a537e2288616f9c7197c1` passed with the same frozen test.2
JAR. The probe observed 5,080 client ticks with configured GUI3 and made zero
GUI-scale changes or window resizes. The actual joined-world/Dex window was
1024 × 768, with 342 × 256 logical coordinates. The first-open and Bulbasaur
originals show the header at physical Y48, clear below the FancyMenu toolbar.
FancyMenu's own title-screen scale was recorded separately rather than corrected.

The first native search hit/typing and Close passed: two native UI actions,
94 passing client records and 15 passing headless server checks. The actual
dedicated TCP connection and exact Drippy provider were verified. Cold-title
time was 191.325 seconds on the shared hosted runner; the 1,406.291496 ms
entry-signal interval includes external helper scheduling and is not an isolated
Dex latency measurement.

Artifact `15588555809` contains 37 current original PNGs and 266 retained originals,
585 indexed payloads and no collection errors. All 516 prior archive files were
retained byte-for-byte. ZIP size: 91,317,622 bytes; SHA-256:
`834fbca6f2e8462cfff8bf12ab5d38991dca9e0646568c38c7808b27ef3bc79d`.
The subsequent [single-entry recovery case](CACHE_RECOVERY_VERIFICATION.md)
retains this complete evidence without repeating the saved-profile matrix.
