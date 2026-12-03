# Exact test.3 cache reuse across a clean client restart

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
logs/results and no screenshot. This document defines the check and does not
predeclare its outcome.

Exact-input limits remain: required companion `1766517/9598277` returned HTTP
403 from the approved source; EMIAccelerator `1542062/8443308` is unavailable.
EMI itself is `1.1.24+1.21.1+neoforge`. Kotlin for Forge **5.13.0** remains the
approved substitute for **5.12.0**. The public fixture also lacks FancyMenu's
`adventure-button-normal.png` and `adventure-button-hover.png`. No replacement
artwork or new private inputs are introduced. This is neither full-pack parity
nor legacy Cobbledex/optimizer replacement clearance.

No TEST/live/PC use, local build/game, paid runner, installation, merge or release
is authorized or performed by this scoped test.
