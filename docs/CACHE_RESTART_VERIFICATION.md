# Exact test.3 cache reuse across a clean client restart

## Result: Run36 passed

[Run36](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/47011241489)
passed this single previously uncovered path at verification commit
`a194f8d2d6c4c315d2577dcdd34e34c2f49a862b`. The packaged test.3 JAR below is
unchanged. Product build jobs were skipped; only the separate verification probe
was compiled. The job used a standard free `ubuntu-24.04` GitHub-hosted runner.

| Observation | Seed client JVM | Restarted client JVM |
| --- | --- | --- |
| Process ID | 2687 | 3468 |
| Actual dedicated-server login sequence | 1 | 2 |
| Selected native Bulbasaur | READY | READY |
| Target handle reports a disk hit | false | **true** |
| Persistent-cache hits / misses | 0 / 3 | **3 / 0** |
| Native portrait renders / cache writes | 3 / 3 | **0 / 0** |
| Corrupt entries / missing art | 0 / 0 | **0 / 0** |
| Retained entries / total bytes | 3 / 14,359 | 3 / 14,359 |
| Normal client exit, externally observed | 0, no termination signal | 0, no termination signal |

The three entries are the product's normal visible first page. Bulbasaur is the
single selected/asserted target; no full-roster or form matrix was requested.
Its key remained
`ace41c36eabe65e70b70e56dcf7429121030a5a68ad9ca773589fb6cd815242a`.
Its 3,238-byte disk entry retained SHA-256
`99d26b793bc3c7a0a0792ec5909bf84c360d845c66dccde11bc70e035b40248f`.
All three cache files remained byte-identical through both clean shutdowns.

Both processes reused the same disposable client directory, launcher arguments
and selected/active resource-pack stack. The launcher did not reprepare the
fixture or modify/copy cache entries. The same dedicated server (PID 3134)
independently observed the first disconnect and the second TCP login. Both Dex
openings used native Ctrl+J; both Close actions were real XTest mouse hits with
matching focus/pointer acknowledgments. After Close, the probe requested normal
shutdown through `Minecraft.stop()`; this does **not** claim a native title-menu
Quit click. The server subsequently stopped normally with exit code 0.

The seed client recorded 49 passing assertion records (43 distinct names), the
warm client 67 (47 distinct names), and the final server report 18 passing records.
Native collection status stayed UNSEEN and spawn information stayed HIDDEN.
Both original model frames are 1024 x 768 at GUI3. No normal/compact UI, header,
resource-reload or corrupt-cache matrix was repeated. Runtime/probe durations
include launch, joining, observation waits and shutdown; they are not isolated
cache-performance benchmarks.

### Original evidence and attribution

The [single consolidated evidence artifact](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/47011241489/artifacts/15676076112)
is named
`unyielding-dex-production-evidence-a194f8d2d6c4c315d2577dcdd34e34c2f49a862b`.
Its original ZIP is 155,316,563 bytes with SHA-256
`2091e95b3c21ca7f5cc0c97bf7dfbdc2d480600601da4b2657b24bb44737072a`.

| Original capture in that artifact | Scenario | SHA-256 |
| --- | --- | --- |
| `runtime/restart-seed/production-warm-cache-seed-model.png` | Native Bulbasaur rendered and cached before the first clean shutdown | `b582c9c0bafcf9a022e37ad1be3a3f2e96013273530bba29ccbed8b353af1e80` |
| `runtime/production-warm-cache-warm-model.png` | Same entry displayed after a new client JVM read the retained disk cache | `ed260087db90f15e22de8be8e7507a8e945dcf205bb0b449e027a63bdb1ff72b` |

These are unmodified in-game framebuffers from Run36, verification commit
`a194f8d2d6c4c315d2577dcdd34e34c2f49a862b`, using the exact frozen test.3 JAR.
They were visually inspected and show the rendered target in both processes.
Screenshots alone do not establish disk reuse: the matching
`production-client.json`, `production-cache-restart-seed.json`,
`production-cache-restart-warm.json`, clean-exit receipts and
`current/build/production/runtime.json` supply the per-handle hit, persistent
counters, file digests, distinct PIDs and normal exit observations. Seed reports
are under `runtime/restart-seed/`; warm/final reports are under `runtime/`.
Process, cache-integrity and dedicated-server assertions are headless evidence
with logs/results and no screenshot of their own.

Read-only artifact audit verified all 950 indexed payload hashes and all 875
Run35 ZIP members preserved byte-for-byte. The new ZIP has 952 members, 75 current
payloads, 20 Run36 originals and 474 originals across the retained batch. Its other
current captures are actual startup/onboarding prerequisites, labeled by phase;
they are not a repeated loader or UI acceptance matrix. Collection and audit
errors were both empty. Run35/test.3 world visibility/header coverage and
Run30/test.2 cache-recovery coverage retain their original identities. No product
change or further hosted run was needed after this pass.

## Reconciled gap

The authorized branch was idle at documentation checkpoint
`e178b367a74e4f286bafb5435660d69d272f21ea`, with Run35 the latest completed run.
Run35 directly proves packaged test.3 world visibility, native controls and the
retained FancyMenu header. Its reports explicitly exclude a restart matrix.
Run30 directly proves one corrupted-entry recovery on test.2. The hosted
archive comparison proves the non-UI entries are unchanged in test.3, but is
headless and does not establish a restarted test.3 JVM reading its own cache.
Older direct restart evidence used a development launcher and its original
candidate. These results remain separately attributed and are not rerun.

## Frozen candidate and environment

- File: `unyielding-dex-0.1.0-test.3.jar`, 134,401 bytes.
- SHA-256: `00da2c3e83ea5e8c1fc58afb062a2b8310a52a9748eb5f254c965096ab75b9c6`.
- Product commit: `390529eae6c8ff709577ae66232eef4343faead2`.
- Build Run31: `46947955318`, artifact `15642741517`.
- Minecraft 1.21.1, NeoForge 21.1.249, Java 21, Cobblemon 1.8.4+1.21.1.
- Same approved public Unyielding 1.0.14-derived fixture, both Drippy 3.1.5 JARs,
  FancyMenu 3.9.12, original resource-pack order and ordinary native assets.
- Only `work/unyielding-dex-0.1.0`, standard free `ubuntu-24.04` GitHub-hosted
  Actions and disposable client/server directories.

The production job downloads the frozen Run31 artifact and compiles only the
separate probe. No product source, dependency, cache policy or rendering change
is proposed by this verification.

## One selected path

The `warm-cache-restart` profile uses GUI3 saved before the first client starts;
it does not perform a size/header/scroll matrix. The same dedicated server stays
running while two client JVMs sequentially use the same disposable client data.

1. Begin with the existing fresh fixture and no Dex cache. Join the actual
   loopback dedicated server through the installed release launcher. Native
   Ctrl+J opens the real packaged Dex.
2. Observe its initially selected native Bulbasaur reach READY. Wait for bounded
   portrait work and writes to settle. Inspect its actual product-owned handle,
   cache key, versioned checksum envelope, file digest and normal-render/write
   counters. Other rows the product normally displays may populate their own
   entries; their incidental presence is recorded without a roster-wide request.
3. Capture the original seed model framebuffer. Use a real XTest mouse hit on
   Dex Close. The probe then calls `Minecraft.stop()`, the game's normal shutdown
   path. This is not a native title-menu Quit click claim. The external launcher
   must observe process exit code 0 without sending a termination signal and
   verify the retained cache bytes. The server must observe zero connected players.
4. Preserve the first JVM's original evidence under `runtime/restart-seed/`.
   Launch a distinct client JVM with the same game directory and launcher inputs;
   do not prepare another fixture, reset options, delete or copy cache entries,
   change resources, inject faults or restart the server.
5. Rejoin the same server and require its second independent login receipt.
   Open Dex with native Ctrl+J. The target must become READY with its actual
   handle's `diskHit` flag, positive persistent-cache hit counters, the same key
   and file digest, and unchanged selected/active resource-pack stacks.
6. Require zero native rerenders, zero cache writes, zero corruption and no new
   missing art in the warm JVM. Capture its actual model framebuffer, native
   Close, and independently observe the second normal process exit. Confirm all
   owned cache-file contents remain unchanged. A file merely existing is not a pass.

Any failed seed, nonzero/forced exit, changed key/file/resource stack, stale
server receipt, missing texture or fallback render fails this focused path.
Runtime, host memory, file size/count and artifact collection budgets stay bounded.

## Evidence and scope

The principal originals are `production-warm-cache-seed-model.png` and
`production-warm-cache-warm-model.png`. Their client JSON reports and the
`production-cache-restart-*` receipts bind candidate, commit, run, PID, phase and
cache observations. Screenshots demonstrate the displayed result; direct disk
reuse comes from independent per-handle/cache telemetry and process receipts.
The collector preserves original bytes and includes no cache PNG payloads,
worlds, player files, private configs, downloaded mod/resource archives or secrets.

The prior Run35 cumulative artifact (`15645494384`) is retained by exact metadata
and payload hashes, preserving its world-visibility/header originals and Run30
cache recovery. Early-window and prior UI/cache matrices are not repeated as
new acceptance checks. Any incidental startup images retain their actual phase.
Dedicated-server, process-exit and file-integrity checks are headless; they have
logs/results and no screenshot. The method above was fixed before Run36; its
observed result and immutable originals are recorded at the top of this document.

Exact-input limits remain: required companion `1766517/9598277` returned HTTP
403 from the approved source; EMIAccelerator `1542062/8443308` is unavailable.
EMI itself is `1.1.24+1.21.1+neoforge`. Kotlin for Forge **5.13.0** remains the
approved substitute for **5.12.0**. The public fixture also lacks FancyMenu's
`adventure-button-normal.png` and `adventure-button-hover.png`. No replacement
artwork or new private inputs are introduced. This is neither full-pack parity
nor legacy Cobbledex/optimizer replacement clearance.

No TEST/live/PC use, local build/game, paid runner, installation, merge or release
is authorized or performed by this scoped test.
