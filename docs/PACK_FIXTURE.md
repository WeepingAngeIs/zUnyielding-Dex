# Public Unyielding-derived CI fixture

`scripts/prepare-pack-fixture.py` is a GitHub Actions-only preparation step. It does
not build or launch the game. Run it after the baseline dependencies have resolved:

```sh
python3 scripts/prepare-pack-fixture.py
```

It returns zero only when preparation is complete and sets `runtime_ready: true`
in `build/fullpack-provenance.json`. A preparation failure is an explicit failed or
blocked attempt, not a passing full-pack result. The runtime launcher must check the
return code and this flag before using the staged files.

## Source and explicit differences

The public source is [Cobblemon Unyielding 1.0.14, file 9606006](https://www.curseforge.com/minecraft/modpacks/cobblemon-unyielding/files/9606006),
project 1725404. The preparer resolves that published archive through the public
Curse Maven project/file interface and requires its SHA-256 to match the supplied
reference: `e8ca8063be848a7e7658eb7bc8cd0dc08da06cf5b8e33f7fe7e3ddac23f5e0a0`.

This is an **Unyielding-derived standalone replacement fixture**, not an exact
reproduction of the user's current installation or supplied 1.0.15 archive:

- EMIAccelerator project 1542062/file 8443308 is explicitly omitted because its
  pinned official project/file pages are unavailable.
- Original CobbleDex project 1458447/file 9396631 is explicitly omitted for the
  standalone replacement profile. Its own full-roster generation would measure a
  different scenario. A separate coexistence phase uses exact public CobbleDex
  2.32.18, optimizer beta.2 and EMI.
- The [Unyielding companion mod](https://www.curseforge.com/minecraft/mc-mods/unyielding),
  project 1766517/file 9598277, is explicitly omitted after its pinned Curse Maven
  artifact returned HTTP 403 in CI run 46524123246. No alternative artifact route
  is attempted. This is a required entry in the original manifest, so the omission
  excludes its quests/progression, ranks/leaderboards, server utilities and any
  companion-provided content or assets from coverage. It is justified only for the
  narrower derived Dex workload, not as evidence that the original pack works
  without its companion.
- Cobblemon 1.8.4 is supplied by the already-pinned development classpath, avoiding
  a duplicate mod. Its resolved bytes and metadata are recorded.
- Kotlin for Forge is likewise supplied by the development classpath. This is a
  disclosed **5.12.0 to 5.13.0 substitution**, not a same-version deduplication.
- The runtime fixture supplies a localhost-only disposable world, reduced view and
  simulation distances, controlled GUI/window settings and independent cache paths.
- Original account, server-list, user options, keybinding, save and cache data are
  excluded. Every excluded override path is recorded without its contents. Only
  the original resource-pack order is retained from Default Options.
- Shader archives are retained on the client, but shaders are explicitly disabled
  for the software-OpenGL fixture. The supplied pack already disables Iris shaders.

Other required unresolved artifacts fail preparation. They are never silently
omitted. Metadata declaring CLIENT dependencies is not treated as proof that a
NeoForge mod is physically client-only; dedicated-server linkage failures remain
possible and must be reported by the runtime phase.

The companion's [official dependent list](https://legacy.curseforge.com/minecraft/mc-mods/unyielding/relations/dependents)
listed only the source modpack when inspected. Read-only metadata inspection of
the other three retained artifacts by the same author, byte-matched to run
46524123246's hashes, found no dependency on that companion: UwU Dimension
1796341/9605640, Upside Down Zones/Mimic 1767985/9600164 and Chat Faces
1799854/9585462. This is not exhaustive proof about all retained mods or implicit
class references. Actual NeoForge server/client startup must still succeed; any
missing dependency or linkage error blocks runtime verification and must not be
silently worked around by dropping another mod.

## Staging and privacy

Pack-only continuations explicitly resolve the smoke runtime configuration before
inspecting provided dependencies. Run 46525299425 exposed that compilation alone
does not fetch runtime-only Kotlin for Forge after Gradle cache cleanup. That run
stopped during preparation, before any pack runtime or new screenshot.

- Mod JARs: `build/fullpack-mods/*.jar`.
- Isolated game directories: `run-fullpack-server` and `run-fullpack-client`.
- Intermediate public downloads: `build/fullpack-downloads`.
- **The only evidence artifact from preparation:** `build/fullpack-provenance.json`.

The JSON records public coordinates/source URLs, resolved hashes and mod versions,
explicit omissions, baseline substitutions, safe extraction hashes and failures.
It contains no image/audio/pack bytes, account values, server lists or credentials.
Legitimate Jar-in-Jar aggregate libraries, including Kotlin for Forge's all-in-one
distribution, are inspected without extraction or execution. Their declared embedded
coordinates, versions, sizes, hashes and any nested mod identities are recorded.
Embedded versions describe the downloaded packaging; they are not inferred from
the separately declared compile-time dependency versions.
Do not commit or upload the staged JARs, original overrides, packs, game directories
or caches. Public downloads remain ephemeral runtime inputs.

The client launcher must include `resourcePacks:` followed by the JSON serialization
of the provenance report's `resource_pack_order` when it generates controlled client
options. The Global Packs relative directory policy is retained, including loading
the pack's resource directories as datapacks. Resource filenames explicitly used
by the verified source's enabled-pack list are preserved.
The fifth manifest resource pack, Fresh Animations: Player Extension
(`1281029/8245230`), retains its official `FA+Player-v1.1.zip` filename but is not
added to the enabled order. The selected More Cosmetics archive already comes
from the original overrides under its selected filename.
Every selected `file/...` ID must resolve to a staged client resource pack or
preparation fails explicitly. Builtin/generated IDs are listed as requiring actual
runtime confirmation. Other original filenames are retained when provided by a
safe Content-Disposition or final public download URL.

## Bounds and interpretation

Preparation has an eight-minute maximum, at most eight download workers, a 512 MiB
per-download limit and a 4 GiB aggregate transfer limit. It additionally stops by
30 minutes after `.ci-verification-start`, reserving five minutes in the overall
35-minute job for cleanup and evidence. It rejects unsafe paths, symbolic links,
encrypted entries, unexpected source hashes and duplicate staging targets.

The standard GitHub-hosted runner and software renderer do not reproduce the user's
GPU, live world or full server load. Report cold/warm timings as results for this
named derived fixture; preparation success alone is not gameplay verification.
