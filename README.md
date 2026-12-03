# Unyielding Dex

A standalone Cobblemon Pokédex for Minecraft **1.21.1 NeoForge**, built for Anya's
Cobblemon Unyielding and usable in other packs with the supported Cobblemon version.

## Test build scope

Target: **Cobblemon 1.8.4**, **NeoForge 21.1.249**, Java 21. Cobblemon and its own
Kotlin for Forge dependency are required. No Cobbledex, Cobbledex Optimizer, EMI,
JEI, REI or map mod is required.

- Search translated names, namespaced species IDs or national Dex numbers.
- Filter by type (including alternate forms), native collection progress, or
  server-loaded biome IDs and `#namespace:tag` membership.
- Browse bounded pages with only visible row widgets and portrait requests.
- Preview standard/alternate forms and normal/shiny variants.
- Read the active server world-spawn conditions through an optional protocol.
  The default server policy only shares these for species already seen/owned.
- Reuse a bounded, versioned portrait cache across opening, joining and restarting.
- Optional map interface uses the same portrait service and defaults to denying
  markers without explicit visibility evidence. **No live Xaero adapter is shipped.**

The current test candidate is **unyielding-dex-0.1.0-test.3.jar**, built in
[Run31](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46947955318).
[Run35](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46956642067)
passed the focused packaged-client world-visibility check at GUI2 and compact
GUI3 with native controls and a real dedicated TCP join. See the
[exact candidate, original images and scope](docs/WORLD_VISIBILITY_VERIFICATION.md).
The prior header fix is retained; [cache recovery](docs/CACHE_RECOVERY_VERIFICATION.md)
remains attributed to Run30/test.2 with byte-identical non-UI code in test.3.

[Run36](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/47011241489)
then passed the single uncovered [clean client restart cache check](docs/CACHE_RESTART_VERIFICATION.md)
using that exact unchanged JAR: the restarted JVM displayed the same native
Bulbasaur with an actual disk hit, three retained visible-page cache hits, zero
new portrait renders and zero writes. Both client processes exited normally;
the client directory and all three cache-file contents were retained unchanged.

[Run37](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/47015714507)
passed the single uncovered [compact native search/type sequence](docs/SEARCH_FILTER_VERIFICATION.md)
on that same unchanged JAR: `char` narrowed 1,109 species to 7, clicking Type bug
left Charjabug, clearing Search retained 99 bug matches, and Shift-clicking Type
all restored every original ID/order. Native inputs and unchanged unrelated
controls/progress were independently observed; four original filter frames were
visually inspected. No product change was needed.

[Run38](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/47031642234)
passed the single uncovered [native Seen-to-Caught transition](docs/PROGRESS_FILTER_VERIFICATION.md)
on that same unchanged JAR at compact GUI3. With explicit synthetic server-side
journal setup, Seen showed Bulbasaur and Eevee; the native Caught click left only
Eevee. All 1,109 species' native knowledge values stayed unchanged on client and
server, and Close returned to the same TCP world. Two original target frames
were visually inspected. This covers native filtering and sync with controlled
fixture state, not catch mechanics or a private collection.

The [consolidated evidence artifact](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/47031642234/artifacts/15684536016)
contains 13 Run38 originals and 502 originals across the retained batch. All 1,001
files from the previous Run37 artifact are preserved byte-for-byte, including
earlier passing and incomplete attempts with their original identities. The
visibility/header, warm-restart, search/type and corrupt-cache matrices were not repeated. Headless checks
have separate logs/results and no screenshots. Exact live-pack parity is still
limited by documented missing inputs. The
[earlier development-launcher results](docs/RESULTS.md) and
[verification method](docs/VERIFICATION.md) retain their narrower original scope;
they are not relabeled as packaged-client or complete live-pack proof.

## Controls

Open with **Ctrl+J**, configurable in Minecraft **Options → Controls → Unyielding Dex**,
or the client command `/unyieldingdex`. The old optimizer's controls are separate.

Tab/Shift+Tab navigate controls; Enter/Space activate buttons. Ctrl+F focuses search.
Page Up/Down changes the results page; Ctrl+Page Up/Down scrolls conditions. The mouse
wheel scrolls the panel under it. Shift-click the type button to cycle backwards.
Escape closes the Dex. **Pause art** pauses new artwork work while keeping ready
portraits. `/unyieldingdex status` reports local cache/render counters.

## Data sources

| Information | Source and meaning |
| --- | --- |
| Species, forms, types, names | Cobblemon's loaded registry, including namespaced additions |
| Seen / caught | Cobblemon's server-synced native Pokédex manager; `OWNED` is displayed as caught/owned. Until a native full sync is observed, progress is unknown. No progress is awarded or modified. |
| Spawn rules | The server's active Cobblemon world-spawn pool, including regular and herd entries |
| Biome filter | Resolved biome IDs or a tag expanded against the actual server biome registry |
| Time, weather, dimensions and extra conditions | Recognized native fields; unsupported conditions remain explicitly partial/unknown |
| Weights | Relative configured weights, **never encounter percentages** |
| Other obtainment | Not inferred. Raids, quests, custom spawners and scripts can provide other sources. |

On a server without Unyielding Dex, the client can still browse its native species
registry, portraits and synced progress. Server spawn conditions and biome filtering
are unknown/unavailable. Client resource-pack JSON is never presented as active
server spawn data. A server data reload invalidates the index and session results.

Server settings use the normal per-world `unyieldingdex-server.toml`:
`shareSpawnConditions` and `spawnConditionsRequireSeen`, both true by default.
Requests are read-only, bounded and rate-limited.

## Portraits and cache

Installed Cobblemon profile/portrait sprites are preferred. Otherwise requested
portraits are captured from locally installed models and resource packs. Missing or
unsupported art has a placeholder. This repository bundles no Pokémon artwork.

Cache: `<game directory>/cache/unyieldingdex/v1`. It never reads, modifies or migrates
Cobbledex/optimizer cache files. Keys include the species namespace, form, aspects,
shiny state, relevant resolved assets, effective resource-pack overrides, code/renderer
version and render parameters. Unrelated pack changes do not invalidate identical art.
Entries are checksummed, versioned and atomically published; partial/corrupt data is
not used as a ready portrait.

Defaults: 96×96 portraits, 128 resident textures, 256 MiB managed disk space, 64 pending
requests, one I/O worker, at most one new model capture job per 100 ms, and 90-day disk age.
Each job frames the visible artwork with transparent margins and at most two native
draws (the second is a smaller retry only if an oversized form touches the capture edge).
Memory/disk limits are configurable in `unyieldingdex-client.toml`. A capture-frequency
limit is not a guarantee about the duration of a heavy model render on every GPU.
Reload cancels generation, pauses capture and re-resolves requested assets. Unchanged
disk identities remain reusable. There is no roster-wide capture on join or reload.

## Coexistence and maps

The inspected **CobbleDex Sprite Optimizer 0.1.0-beta.2** explicitly requires
`cobbledex_rei_emi_jei` **2.32.18** on the client. Keep that pair together when using
the old Dex. Unyielding Dex does not make the optimizer standalone. IDs, commands,
caches and hooks are separate. A passive client-only Cobblemon sync injection observes
native progress; it does not request old Dex sprite generation.

The supplied pack includes **Xaero's Minimap**, **Xaero's World Map** and E19 icon
resources. This test build identifies that environment but does not inject icons
into Xaero. See [optional map API](docs/MAP_API.md). A concrete adapter must enforce
map/server/category/range policies and native discovery before requesting markers.

## Build

Compilation, tests and disposable runtime checks use **Test build** GitHub Actions
on a standard `ubuntu-24.04` hosted runner in this public repository. `src/smoke` is a
separate CI fixture and is excluded from the delivered JAR. Artifacts identify the
exact commit and SHA-256. See [provenance](docs/PROVENANCE.md).

No release, default-branch merge or user-instance installation is part of this work.
