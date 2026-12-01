# Verification scope

A check is verified only when the corresponding **Test build** run/report passes.
This checklist and successful compilation alone are not in-game evidence.
The completed observations and artifact identities are in [RESULTS.md](RESULTS.md).

## Unit checks in Actions

- Deterministic namespaced/form/shiny/render/resource keys.
- New-instance disk hits, corruption detection, atomic writes, cancellation, quotas,
  LRU/age eviction, targeted invalidation and path isolation.
- Unchanged asset fingerprints across service recreation and selective invalidation.
- Search, alternate-form type filters, immutable views and unknown progress.
- Bounded PNG dimensions and form/shiny identity.
- Map permission/discovery/range/dimension/expiry/visibility gates.

## Disposable runtime checks

`src/smoke` is excluded from the delivered JAR. The fixture uses Cobblemon 1.8.4,
NeoForge 21.1.249 and original synthetic species/form/spawn data, a localhost-only
disposable server, and a software-OpenGL client in GitHub Actions.

The server compares adapter reports with native loaded rules, verifies namespaced
species/forms, queries actual biome/tag membership, rebuilds the index and exercises
common paths without renderer linkage failures.

The client measures native sync/first-open, requested visible portraits, warm reopen,
real resource reload and fresh-JVM disk reuse. It exercises shiny/Alolan/custom forms,
missing-art placeholders, pause behaviour, and a synthetic authorized map icon through
the same cache. Reports label the fixture and record durations/counters.

This baseline is not the complete Unyielding mod/resource stack. Raw CI durations must
not be described as the user's full-pack performance or hardware results.

## Original visual evidence

Each continuation consolidates original in-game PNG captures, scoped JSON results,
unit XML and process logs in **`unyielding-dex-evidence-<commit>`**. Pack-only runs
reuse the unchanged Run6 screenshots/results with their original run and commit,
and add any new continuation evidence under its actual run and commit. They do not
rerun completed baseline checks merely to repeat captures. `EVIDENCE.json` and
`README.md` identify the scenario, origin and scope of each image; copied PNGs are
unchanged. Runtime uses the ModDevGradle development classpath compiled at each
test's recorded commit. The original delivered JAR is Run6's
`unyielding-dex-0.1.0-test.1.jar`, SHA-256
`5c0e8a64c011447171cb7758726040e1a27b4472eb61559fd511518e492f3e2f`.
Pack-only runs reproduce and require that exact checksum. The CI fixture is excluded
from the JAR; no production-launcher installation is implied.

Scenarios include the actual first Dex page, native 320×240 GUI layout, shiny and
alternate-form controls, missing custom artwork, and the Dex after a real resource
reload. The optional-map image is visibly labeled as a CI-only interface fixture;
its permission inputs are synthetic and it does not prove a Xaero integration.

Headless unit and dedicated-server checks have **logs/results and no screenshot**.
Client captures do not serve as evidence of those separate checks. If a client fails
before capture, the manifest says that no screenshot completed. Earlier artifacts
remain evidence of their own runs, not of a later corrected build.

The allowlist excludes worlds, player saves, accounts, downloaded dependencies,
resource-pack archives, source textures and arbitrary pack overrides. Only disposable
synthetic player records appear in the test assertions. A baseline evidence snapshot
is uploaded before the optional broader attempt, then consolidated under the same
artifact name when that attempt finishes.

## Targeted coexistence and broader pack attempt

The required third client phase adds the exact public Cobbledex 2.32.18, optimizer
beta.2 and EMI 1.1.24 binaries after checking SHA-256. It checks their loaded IDs and
versions. These dependencies exist only in the CI smoke runtime; they are not product
requirements. A passing report is required before claiming live coexistence.

A separately reported, bounded attempt reconstructs a public Unyielding 1.0.14-derived
standalone configuration. It omits the replaced old Cobbledex, the unavailable
EMIAccelerator reference, and the original required Unyielding companion whose
exact public pin returned HTTP 403. The companion's progression, utilities and
content are outside coverage; it is not optional in the original pack. Every
omission or substitution is recorded in `build/fullpack-provenance.json`.
The pinned development classpath provides Cobblemon
and Kotlin for Forge; the latter differs from the pack's pin. Downloaded pack files
remain ephemeral and are not uploaded. The fixture uses a disposable flat world,
software OpenGL and a requested 3 GiB dedicated bootstrap, followed only after its
clean shutdown by a 10 GiB client/integrated-server JVM. Earlier simultaneous
client requests were 6 GiB through Run14 and 8 GiB in Run15. A passing run is not the
user's live-world/GPU benchmark. A failed preparation or runtime attempt remains
explicitly reported and does not become a full-pack success because the baseline passed.

Current continuations record effective JVM heap sizes and bounded numeric host/RSS
samples. World join, loaded-resource readiness and native progress have separate
observations/deadlines. Native NeoOrigins setup, when exercised, is a separately
labeled synthetic-player UI flow after those gates. An actual failure framebuffer
is labeled as diagnostic evidence and cannot turn failed checks into a pass.
The sequential continuation copies only its closed disposable world into the
client's native Quick Play singleplayer folder. It requires distinct integrated
data and current-phase seed/connection reports. This supplements dedicated evidence;
it does not prove a successful broader client connection to a separate server.

Startup consent is separate from world/data readiness. The CI-only helper can
continue the single observed, SHA-pinned Drippy metadata warning through NeoForge's
existing visible Proceed button after capturing that screen. It rejects loading
errors, additional warnings and changed artifacts. If the precise native
experimental-world backup confirmation appears for `unyielding-dex-ci`, a separate
helper captures it before invoking **Create Backup and Load**. It does not handle
other world warnings or alter saved flags directly. Reports distinguish a requested
native callback and observed screen transition from successful world loading; these
startup images are not passing Dex evidence or proof that a backup succeeded.

## Remaining full-pack/manual checks

- Real Unyielding join FPS/frametimes and Dex-open responsiveness with all mods/resources.
- Visual compatibility with the user's shaders, custom posers and GPU.
- Broader live-pack coexistence beyond the exact targeted CI combination.
- A concrete Xaero adapter; only an optional interface is supplied here.
- Native progress on servers replacing/suppressing Cobblemon's normal sync.
- Locales, narrator/controller experience and extreme GUI/window settings.

No live or TEST instance has been changed. Unknown data and unsupported mechanics are
labeled; no encounter percentages are inferred. Follow-up checks should resolve a
specific remaining risk rather than repeatedly rerun already-passing unit tests.
