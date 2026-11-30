# Verification scope

A check is verified only when the corresponding **Test build** run/report passes.
This checklist and successful compilation alone are not in-game evidence.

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

Each continued verification run collects original in-game PNG captures, scoped JSON
results, unit XML and process logs in **`unyielding-dex-evidence-<commit>`**. Its
`EVIDENCE.json` and `README.md` identify the exact commit, run, same-job JAR hash,
scenario and scope. Captures are copied without editing. The runtime uses the
ModDevGradle development classpath compiled at that commit; the delivery JAR excludes
the CI fixture.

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
standalone configuration. It omits the replaced old Cobbledex and the unavailable
EMIAccelerator reference, and records every other omission or substitution in
`build/fullpack-provenance.json`. The pinned development classpath provides Cobblemon
and Kotlin for Forge; the latter differs from the pack's pin. Downloaded pack files
remain ephemeral and are not uploaded. The fixture uses a disposable flat world,
software OpenGL, a 3 GiB server and a 6 GiB client, so even a passing run is not the
user's live-world/GPU benchmark. A failed preparation or runtime attempt remains
explicitly reported and does not become a full-pack success because the baseline passed.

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
