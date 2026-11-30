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

## Remaining full-pack/manual checks

- Real Unyielding join FPS/frametimes and Dex-open responsiveness with all mods/resources.
- Visual compatibility with the user's shaders, custom posers and GPU.
- Live coexistence of Unyielding Dex + Cobbledex 2.32.18 + optimizer beta.2.
- A concrete Xaero adapter; only an optional interface is supplied here.
- Native progress on servers replacing/suppressing Cobblemon's normal sync.
- Locales, narrator/controller experience and extreme GUI/window settings.

No live or TEST instance has been changed. Unknown data and unsupported mechanics are
labeled; no encounter percentages are inferred. Follow-up checks should resolve a
specific remaining risk rather than repeatedly rerun already-passing unit tests.
