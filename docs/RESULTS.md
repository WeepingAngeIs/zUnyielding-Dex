# Verified results: Unyielding Dex 0.1.0-test.1

The baseline cold client, fresh-JVM warm client, dedicated server, unit tests and
targeted legacy-mod coexistence checks passed in **Run6**. **Run17** also passed
the documented broader Unyielding-derived cold/warm client, integrated-world and
separate dedicated-bootstrap checks. Their scopes remain distinct: the derived
fixture is not an exact user installation or a full-pack remote-server test.

## Exact build and evidence

| Item | Verified identity |
| --- | --- |
| Original verification run | [46521807630, attempt 1][run6] |
| Source commit | [d23e05f40d65e6bd15282dae5410d0d1b2cbc858][commit6] |
| Verification date | 30 November 2026, UTC |
| Delivery file | `unyielding-dex-0.1.0-test.1.jar` |
| JAR SHA-256 | `5c0e8a64c011447171cb7758726040e1a27b4472eb61559fd511518e492f3e2f` |
| Test JAR artifact | [unyielding-dex-test-d23e05f40d65e6bd15282dae5410d0d1b2cbc858][jar6] |
| Original results, logs and screenshots | [unyielding-dex-evidence-d23e05f40d65e6bd15282dae5410d0d1b2cbc858][evidence6] |
| Consolidated batch evidence | [unyielding-dex-evidence-4ba329415f888a137bed17aa7562ba8c97353b96][evidence17] |
| Broader verification run / commit | [46550701621][run17] / [4ba329415f888a137bed17aa7562ba8c97353b96][commit17] |
| Consolidated ZIP SHA-256 | `a0910b18d546e2b3be0ced83ed0a163990e34d87292e2929e55afa84a5e135e7` |

The runtime used the ModDevGradle development classpath compiled at this commit.
The delivery JAR was built in the same job; the CI-only `src/smoke` fixture is
excluded from it. This was not a production launcher installation of the packaged
JAR. Later pack-only jobs reuse these original results and captures and verify the
same JAR checksum; reuse does not change the original capture commit or date.

The environment was Minecraft **1.21.1**, NeoForge **21.1.249**, Cobblemon
**1.8.4+1.21.1**, Kotlin for Forge **5.13.0**, a disposable localhost dedicated
server, and an actual Minecraft client using software OpenGL on a standard
GitHub-hosted runner. The baseline adds original synthetic species/form/spawn data.
It does not contain the complete Unyielding mod/resource stack or a live Xaero
adapter. Only synthetic player progress was seeded.

Evidence references below are members of the [original evidence archive][evidence6].
`EVIDENCE.json` records each captured/result file's SHA-256, source commit, run and
scope. The archive's `README.md` links directly to its original PNG members after
extraction. GitHub provides an artifact download, not an individual URL for each
archive member; screenshot links in this document therefore open that artifact.

## Checks that passed

| Check group | Passed | Evidence and interpretation |
| --- | ---: | --- |
| JUnit tests | 39 / 39 | Eight suites in `build/test-results/test/`; zero failures, errors or skipped tests. Headless: no screenshot. |
| Dedicated-server assertions | 21 / 21 | `run-smoke-server/smoke-server.json` and server logs. Headless: no screenshot. |
| Cold client | 35 / 35 | 28 behavioral assertions and 7 capture assertions in `run-smoke-client/smoke-client-cold.json`. |
| Fresh-JVM warm client | 36 / 36 | 29 behavioral assertions and 7 capture assertions in `run-smoke-client/smoke-client-warm.json`. |
| Targeted coexistence client | 41 / 41 | 33 behavioral assertions and 8 capture assertions in `run-smoke-client/smoke-client-coexistence.json`. |

The client total is **112 assertion executions**, comprising **90 behavioral
executions and 22 screenshot-capture checks**. Many checks repeat across phases:
there are **34 distinct non-capture assertion IDs**, not 112 independent features.
Each phase's JSON records `passed: true`. Client screenshots do not prove the
separate headless unit or dedicated-server checks.

The unit suites cover cache identity, persistence across service instances,
corruption, atomic/canceled writes, quotas, eviction, path isolation, resource
fingerprints, PNG bounds, form/shiny request identity, search/data behavior and map
visibility policy. Suite counts are 5 cache-key, 15 persistent-cache, 2 fingerprint,
3 PNG-bound, 2 portrait-request, 3 data, 5 search and 4 map-policy tests.

The dedicated server loaded **1,026 species** and **5,179 native spawn-pool
entries**. Its checks preserved namespaced identities, alternate-form types and
the synthetic custom form; matched four reported Bulbasaur rules to the active
native pool; matched the forest-tag index to 590 native species; preserved loaded
time, dimension and weather constraints; rebuilt the biome index; and handled
unknown species/tags without inventing data. Catalog, form, live spawn and biome
paths executed without client/render linkage errors. These checks do not assert
that every possible optional-mod code path has been loaded on a dedicated server.

The actual client/server protocol also returned native spawn conditions for the
seeded seen species, withheld them for unseen Vulpix, and limited jungle-biome
results to native seen/owned species. Native progress sync, rather than a separate
Dex progress store, supplied Bulbasaur SEEN, Eevee OWNED and Vulpix UNREGISTERED.

## Cold, warm and coexistence measurements

These are single CI observations, not a statistical benchmark or the user's GPU,
live-server or full-pack performance. The warm and coexistence phases start fresh
client JVMs and rejoin the disposable server while retaining the preceding disk
cache. The coexistence phase adds the exact legacy dependencies listed below.

| Measurement | Cold | Fresh-JVM warm | Coexistence |
| --- | ---: | ---: | ---: |
| First observed native full sync, from first client tick | 3,030.44 ms | 2,543.99 ms | 3,229.88 ms |
| Deliberately seeded native progress confirmed | 3,723.34 ms | 2,543.99 ms | 3,229.88 ms |
| First Dex screen-open call | 22.03 ms | 28.44 ms | 50.91 ms |
| First visible page reached ready state | 810.56 ms | 393.26 ms | 416.20 ms |
| First page settled, including fixture settling interval | 1,144.07 ms | 739.66 ms | 1,354.77 ms |
| Same-session screen-reopen call | 7.86 ms | 7.17 ms | 58.97 ms |
| Native resource reload plus page readiness | 7,590.03 ms | 7,440.28 ms | 7,090.91 ms |

Join timing starts at the first client tick, not process launch, and includes the
fixture's wait for native sync and deliberately seeded progress. The screen-open
call measures screen initialization; it is not the time until all portraits are
ready. Page timing starts after that call. Reload timing includes Minecraft's whole
resource reload, not only Dex cache work. These distinctions are recorded in the
client JSON and the [fixture source at the verified commit][client-source6].

### Portrait work and persistent reuse

All three phases recorded **zero portrait requests, zero captures, zero queued
work and zero resident portraits before the Dex opened**. These are Unyielding Dex
counters; they do not describe work independently started by other mods.

| Observation | Cold | Fresh-JVM warm | Coexistence |
| --- | ---: | ---: | ---: |
| First visible page: disk hits / new model captures | 0 / 6 | 6 / 0 | 6 / 0 |
| First visible page: resident portraits / queued work | 6 / 0 | 6 / 0 | 6 / 0 |
| Through normal/shiny/Alolan variant probes: cumulative disk hits / captures | 0 / 9 | 9 / 0 | 9 / 0 |
| Native unchanged-resource reload: additional disk hits / captures | 6 / 0 | 6 / 0 | 6 / 0 |
| End of reload: cumulative disk hits / captures | 6 / 10 | 16 / 0 | 16 / 1 |

The cold sequence's later captures came from subsequent explicit UI requests. In
coexistence, an additional previously unrequested **Lugia** portrait reached READY
in **1,350.44 ms**, with **one new model capture**, zero disk/installed-sprite hits
for that request, and a peak queue of one. Its measured capture itself took
**30.29 ms**. This exercises new artwork while the legacy mods are loaded, beyond
merely reading already-cached portraits. The extra capture is included in the
coexistence end-of-reload total.

Closing and reopening the Dex reused resident textures in each phase. Native
resource reload advanced generation from 0 to 1, canceled obsolete work and reused
unchanged disk entries after GPU textures were released. Runtime testing here used
unchanged assets; changed-resource key/fingerprint invalidation has unit evidence,
not a completed in-game full-pack resource-change experiment. The request and
memory-hit counters count repeated lookups while drawing, not unique species or
captures.

The first-page checks bound resident/generated work to at most 13 entries and
observed six; they do not generate the full roster. Pause checks prevented a new
unrequested portrait from being queued.

### Frame-interval limits

The reports also retain wall-clock intervals between rendered frames, including
frame pacing, tick work and resource waits. During the first-open stage, the cold/warm/
coexistence p95 values were **96.18 / 456.32 / 796.70 ms**, with only **36 / 13 / 11
samples**; maxima were **198.66 / 456.32 / 796.70 ms**. The cache reduced model
captures, but this small, software-rendered sample does not establish a general
FPS improvement or uniformly lower frame stalls. Raw samples and all stage
statistics remain in the three client JSON files.

## Original screenshot scenarios

All **22** files are original Minecraft framebuffer captures, copied without pixel
alteration. During this CI-only UI fixture, the native transient toast queue was
cleared before capture so first-run tutorial/chat/social notices did not cover the
controls. This fixture behavior is disclosed in each client report.

All paths below are under `run-smoke-client/` in the [evidence archive][evidence6].
For the patterns, `<phase>` is `cold`, `warm` or `coexistence`. Each phase link
identifies its original PNG in that archive; no new image was manufactured for
headless checks or a failed attempt.

| Scenario | Exact archive filename or pattern | Original captures | What the image establishes |
| --- | --- | --- | --- |
| First Dex page | `smoke-dex-<phase>.png` | [cold][evidence6] · [warm][evidence6] · [coexistence][evidence6] | Actual native Dex page and visible artwork. Cache behavior comes from the accompanying counters. |
| Small GUI | `smoke-dex-small-<phase>.png` | [cold][evidence6] · [warm][evidence6] · [coexistence][evidence6] | Actual 960×720 window, GUI scale 3, 320×240 logical screen. Visible interactive widgets passed bounds/overlap checks. |
| Shiny selection | `smoke-dex-shiny-<phase>.png` | [cold][evidence6] · [warm][evidence6] · [coexistence][evidence6] | Actual controls selected shiny Bulbasaur; portrait state READY. |
| Alternate form | `smoke-dex-alternate-<phase>.png` | [cold][evidence6] · [warm][evidence6] · [coexistence][evidence6] | Actual controls selected native Vulpix `Alola`, aspect `alolan`; portrait state READY. |
| Missing custom artwork | `smoke-dex-missing-<phase>.png` | [cold][evidence6] · [warm][evidence6] · [coexistence][evidence6] | Synthetic `unyieldingdex_smoke:cache_testmon`, form `Smoke`, deliberately has no artwork and displays the MISSING state. |
| After native reload | `smoke-dex-reloaded-<phase>.png` | [cold][evidence6] · [warm][evidence6] · [coexistence][evidence6] | Actual Dex after resource reload; generation and disk reuse are established by JSON checks. |
| Optional map API | `smoke-map-api-<phase>.png` | [cold][evidence6] · [warm][evidence6] · [coexistence][evidence6] | Labeled CI-only map-interface fixture rendered the shared texture under synthetic authorization. It is not Xaero. |
| Newly requested art with legacy mods | `smoke-dex-coexistence-new-art-coexistence.png` | [coexistence][evidence6] | Actual Lugia portrait and controls while all three legacy dependencies were loaded. |

The normal UI uses a 1000×700 window at GUI scale 2; the fixture restores that size
after the small-window check. These two settings do not establish support at every
locale, scale, window size or accessibility configuration.

## Targeted legacy-mod coexistence

The runtime mod list confirmed the following exact versions. Inputs were downloaded
from public Curse Maven coordinates and SHA-256 checked; the full coordinates and
byte counts are in `build/smoke/coexistence-inputs.json`.

| Runtime mod | Version | Public project/file | SHA-256 |
| --- | --- | --- | --- |
| `cobbledex_rei_emi_jei` | 2.32.18 | [1458447/9773612](https://www.curseforge.com/minecraft/mc-mods/cobbledex-rei-emi-jei/files/9773612) | `14e2c8ad4ad6b4e27110cbf1300a4fefd782b923df02ca5ef81e7ffd67867a1b` |
| `cobbledex_sprite_optimizer` | 0.1.0-beta.2 | [1836826/9863608](https://www.curseforge.com/minecraft/mc-mods/cobbledex-optimizer/files/9863608) | `ba716e12061cb1b061e559603c16586ddad7288a54a6c65244ae751170c4f670` |
| `emi` | 1.1.24+1.21.1+neoforge | [580555/8081408](https://www.curseforge.com/minecraft/mc-mods/emi/files/8081408) | `b68691f94f0727fc517cac2ab55bd6658d1179cc8cc715fe610b60c37469bc4c` |

The supplied old optimizer's loader metadata requires original CobbleDex
`cobbledex_rei_emi_jei` **exactly 2.32.18 on the client**. Its verified public bytes
match the supplied beta.2. Keeping that optimizer while removing original
CobbleDex is not the tested combination and does not satisfy its dependency.
Unyielding Dex does not require any of these three mods; they were added only to
the targeted coexistence phase.

These three legacy dependencies were added only on the **client**. The disposable
server remained the baseline Cobblemon + Unyielding Dex fixture. This checks the
new Dex alongside the loaded legacy client mods; it does not exercise the old
CobbleDex server protocol or establish full legacy-viewer correctness.

**Development-mode log caveat:** this phase passed the listed Unyielding Dex
assertions, including one fresh model capture, but its logs are not error-free.
Legacy CobbleDex/EMI logged synthetic-recipe validation/duplicate-ID diagnostics and
untranslated tags; EMI also logged null-world search-baking exceptions after the
client began stopping. The old optimizer announced its own 1,241-sprite capture
queue. These logs are preserved in `build/smoke/client-coexistence-process.log`.
They neither turn the Dex's zero-idle-work counters into a whole-process claim nor
establish that the old mods are fully healthy in a production launcher or that
their background work has been eliminated.

## Remaining scope limits

- The map evidence covers the optional API, default-deny visibility gates and reuse
  of the Dex texture cache. Authorization/range inputs are synthetic. A concrete
  Xaero Minimap/World Map adapter is not supplied or validated; see [MAP_API.md](MAP_API.md).
- Native normal, shiny and Alolan art rendered. The baseline custom namespace/form
  fixture validates identity, type/data sync and missing-art behavior. Run17 adds
  successful actual Laser Alloette/Vex rendering and fresh-JVM reuse; it does not
  establish that every pack's fakemon, poser or custom model renders.
- The installed native profile/portrait sprite path is implemented, but all three
  baseline phases recorded zero installed-sprite hits. That reuse path therefore
  has no runtime verification in this evidence batch.
- Native resource reload and fresh-JVM disk reuse passed. Full-stack pack changes,
  shader compatibility, long play sessions and actual user-world/GPU timings remain
  outside this baseline result.
- The server fixture had the optional Dex channel installed. It does not prove every
  server-side replacement of Cobblemon progress sync or a server-without-Dex runtime.
- The server index check called its invalidation API directly. It does not establish
  a completed server `/reload` experiment; the client resource reload was real.
- Interactive widget bounds were checked at the recorded sizes. Narrator/controller
  use, translations and all extreme layouts were not verified. The runner's narrator
  library failed to initialize, so these captures are not narrator evidence.

## Packaging audit and follow-up improvements

Read-only inspection of the delivered JAR confirmed 54 Java 21 classes and five
text resources, with no smoke/test content, nested dependencies, Cobblemon/Kotlin
implementations or bundled artwork. All 31 common classes lack direct references
to Minecraft client, Blaze3D, LWJGL or this mod's client packages. Client event
subscribers are physically restricted to `Dist.CLIENT`, and the passive optional
progress mixin is listed only in the mixin configuration's client section. This
supports the successful dedicated-server runtime; it is not a promise about every
future third-party combination. Only the exact versions above were run.

The captured UI and measured results support three small follow-ups:

1. Put a short source/status line and the useful spawn conditions before the long
   caveat text. The compact viewport currently has room for only a few detail lines.
2. Distinguish the form and shiny labels, improve missing-art explanation, and reserve
   enough header space for the pack's toolbar. Both default buttons say `Normal`.
   Run17's normal-scale captures also show FancyMenu's toolbar partly covering the
   Dex title; the interactive controls remain visible. These are original frames,
   not cleaned-up mockups.
3. Split first-open timing into asset resolution, disk decode, texture upload and UI
   phases before optimizing it. Warm disk reuse removed model captures but retained
   visible-page delay and frame spikes on this software renderer.

## Broader Unyielding-derived pack verification

The broader continuation is **Unyielding-derived 1.0.14 standalone replacement**.
It is separate from the passing baseline and targeted coexistence above. Public
source archive SHA-256:
`e8ca8063be848a7e7658eb7bc8cd0dc08da06cf5b8e33f7fe7e3ddac23f5e0a0`.
Its 389 manifest references are explicitly accounted for: 384 resolved artifacts,
two supplied through the pinned development classpath, and three whole-fixture
omissions. Artifacts include resource/data/shader packs as well as JARs, so this is
not a claim that 384 game mods loaded.

The omissions are original CobbleDex (the standalone replacement scenario), an
unavailable EMIAccelerator pin, and the Unyielding companion whose exact public
artifact returned HTTP 403. No alternate artifact route was used for that denial.
The companion is **not optional in the original pack**; its quests, ranks,
leaderboards, utilities and content are outside this derived fixture. Cobblemon is
the matching 1.8.4 version; Kotlin for Forge 5.13.0 substitutes for the pack's 5.12.0.
The exact supplied 1.0.15 pack and the user's live setup were not reproduced.

Resolved original client JARs remain intact. Exact, SHA-pinned client/server
placement rules and the source pack's frozen Mods Optimizer policy are documented
in [PACK_FIXTURE.md](PACK_FIXTURE.md). Runtime acceptance requires the actual loaded
IDs/versions, active file resource packs and proof of any provider-driven server
renames; prepared file counts alone do not establish activation. The public source
assets remain ephemeral on the hosted runner and are excluded from the evidence.

The fixture uses software OpenGL, shaders disabled, a synthetic flat localhost
world and a requested 3 GiB server heap. Run14 requested a 6 GiB client heap;
Run15 requested 8 GiB alongside that server. Run16 stops the dedicated bootstrap
first, then requests 10 GiB for the client and its integrated server in one JVM.
Only the broader fixture sets FML's
`production` property so the unmodified released ORB mod avoids a missing
development helper. The underlying launcher remains ModDevGradle, with the two
actual environment flags checked and separately reported. This is not an installed
retail JAR launch or a live-world/GPU benchmark.

### Completed broader dedicated-server checks

[Run13: 46535065752][run13], commit
[`9811efbff39747277083e95c56b986c92d9d52fd`][commit13], passed **28/28** server checks:
seven preparation/activation checks and the 21 native data/linkage checks. It loaded
**1,110 species** and **6,352 live world-spawn entries**, matched four Bulbasaur rules,
and matched the forest-tag index to **959** native species. The actual server stack
contains 433 resources, including 17 ZIP datapacks and Laser's Fakemon Pack v1.6.2.
These are **headless server results: there is no screenshot**.

The report records 402 loaded mod identities from 347 staged external server
artifacts plus provided dependencies, with 13 explicit client-side placements and
45 actual optimizer renames proven by whole-file hashes. There are no missing
required IDs or resolved-version mismatches. `easy_npc` retains an unresolved
`${file.jarVersion}` declaration and runtime `0.0NONE`; that version is reported as
unknown instead of claiming an exact match.

| Run13 server measurement | Single observed value |
| --- | ---: |
| Activation gate | 260.842 ms |
| Catalog view | 11.623 ms |
| First native spawn report | 113.447 ms |
| Repeated spawn report | 0.329 ms |
| Biome query | 0.663 ms |
| Entire server verification fixture, excluding startup | 528.325 ms |

ModernFix separately logged 25.33 seconds for initial datapack loading and 81.727
seconds for server loading. Those logger-defined startup measurements are distinct
from the small Dex queries above and are single CI observations.

The cold client then failed to create its OpenGL window (`GLXBadFBConfig`) after
ThreatenGL requested 4.6. Its configured Drippy early-window provider was not found,
and the fallback attempted a new window using those hints. Run13 adds **no client
report and no new screenshot**. This does not establish custom-model rendering or
broader cold/warm client performance.

Run13's archive also has one disclosed collection-integrity discrepancy:
`run-fullpack-server/logs/latest.log` is 677,201 bytes in the ZIP, while its manifest
record describes a later 677,457-byte source log. The copied log SHA-256 is
`82fde205290de2b69eea3d8e784592bd70c5b06afa9f275d63fe2fdb8476fbea`.
The collector copied the log and then hashed the still-changing source. All other
52 listed payloads, the server JSON, and all 22 original screenshots verified.
The original archive remains unchanged; subsequent collection now hashes/sizes
one read of the copied payload and documents shutdown logs as snapshots.

### Latest client continuation

**Completed failed client attempt:** [Run14: 46536802101][run14], commit
[`012a4fd23c2b9a53d8949818d346dc7b5db8bec3`][commit14]. It selects FML's built-in
`fmlearlywindow` only in the disposable client configuration. That provider tries
real supported contexts and hands the existing window to Minecraft. ThreatenGL,
Ixeris and the original Drippy JAR remain present; no capability version is spoofed.
The actual initialized context was **Mesa llvmpipe (LLVM 20.1.2, 256 bits), OpenGL
4.5 Compatibility Profile, Mesa 25.2.8-0ubuntu0.24.04.5**. The client passed all
eight preparation/mod-activation checks, including the six original renderer/input
IDs. Its loaded mod list contains 461 identities, with no missing required IDs or
resolved-version mismatch. The dedicated server again passed all 28 checks.

The client subsequently exhausted its Java heap during EMI/model-resource loading,
before opening the Dex. At 23:34:49 UTC, Minecraft removed all selected resource
packs as a fallback: the resource stack went from 484 entries with 13 file packs
to 464 with none. This invalidates sustained client pack activation; the initial
logged Laser's Fakemon selection is not successful custom-model proof. The fixture
then timed out at 240.221 seconds from its first client tick with NeoOrigins'
selection screen open. The largest observed frame interval was 151.631 seconds.
Neither number measures Dex opening or portrait work.

The old readiness guard observed native sync only after the resource overlay had
cleared, so its absent native-sync timestamp does not prove a packet/mixin failure.
The Origins screen alone was not a predicate of that guard. The next fixture
separates world, resource and native-progress observations and records failure
predicates, actual heap sizes and bounded host-memory samples. It retains every
expected active resource pack and treats a fallback as failure.

Run14 produced **no new screenshot, Dex-open measurement, custom-art result or
cold/warm cache result**. Its collector correction is verified: all 55 listed
payload hashes and sizes match, and all 47 reused baseline files—including all
22 original PNGs—match byte-for-byte. No source artwork, pack/dependency archives,
world saves, user accounts or secret values were included.

**Cancelled continuation:** [Run15: 46540051622][run15], commit
[`d015e584135eeacacd529273309bb7c9afc5e757`][commit15], compiled its revised fixture,
reproduced the exact JAR and completed preparation. Its broader runtime remained
active beyond the cooperative deadline and the job ended cancelled. The only
available artifact was its baseline snapshot uploaded before that attempt; job-log
retrieval returned404. No new client report, memory measurement or screenshot is
claimed. The observations do not establish a JVM or memory cause.

**Completed sequential attempt:** [Run16: 46546870033][run16], commit
[`dfb4520d336abf24220221a280438e9fd4a74992`][commit16], compiled and reproduced the
same JAR, and completed preparation. It requests native shutdown of the dedicated
bootstrap, requires clean exit and a drained process group, locks/copies only the
fresh disposable world, then uses native Quick Play singleplayer for the cold/warm
client phases. Those phases require separate integrated data/seed reports and do not
assert broader remote-handshake parity. An independent step timeout supplements
the cooperative deadlines. The dedicated bootstrap passed all 28 checks, saved
and exited with code 0; its process group was gone and no Java process remained
at the locked world-copy boundary. The client passed its eight activation checks
but never acquired a player or level. It stopped at NeoForge's warning-only
`LoadingErrorScreen`, which reported the retained Drippy Early Loading Module
`cf-1390924-8552908.jar` as an invalid mod file. The visible native **Proceed to
main menu** action was not invoked in this attempt. The warning appeared at
64.474 seconds, the resource overlay cleared at 122.042 seconds, and the
`WAIT_WORLD` guard failed at 360.039 seconds. These are fixture readiness times,
not Dex-open measurements.

The [original `smoke-failure-wait-world-fullpack-cold.png`][evidence16] records that warning
screen. This is the attempt's only new screenshot: it is diagnostic failure
evidence, not a passing Dex or headless result. No integrated-server report,
progress seed, native synchronization, Origins onboarding, Dex opening, custom
portrait or warm phase was reached. Both logged resource stacks retained all
13 file packs, but the joined-resource gate was never reached.

Actual client maximum heap was 10 GiB; the sampled peak used heap was 9.207 GiB.
The 105 host/process samples recorded a peak aggregate Java RSS of 13.906 GiB and
a minimum host available memory of 0.648 GiB. No out-of-memory or resource-pack
removal marker was found. These observations identify a UI wait, while leaving
later world-loading capacity unverified. Final cleanup also recorded code 0,
a drained process group and zero Java processes. All 56 manifest-listed payload
hashes/sizes verified, including the 47 unchanged baseline files. The next
continuation uses the source-verified native Continue callback only for this
single exact pinned warning, records it, and retains the original capture.

### Successful broader cold and warm clients: Run17

[Run17: 46550701621][run17], commit
[`4ba329415f888a137bed17aa7562ba8c97353b96`][commit17], reproduced the exact Run6 JAR
and passed the broader attempt. It retained the original baseline and selected
Run16 failure evidence without rerunning those completed baseline jobs.

| Current Run17 report | Passed | Meaning |
| --- | ---: | --- |
| Dedicated bootstrap | 28 / 28 | Actual dedicated native data, activation and linkage assertions. Headless: no screenshot. |
| Cold client | 57 / 57 | 45 assertions and 12 original-capture checks. |
| Fresh-JVM warm client | 57 / 57 | 47 assertions and 10 original-capture checks. |
| Cold integrated server | 22 / 22 | Nonvisual native data and topology assertions; client screenshots do not prove them. |
| Warm integrated server | 22 / 22 | Same nonvisual scope in the new JVM; results are in its separate JSON report. |

That is **186 current check executions: 164 assertions and 22 capture checks**, not
186 distinct features. Two additional current-phase native-progress seed reports
also passed. Both record `memory_connection=true` and
`logical_server_is_dedicated=false`; the warm readiness gate waited for its new
seed completion instead of accepting saved values alone.

The native catalog contains **1,110 species** and **6,352 spawn-pool entries**.
The server protocol returned four NATIVE Bulbasaur rules, HIDDEN for unseen Vulpix,
and only Bulbasaur/Eevee for the tested jungle query under the seen-only policy.
Partial/custom-condition notices and two unenumerated/random pool sources remain
explicit. Client activation verified 461 loaded IDs, 365 expected identities and
360 staged artifacts, with no missing IDs or known-version mismatch. Easy NPC's
unresolved version remains presence-only.

All four joined/post-reload client resource snapshots are identical 484-entry
stacks. They retain all **13 selected file packs** in their expected relative
order, including Laser and E19, and all 13 expected built-in/generated entries.
The dedicated active stack has 433 entries; each integrated server has 492.
This demonstrates actual activation, beyond files merely being present on disk.

#### Actual custom model and persistent reuse

Both real Dex screenshots show `cobblemon:alloette`, **Vex**, aspect `vex`,
normal coloring, and native **Flying/Ghost** types. The cold target reached READY
with exactly **one model capture**, zero disk hits and zero installed-sprite hits.
The fresh warm JVM reached READY with **one disk hit and zero captures**. The
target queue peaked at one. Both actual UI-selection and same-session custom-form
reopen assertions passed. The larger cold snapshot interval includes another UI
portrait capture; the narrower reopen assertion takes its baseline immediately
before reopening and observes no capture during that operation.

| Portrait observation | Cold | Fresh-JVM warm |
| --- | ---: | ---: |
| Requests / captures before opening Dex | 0 / 0 | 0 / 0 |
| First visible page: model captures / disk hits | 6 / 0 | 0 / 6 |
| Alloette Vex probe: model captures / disk hits | 1 / 0 | 0 / 1 |
| Total model captures through final reload | 12 | 0 |
| Actual unchanged-resource reload: added disk hits / captures | 6 / 0 | 6 / 0 |

Normal, shiny, Alolan, missing-art, small-GUI and synthetic optional-map assertions
also passed in this broader environment. Installed native-sprite reuse was not
exercised by these requests. The actual reload advanced the generation, canceled
obsolete work and re-requested the baseline page. **Alloette Vex was not explicitly
re-requested after reload**; its verified custom-form scope is cold rendering,
visible selection, same-session reopening and fresh-JVM disk reuse. Changed-asset
invalidation remains unit-tested, not an in-game texture/model replacement test.

#### Broader timing and memory observations

These are one cold/warm pair on software OpenGL, with narrow memory headroom.
They are not a general FPS benchmark, isolated GPU timings or the user's hardware.

| Run17 measurement | Cold | Fresh-JVM warm |
| --- | ---: | ---: |
| Native readiness from first client tick | 189.356 s | 134.607 s |
| First Dex open call | 53.991 ms | 29.339 ms |
| First visible page ready | 2,358.910 ms | 1,280.269 ms |
| First visible page settled | 2,688.551 ms | 1,666.294 ms |
| Same-session reopen call | 24.037 ms | 15.134 ms |
| Whole resource reload plus page readiness | 66.139 s | 66.536 s |

Native readiness includes pack loading and the native startup-warning flow, and
starts after process launch at the first client tick. Its difference cannot be
attributed solely to Dex caching: the Dex's pre-open portrait work was zero in
both phases. First-open frame p95/max was **844.934 ms cold** over 13 samples and
**501.095 ms warm** over six. Cold capture work totaled 338.015 ms, with a maximum
individual capture of 115.091 ms; warm capture work was zero. The frequency budget
does not make every heavy native render fit within a frame.

Actual heaps were 3 GiB for the earlier dedicated bootstrap and 10 GiB for each
client/integrated JVM. Sampled used-heap peaks were **9.491 GiB cold / 9.940 GiB
warm**. The 147 host samples over 721.623 seconds recorded peak aggregate Java RSS
**13.966 GiB**, minimum available host memory **0.635 GiB**, and peak swap use
**1.238 GiB**. Cgroup values were unavailable. Each launcher wrapper exited 0 and
its recorded process group drained; samples between phases and after cleanup show
zero Java processes.

#### Native startup actions and original images

Each phase captured the exact retained Drippy warning, then used its visible native
Proceed callback. The reports observed the original flow reach `LevelLoadingScreen`.
The synchronous callbacks included approximately 48.49 / 49.88 seconds of native
startup work; the helper's 30-second budget applies to polling, while the external
process/suite deadlines bound the callback. Cold Origins setup selected Human and
Nitwit through their native controls and observed server-confirmed completion.
Warm made no new choices and confirmed the saved state. The conditional experimental
backup helper **did not run**; no backup request or successful backup is claimed.

The consolidated [artifact 15440794305][evidence17] contains **45 original PNGs**:
22 new Run17 captures, 22 unchanged Run6 captures and the retained Run16 failure
frame. The new filenames under `run-fullpack-client/` include
`smoke-dex-pack-custom-form-fullpack-{cold,warm}.png`, the first/small/shiny/alternate/
missing/reloaded Dex pages, the explicitly labeled map API fixture, the native
loading warnings and the actually reached Origins states. Each capture's scenario,
run, commit, SHA-256 and scope is in `EVIDENCE.json`; the archive README links them.
Startup and map-demo images are not headless test evidence.

All **89 listed payloads**, all 47 baseline copies and six selected Run16 originals
verified against their recorded hashes and byte sizes. The ZIP is 8,772,629 bytes,
SHA-256 `a0910b18d546e2b3be0ced83ed0a163990e34d87292e2929e55afa84a5e135e7`.
There are no worlds, player saves, account files, dependency/resource-pack archives,
cache images or extracted model/texture assets. Text-file privacy review found no
credential values; recorded player identity is the disposable offline fixture.

The logs have no OOM, selected-pack-removal, GLX or watchdog failure marker in this
attempt. They still contain unrelated pack recipe/config/addon-power/sound errors,
missing ONNX support and EMI plugin errors during shutdown. Passing Dex checks do
not make the pack error-free. The original companion omission, substitutions,
development launcher and integrated-connection limits remain in force. No extra
Laser-only fallback was implemented or run after this success.

Every pack-only continuation requires the original Run6 JAR checksum. Baseline
images are copied byte-for-byte with their original run and commit retained in
the consolidated manifest; they do not become captures from a continuation.
Earlier failed activation/loader attempts are retained in [Run11][run11] and
[Run12][run12]. Overall green Actions status can include an optional broader
failure; read `fullpack_runtime_outcome` in the evidence manifest.

The broader logs also preserve unrelated nonfatal pack-content problems: recipe
parse errors, loot-table validation warnings, malformed `origins_classes_ex` JSON,
rejected Cobblemon learnset strings, missing `mega_z` sub-dex, unknown `underground`
spawn preset and Weeping Angels spawn-registration warnings. Run13 retained the
same per-logger totals as Run12 (526 WARN and 124 ERROR lines). The fixture does
not repair these pack issues, and a passing Dex check does not make the pack
error-free.

Run17 supplies the previously missing real Alloette Vex model and restart-cache
evidence. Its exact verified scope and remaining reload limitation are recorded
above; the earlier static source inspection alone was not visual runtime proof.

[run6]: https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46521807630
[commit6]: https://github.com/WeepingAngeIs/zUnyielding-Dex/commit/d23e05f40d65e6bd15282dae5410d0d1b2cbc858
[jar6]: https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46521807630/artifacts/15428610715
[evidence6]: https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46521807630/artifacts/15428440795
[client-source6]: https://github.com/WeepingAngeIs/zUnyielding-Dex/blob/d23e05f40d65e6bd15282dae5410d0d1b2cbc858/src/smoke/java/dev/anya/unyieldingdex/smoke/ClientSmoke.java
[run7]: https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46524123246
[run8]: https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46525299425
[commit8]: https://github.com/WeepingAngeIs/zUnyielding-Dex/commit/78c851ca4a5a6fd2ae6ae078fcef0f559051128e

[run11]: https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46532345775
[run12]: https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46533660319
[commit12]: https://github.com/WeepingAngeIs/zUnyielding-Dex/commit/06a454fba8e56b0158c475516e7d441034b801ab

[run13]: https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46535065752
[commit13]: https://github.com/WeepingAngeIs/zUnyielding-Dex/commit/9811efbff39747277083e95c56b986c92d9d52fd

[run14]: https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46536802101
[commit14]: https://github.com/WeepingAngeIs/zUnyielding-Dex/commit/012a4fd23c2b9a53d8949818d346dc7b5db8bec3

[run15]: https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46540051622
[commit15]: https://github.com/WeepingAngeIs/zUnyielding-Dex/commit/d015e584135eeacacd529273309bb7c9afc5e757

[run16]: https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46546870033
[commit16]: https://github.com/WeepingAngeIs/zUnyielding-Dex/commit/dfb4520d336abf24220221a280438e9fd4a74992
[evidence16]: https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46546870033/artifacts/15440695021
[run17]: https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46550701621
[commit17]: https://github.com/WeepingAngeIs/zUnyielding-Dex/commit/4ba329415f888a137bed17aa7562ba8c97353b96
[evidence17]: https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46550701621/artifacts/15440794305
