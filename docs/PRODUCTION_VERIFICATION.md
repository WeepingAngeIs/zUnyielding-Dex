# Production entrypoint verification

This continuation closes one specific coverage gap: launching the **exact packaged
Dex JAR through an installed NeoForge client**, with the original early-window
provider and FancyMenu present. The previous completed tests remain useful and
are reused; a new workflow or this document is not itself a passing result.

The work stays on `work/unyielding-dex-0.1.0` in
[`WeepingAngeIs/zUnyielding-Dex`](https://github.com/WeepingAngeIs/zUnyielding-Dex).
Only a disposable fixture on the standard free GitHub-hosted runner is used.
There is no live/Windows TEST installation, local game test, default-branch merge,
publication, release, paid runner or private source-pack input.

## Exact delivery identity and the previous coverage gap

| Item | Exact identity |
| --- | --- |
| Product | `unyielding-dex-0.1.0-test.1.jar` |
| Product size | 133,738 bytes |
| Product SHA-256 | `5c0e8a64c011447171cb7758726040e1a27b4472eb61559fd511518e492f3e2f` |
| Original build commit | `d23e05f40d65e6bd15282dae5410d0d1b2cbc858` |
| Original test-JAR artifact | [15428610715](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46521807630/artifacts/15428610715) |
| Required Minecraft / NeoForge / Java | `1.21.1` / `21.1.249` / `21` |
| Reused completed broader run | [46550701621](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46550701621) |
| Reused broader commit | `4ba329415f888a137bed17aa7562ba8c97353b96` |
| Reused broader artifact | [15440794305](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46550701621/artifacts/15440794305) |

Run17 used the ModDevGradle development entrypoint. Its broader client required
`FMLEnvironment.production=true`, while its observed
`FMLLoader.isProduction=false` still correctly identified a development launch.
Its original `runtime_loading`, `fullpack_launch_mode` and topology fields remain
unchanged in the retained manifest. Passing those checks and reproducing the JAR
checksum did not prove that an installed client loaded that packaged JAR.

The new attempt must observe both production flags as true, identify the actual
product class origin, and hash the installed product artifact. It must use the
retail `forgeclient`/`forgeserver` entrypoints and a separately packaged CI probe.
The probe is excluded from the delivery JAR and cannot substitute a development
directory or a direct screen constructor for the user's normal Dex opener.

## Public fixture and exact gaps

The approved fixture derives from public Unyielding **1.0.14**, CurseForge project
`1725404`, file `9606006`, archive SHA-256
`e8ca8063be848a7e7658eb7bc8cd0dc08da06cf5b8e33f7fe7e3ddac23f5e0a0`.
[PACK_FIXTURE.md](PACK_FIXTURE.md) records its existing reviewed provenance,
side-placement decisions and limitations. The production preparer records its
actual current result separately in `build/production-provenance.json`.

These exact-input limitations remain explicit:

- The original Unyielding companion, project `1766517`, file `9598277`, returned
  HTTP 403 through the approved artifact provider. It is required by the original
  pack. Its omission defines the derived Dex fixture; it does not make it optional
  for the original pack. There is no alternate-route download bypass.
- EMIAccelerator, project `1542062`, file `8443308`, is unavailable at the exact
  original pin. This is distinct from EMI itself and does not introduce a recipe
  viewer dependency into the Dex.
- Original Cobbledex, project `1458447`, file `9396631`, is omitted for the existing
  standalone replacement fixture. Earlier targeted Cobbledex/optimizer/EMI
  coexistence remains separately attributed to its actual completed run.
- Cobblemon **1.8.4** and Kotlin for Forge **5.13** are the verified supplied
  dependencies; KFF 5.13 substitutes the source pack's 5.12. Actual installed
  artifact hashes, versions and side sets must appear in production provenance.
- Anya's ordinary GUI scale and window resolution have not been independently
  confirmed. A disposable CI setting must be labeled as such. The previous normal
  fixture used GUI scale 2 at 1000 × 700; its compact diagnostic used GUI scale 3
  at 960 × 720. Neither is evidence of her personal setting.

No exact original-pack/private-installation parity is claimed while these inputs
are missing. Resource packs are loaded from the approved local fixture but their
archives, textures, models and extracted artwork are not uploaded as evidence.

## Both Drippy artifacts and FancyMenu remain in the baseline

The following exact public artifacts were independently read and hashed during
source inspection. Those reads were not game tests or a local build.

| Artifact | Project / file | Declared version | Bytes | SHA-256 |
| --- | --- | --- | --- | --- |
| Drippy Early Loading Module | `1390924/8552908` | `3.1.5` | 133,978 | `7ea6fd30ccb87a6532c66af5472e7d8dccd1d66da944081fda8050701e232870` |
| Drippy Loading Screen | `511770/8552907` | `3.1.5` | 168,632 | `f1fcb6cf3cbc7a6055fed0912bf284a7c455a0830de42460943fc5e130072759` |
| FancyMenu | `367706/8752297` | `3.9.12` | 25,912,346 | `fd0f446c22bb42a0a3ac5cbdcb614abcba5a70f99e2a0cda6556a8efad2859a5` |

Primary published inputs:
[Drippy Early](https://www.curseforge.com/minecraft/mc-mods/drippy-early-loading-module/files/8552908),
[Drippy Loading Screen](https://www.curseforge.com/minecraft/mc-mods/drippy-loading-screen/files/8552907),
[FancyMenu](https://www.curseforge.com/minecraft/mc-mods/fancymenu/files/8752297).

The original public-pack `config/fml.toml` has SHA-256
`193037e1e6e973f79227f021ce47e09994752eadd28ad3867ccf08ef571086c2`
and selects `earlyWindowProvider = "drippy_early_window"`. The production fixture
must retain that original file. The previous development-only change to
`fmlearlywindow` is not accepted as the production baseline. Removing either
Drippy artifact, turning off FancyMenu, substituting another provider or spoofing
the OpenGL version would change the question being tested.

### Why the early module has no ordinary mod ID

The exact early module declares these service providers:

| Service | Provider |
| --- | --- |
| `net.neoforged.neoforgespi.earlywindow.GraphicsBootstrapper` | `de.keksuccino.drippyloadingscreen.earlywindow.bootstrap.DrippyEarlyWindowBootstrapper` |
| `net.neoforged.neoforgespi.earlywindow.ImmediateWindowProvider` | `de.keksuccino.drippyloadingscreen.earlywindow.window.DrippyEarlyWindowProvider` |

It is an early service module without an ordinary top-level game-mod descriptor.
FML's `TransformerDiscovererConstants` explicitly recognizes both service types
for the `SERVICE` module layer. `ModDirTransformerDiscoverer` scans the actual
mods directory before calling `ImmediateWindowHandler.load`. This supports the
normal installed service-discovery route; it is not a reason to remove the JAR
or invent an ordinary mod identity.

The author's matching **3.1.5** source is preserved at
[`40e343c75a767ab1b887c52e09fa675edfb96e04`](https://github.com/Keksuccino/Drippy-Loading-Screen/tree/40e343c75a767ab1b887c52e09fa675edfb96e04).
Its [bootstrapper](https://github.com/Keksuccino/Drippy-Loading-Screen/blob/40e343c75a767ab1b887c52e09fa675edfb96e04/earlywindow/src/main/java/de/keksuccino/drippyloadingscreen/earlywindow/bootstrap/DrippyEarlyWindowBootstrapper.java)
selects `drippy_early_window` from the ordinary `fmlearlywindow` default when early
window control is enabled, and preserves other user-selected provider names.
Its [version declaration](https://github.com/Keksuccino/Drippy-Loading-Screen/blob/40e343c75a767ab1b887c52e09fa675edfb96e04/gradle.properties)
matches the manifest of the exact pinned binary.

### What establishes the actual provider

The inspected exact
[FML 4.0.44 sources](https://maven.neoforged.net/releases/net/neoforged/fancymodloader/loader/4.0.44/loader-4.0.44-sources.jar)
have SHA-256
`a39fbd9043eade48193a74e1f4e672a98b83df4ff62075fef39e66e0515dbd7f`.
`ImmediateWindowHandler.load` logs `Loading ImmediateWindowProvider NAME`
**before** resolving the service; a missing provider becomes its dummy provider
and produces a separate failure-to-find log. A configured name, that first log,
or a familiar-looking screenshot alone therefore cannot establish which provider
actually initialized.

The separate probe reads the existing private static provider instance without
creating a second service/window. It records the instance's `name()`, actual
class, module/code origin and artifact identity where accessible, alongside
loader logs. If inspection is unavailable, that is an explicit observation gap;
the probe must not infer the instance from configuration. A module-opening option
is considered only after a concrete access failure, rather than being assumed
necessary. Original early captures are tied to this run and their real timestamps.

## Cold launch, actual input and bounded topology

The runtime begins with a fresh disposable installed game directory and no Dex
portrait cache. There is no eager roster render, warm/restart/reload matrix or
second full-cache run. The completed cache work stays in the immutable history.

The selected memory topology starts the client with a **10 GiB** heap, observes
its genuine cold title/menu phase, and then attempts a matching disposable
dedicated server with a **3 GiB** heap while the client is idle. This is a bounded
capacity choice, not a promised fit: Run17's server-ready report measured
2,720,057,432 bytes of used heap (3,221,225,472 committed minus 501,168,040 free),
approximately **2.533 GiB**, at that one point. It did not measure a server heap
peak, and it did not justify a 2 GiB server ceiling.

The launcher must record actual heap ceilings, process RSS, available memory,
swap, readiness and cleanup. Its memory/time guard can leave joined-server
coverage incomplete; terminating a process or reaching a title screen does not
turn that limitation into a passing remote connection.

For the actual Dex opener, the probe first observes a joined player with the
required native onboarding complete and no blocking screen/overlay. It writes
an entry-ready marker. `scripts/production-native-input.py` finds the actual
mapped window owned by that client Java PID, verifies X11 focus, and sends real
XTest `Control_L` + `j` press/release events. That exercises the packaged default
configurable `Ctrl+J` binding through the normal native input route.

The input acknowledgment records native events only. The probe separately has
to observe the Dex screen; an accepted XTest event is not proof that it opened.
No direct `new DexScreen`, `runtime.open()` or fabricated screen assignment is
accepted as the opener. If the XTest library, focus, native key binding, server
join or required inputs are unavailable, the corresponding coverage is
missing/incomplete rather than simulated.

## Original screenshots and consolidated evidence

One artifact, `unyielding-dex-production-evidence-<verification commit>`, contains
the following separated scopes:

| Path | Actual evidence scope |
| --- | --- |
| `early/early-*.png` | Original lossless X11 captures of the mapped game-owned window, taken before the probe handoff. Native errors and unknown stages retain their actual scope. |
| `runtime/production-*.png` | Original Minecraft framebuffer captures from the separate probe: later loading/menu/FancyMenu, Dex header and controls, selected rendered model, and any actually reached failure scenario. |
| `runtime/production-client.json` | Actual client checks, production flags/class origins, GUI/window dimensions, scene/overlay identity, native entry observation, and exact capture scenarios. |
| `runtime/production-server.json` | Actual dedicated-server observations and checks; **headless, no screenshot**. |
| `current/build/production/` | Original launcher/preparation/input/resource reports and bounded log snapshots, including the early-capture index. |
| `current/build/production-provenance.json` | Exact public fixture inputs, substitutions, gaps, side placement and original early-provider configuration identity. |
| `historical/run-46550701621/` | All 91 original files from the completed Run17 artifact, byte-for-byte, including its 45 images and original nested Run6/Run16 attributions. **Historical development-launcher evidence, not new production proof.** |
| `attempts/run-46810199229/` | The failed first installed-release attempt: its 17 new payloads, four original early-window captures included, plus two unchanged source metadata files. The nested Run17 copy is not duplicated. |
| `attempts/run-46811191590/` | The failed second installed-release attempt: its 13 new log/report payloads plus two unchanged source metadata files. **No new screenshot was produced.** |
| `attempts/run-46812604678/` | The incomplete third installed-release attempt: 41 new payloads, including 27 original captures, plus two unchanged source metadata files. Actual packaged product/provider identity passed; the Xaero update prompt blocked the settled-title milestone. |
| `attempts/run-46816056820/` | The incomplete fourth installed-release attempt: 50 new payloads, including 31 original startup/prompt/title captures, plus two unchanged source metadata files. Server-side TCP login passed separately; a host memory guard stopped the client before completed world/Dex evidence. |
| `attempts/run-46818320133/` | The failed fifth installed-release attempt: 55 new payloads, including 35 original captures, plus two unchanged source metadata files. Actual client TCP join and native Origins choices were observed; PauseScreen blocked the helper's final completion gate before Dex entry. |

The early capture helper uses `XGetImage` on the game-owned window itself; it
never captures the root display/desktop. It uses bounded original pixel dimensions
and writes lossless PNGs atomically without resizing, cropping, annotations,
generated imagery or source asset extraction. The capture index records time,
PID/window identity, dimensions and SHA-256. The probe records actual physical and
logical dimensions and configured/observed GUI scales when framebuffer captures
are available. Every new image is tied to the current Actions run, verification
commit and exact test-JAR identity.

`scripts/collect-production-evidence.py` builds a clean allowlisted artifact and
keeps any raw uncollected staging files outside the uploaded directory. It does
not upload resource packs, models, textures, dependency JARs, caches, config copies,
worlds, saves, credentials or user-player data. Its logs are unchanged snapshots
of the bytes read, so a snapshot can be a prefix if a process later flushes more
log output. The delivery JAR is uploaded separately.

### Reuse verification

The independently audited Run17 ZIP is **8,772,629 bytes**, SHA-256
`a0910b18d546e2b3be0ced83ed0a163990e34d87292e2929e55afa84a5e135e7`.
The Actions extracted download is checked against these independently pinned
metadata bytes before every payload in the original manifest is checked:

| Original metadata | Bytes | SHA-256 |
| --- | --- | --- |
| `EVIDENCE.json` | 69,857 | `ccf305e11db6e6ba7ffdd8498016ebfcbaba60abb18c9956079a07fc55aa6c4d` |
| `README.md` | 19,423 | `5a8d374c03939a4f3b2f3b74b8b9403bd67ed53640ee4b6cfdfc42aac8663ee8` |

All 89 manifest payload sizes/hashes and both metadata files must match. The ZIP
hash records the independent archive audit; an extracted-artifact download does
not claim a new ZIP digest. The old source manifests are never rewritten to imply
a new run, production entrypoint or test scope.

### Retained failed installed-release attempt: Run18

[Run 46810199229](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46810199229),
verification commit `8ce7b9dddd736a0d035a45de2e7b18d5cd750f04`, successfully
compiled the separate probe and prepared the public fixture and installed runtime.
Its client exited after **24.293 seconds** with a Java module-resolution error:
`minecraft` and `_1._21._1` both exported `net.minecraft.client`. The installed
launch construction had included the vanilla client archive as an additional
game module alongside NeoForge's actual production Minecraft module. This is a
failed launcher attempt, not a passing product-runtime test.

The exact product JAR had been staged and hashed, but this process did **not**
reach the client probe's product class-origin checks, settled title, later loading
overlay probe, Dex header/controls/model or dedicated-server join. Its original
runtime report marks the attempt incomplete; the Actions runtime step failed.
The log requested `drippy_early_window` and did not log a missing-provider fallback,
but the actual provider-instance/code-origin probe was not reached. That remaining
identity gap is not filled by the appearance of the early splash.

Four original game-owned-window captures were completed and hash-verified:

| Original capture | Actual observation | Elapsed from capture helper start |
| --- | --- | --- |
| `early-001.png` | Black initial native window, 1024 × 768. | 5.314 s |
| `early-002.png` | Red Mojang Studios early splash and white loading indicator, 1024 × 768. | 10.455 s |
| `early-003.png` | Same actual early splash at a later loading-indicator position. | 15.579 s |
| `early-004.png` | Same actual early splash at another loading-indicator position. | 20.652 s |

These are original early-bootstrap failure evidence. They do not show a settled
FancyMenu title or Dex, and none is a screenshot of a headless check.

The original [artifact 15570467253](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46810199229/artifacts/15570467253)
is **9,262,470 bytes**, SHA-256
`76483180a1fd7ba063fc997e836631f7e8be69c2af3df9c92fbb791eaf71bf3c`.
The next consolidated artifact accepts its exact extracted download through
`--previous-production build/previous-production-evidence`, verifies these source
metadata pins and all 17 new payload hashes, and retains those 19 files under
`attempts/run-46810199229/`:

| Original metadata | Bytes | SHA-256 |
| --- | --- | --- |
| `EVIDENCE.json` | 164,778 | `b028d366eeccc2b8ba377921b374fceeaff942eec89bda277b48c1e1d62c3e53` |
| `README.md` | 5,627 | `3b1e31c11490f072acce0923c66fc610d7cf349fad1e872fa26d73cc446ae878` |

The source metadata is retained unchanged as `source-EVIDENCE.json` and
`source-README.md`. It describes the original complete artifact, including a
nested Run17 copy that is deliberately omitted from this subset. Run17 remains
present once at the consolidated artifact's root historical path. Current capture
annotations keep Run18's run, commit, hashes and failed scope; no old PNG is
relabeled as a new retry result.

### Retained failed installed-release attempt: Run19

[Run 46811191590](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46811191590),
verification commit `c4b2ecca734adb1330f4a71cbabefded8897cb02`, again prepared the
public fixture and installed runtime successfully. It passed the preceding
duplicate-Minecraft-module failure point, but the client exited after **30.775
seconds**, before a settled title or the Java probe.

This time the loader explicitly reported that it could not find
`drippy_early_window` and disabled early-window provision. The eventual exception
stack identifies `ImmediateWindowHandler$DummyProvider` and `NoVizFallback`, with
`GLFW error 65543: GLX: Failed to create context: GLXBadFBConfig`. Both Drippy
artifacts and FancyMenu remained staged, and the window mixin stack includes
ThreatenGL. The requested provider name is not reported as successful Drippy
initialization. Further diagnosis of the service-discovery and graphics failure
belongs to a later attempt with its own actual observations.

**Run19 produced no new screenshot.** The capture helper recorded zero images and
the client never reached the probe's provider-instance/product-origin checks,
later-loader capture, settled title, Dex or dedicated-server join. Run18's four
retained early screenshots remain Run18 evidence; they cannot illustrate a visual
success or failure frame from Run19.

The original [artifact 15570819578](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46811191590/artifacts/15570819578)
is **9,781,889 bytes**, SHA-256
`a3103ca52345a6bf4dd98988d43b9f621728863f800667abeb4dc02256911ff6`.
Its 123 payload records contain the 91-file Run17 history, the 19 retained Run18
files, and 13 new Run19 report/log files. The two original top-level metadata files
have these independently verified identities:

| Original metadata | Bytes | SHA-256 |
| --- | --- | --- |
| `EVIDENCE.json` | 176,623 | `f40a79fd28b89e6f052faacd5bce047f13e4ac017a27533431e1b525aae16910` |
| `README.md` | 6,241 | `13b772a905eed1b5a4980c5806cd303278c292fdda487fd5cd7cc65791be77e5` |

The collector now accepts one independently pinned cumulative artifact through
`--previous-production build/previous-production-evidence`. For Run19 it verifies
the exact top-level metadata before copying payloads. The embedded historical
Run17 records must match the separately retained Run17 copy and are not duplicated.
Existing `attempts/run-46810199229/` files, source metadata, capture records and
scope labels keep their paths and original identities. Only Run19's 13 current
payloads are rebased into `attempts/run-46811191590/`, together with its unchanged
complete source metadata. This preserves the batch history using one previous
production-artifact download, without repeated nested copies or an additional
download step for each failed attempt.

### Retained incomplete installed-release attempt: Run20

[Run 46812604678](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46812604678),
verification commit `32620bcdf5f3725e667ddf974cadeb3be61bae83`, reached the actual
installed client and completed **23 startup checks**. Its runtime reports establish
`forgeclient`, Minecraft 1.21.1, NeoForge 21.1.249, FML 4.0.44 and Java 21, with
both production flags true and no production-property override or `MOD_CLASSES`
environment. All eight inspected product classes resolved to the exact staged
test JAR and matched its original class-resource bytes.

The actual early provider object was observed as
`de.keksuccino.drippyloadingscreen.earlywindow.window.DrippyEarlyWindowProvider`,
name `drippy_early_window`. Its physical module JAR was **133,978 bytes**, SHA-256
`7ea6fd30ccb87a6532c66af5472e7d8dccd1d66da944081fda8050701e232870`.
Both Drippy artifacts and FancyMenu passed their retained-byte checks. This is
actual provider-instance and code-origin evidence, rather than an inference from
the configuration or a familiar-looking splash.

Run20 retained **27 new original captures**:

- 24 game-owned X11 window PNGs, `early/early-001.png` through
  `early/early-024.png`, with recorded original timing, dimensions and identity.
- Two original Minecraft framebuffer PNGs,
  `runtime/production-later-loader-1.png` and `production-later-loader-2.png`,
  observed with `de.keksuccino.drippyloadingscreen.neoforge.CustomLoadingOverlay`.
- `runtime/production-stopped-current-screen.png`, showing the actual blocking
  `xaero.lib.client.gui.GuiUpdateAll` screen and a large visible FancyMenu welcome
  modal. The Minecraft loading-overlay field is `none`; that field does not
  describe FancyMenu's separate popup/modal rendering.

The framebuffer records show an actual **1024 × 768** window, **512 × 384** logical
canvas, configured GUI scale **2** and actual GUI scale **2.0**. These are observed
CI settings, not Anya's confirmed ordinary setting. The screen-transition log
briefly observed `TitleScreen` without an overlay before Xaero's update prompt
appeared; the required settled-title capture/readiness gate did not complete.
The original stopped frame shows both Xaero's out-of-date heading and FancyMenu's
welcome dialog, including its close control. A later continuation must account
for both visible prompts rather than treating a missing Minecraft loading overlay
as proof that no modal is present.

The launcher reached its cold-title deadline and stopped after **722.445 seconds**.
The client probe's final status is **incomplete**, with 23 passed startup checks
and zero failed startup checks; that partial count is not a completed flow pass.
`cold_milestone_completed` and `actual_tcp_join_observed` are both false. No
dedicated-server join, native Ctrl+J Dex entry, Dex header/control/model scenario,
or narrator/mouse-hit result passed in this run. The actual prompt and partial
startup results are retained for a later native continuation; the previously
completed portrait-cache matrix was not repeated.

The exact [artifact 15571239426](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46812604678/artifacts/15571239426)
is **15,630,751 bytes**, SHA-256
`8c6bad7d912ffd76e9b190e8c60c8a703c6a8938ad5f093e83de4edba7b0d4e1`.
Its 166 payload records comprise 91 historical Run17 files, 19 Run18 files, 15
Run19 files and 41 new Run20 files. These exact source metadata pins allow the
collector to carry the older paths forward unchanged and retain Run20's 41 new
payloads plus source metadata under `attempts/run-46812604678/`:

| Original metadata | Bytes | SHA-256 |
| --- | --- | --- |
| `EVIDENCE.json` | 256,517 | `04aa0fe19d8df75cfb7b198ca902990da43b9f35ae13d5edff9f535e04c631f0` |
| `README.md` | 15,902 | `e523f403e3c8196ff1901426bb12dab5cb0b22fc066a62a005bdab1490e40729` |

No original source manifest, screenshot or report is rewritten. Every retained
capture remains attributed to its own run and actual reached scenario; the new
annotation records both the verified startup identity and the incomplete later
coverage.

### Retained incomplete installed-release attempt: Run21

[Run 46816056820](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46816056820),
verification commit `f19fb5c0ff71ff22ddbe9b8edfabb465ebdafc04`, completed the genuine
cold-title milestone **250.36 seconds** after the runtime harness started. It
retained the exact product and both Drippy/FancyMenu baseline inputs, observed
the production runtime/provider identity, and continued the actual startup
prompts using the reviewed native handlers.

FancyMenu's visible welcome close control was invoked through its public mouse
handler, after an original screenshot. Its normal hook also requested the public
FancyMenu documentation URL and updated its own welcome option; that side effect
is recorded rather than represented as a suppressed hook or proof of a browser
opening. After the welcome modal was observed absent, the visible Xaero **No**
button callback returned to the native title. No auto-update, mod-page, changelog,
ignore-version, download or installation branch was selected. These are observed
native programmatic handlers, not independent physical mouse-hit tests.

The **31 new original captures** comprise 24 native X11 window PNGs and seven
Minecraft framebuffers: two later Drippy loading overlays, four before/after
prompt-continuation images, and `runtime/production-cold-title-original.png`.
The original welcome-before image catches a partial transition; it is not a
clear full-modal or close-X screenshot. Exact native handler metadata records
the normal dismissal, the following image shows the uncovered Xaero prompt,
and Run20 retains the earlier clear full modal. The continuation now waits for
one second of stable native geometry, GUI scale/canvas and underlying screen
before requesting this before-close capture; the existing 45-second bound remains.
The settled title was captured before its readiness marker was written. It has an
actual **1024 × 768** physical window and **639 × 480** logical canvas; configured
GUI scale is **2**, while the observed title scale is **1.6031250000000001**.
The earlier loader/prompt frames were 512 × 384 logical at actual scale 2.0.
These exact per-frame observations avoid assuming that the configured integer
always equals the effective scale. Anya's ordinary setting remains unconfirmed.

The matching installed dedicated server separately completed **15 headless checks**,
with `forgeserver`, both production flags true, the exact product JAR, and an actual
TCP login observed on the server. Its connection report records
`memory_connection=false`, `dex_reply_channel=true`, and native Bulbasaur progress
`UNSEEN`, without recording the player's identity. **There is no screenshot of
these headless server checks.** The startup/title images do not prove them.

The host memory guard then stopped stage `native_remote_join`; the runtime harness
ended after **496.112 seconds**. The latest serialized client report was still
`status="running"`, `state="connecting"`, `passed=false`, with 27 passed checks
and zero failed checks. This is an unfinished snapshot, not a completed client
result. The launcher report marks the attempt **incomplete** and the Actions runtime
step failed. Server-side TCP login and channel negotiation are retained as their
own successful observations, without being promoted to a completed client world
join, native progress readiness or Dex entry. There is no client joined-world
screenshot, Ctrl+J result or Dex header/control/model result from this run, and
the proven cache matrix was not repeated.

The exact [artifact 15573417690](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46816056820/artifacts/15573417690)
is **24,932,819 bytes**, SHA-256
`f8a39aff13562800d61d8f84f15a11b19b1363672c6f72421de54cc1fe1b8b91`.
Its 218 payload records contain 168 already retained historical/attempt files and
50 new Run21 payloads. The collector accepts its exact cumulative metadata,
preserves all existing paths/scopes, and adds the 50 originals plus two unchanged
source metadata files under `attempts/run-46816056820/`:

| Original metadata | Bytes | SHA-256 |
| --- | --- | --- |
| `EVIDENCE.json` | 367,745 | `14d90da0896b5a33069bb4a5e2fc1f43303e75aee75ef92f747f5a32061e076f` |
| `README.md` | 19,614 | `ec46f5ddfdb7c297da2bbf6a5367480710f72310be49acfcd68d9c5eb5fa1e4c` |

All 31 current capture records retain their original run, commit, hashes, scenario,
GUI dimensions and source reports. Previous images and headless observations keep
their own origins; no image is relabeled as a completed client join or Dex test.

The next hosted attempt may reserve a fixed **4 GiB additional ephemeral swap**
after this observed capacity stop. This is an adjustment to the disposable free
runner's memory backing, with the existing **10 GiB client / 3 GiB server heap
ceilings and memory/time guards unchanged**. It does not replace either Drippy
artifact, FancyMenu, the exact Dex JAR or the approved fixture. Actual pre/post
memory, free disk, swap and enabled capacity are recorded in
`current/build/production/hosted-swap.json`, and the manifest separately records
the `PRODUCTION_MEMORY_OUTCOME` step. Preparation is not claimed successful until
that run's report confirms it. The swapfile itself is never included in evidence;
this preparation is headless and has no screenshot. Run21's incomplete client
join remains unchanged in the retained history.

### Retained failed installed-release attempt: Run22

[Run 46818320133](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46818320133),
verification commit `5357fe459b8dc683c11cfbddb9fbfaffad8a1d71`, reached the genuine
cold-title milestone at **214.905 seconds** and then observed the client actually
joining its matched disposable TCP world. The explicit
`client-joined-real-tcp-server` check passed, and the client report records
`actual_tcp_join_observed=true`. This is new client-side joined-world evidence,
separate from Run21's earlier server-only login observation.

The native Origins UI selected Human and Nitwit through its visible callbacks.
The report records both native choices and `server_confirmed_completion=true`.
The client briefly had no screen, then entered `PauseScreen`; that screen remained
when the onboarding helper's final screen-clear condition timed out. The retained
generic error says completion was not confirmed, but the structured report also
preserves the already confirmed choices. These observations are kept together:
the actual selection/confirmation succeeded, while the helper's complete
onboarding-to-Dex flow did not.

The client report finished **failed**, with 28 passed checks and one failed check,
at stage `ONBOARDING`. The helper was entered through native progress/channel
readiness gates, but the explicit post-onboarding checks
`authoritative-native-progress-synchronized` and
`optional-server-channel-negotiated` were **not executed**. They are not added to
the passed-check count or inferred from the helper's partial progress. Native
Ctrl+J entry and the Dex header, controls, rendered-model and final flow checks
were also not reached.

The dedicated server separately passed all **15 headless checks**, including real
TCP login, `memory_connection=false`, and `dex_reply_channel=true`. Its native
Bulbasaur progress observation was `UNSEEN`. These are server-side reports with
**no screenshot**; they remain distinct from the failed client continuation.
The runtime harness stopped after **512.518 seconds**, with the original error
`Native joined entry did not become ready: failed`.

The **35 new original captures** comprise 24 X11 native-window images and eleven
Minecraft framebuffers: two later loading overlays, four native startup-prompt
images, a settled title, Human and Nitwit selection screens, and two PauseScreen
frames. In particular, the unchanged filename
`runtime/production-native-origin-complete.png` records an actual **PauseScreen**;
its name does not prove that the helper's final completion gate passed. The
original `production-stopped-current-screen.png` records that same blocking screen
at the failure stage. All screen class, timing and GUI metadata remain attached.

Hosted memory preparation was independently **ready**: a fixed 4 GiB file yielded
**4,194,300 KiB** of observed additional enabled swap, with the existing swap,
10 GiB client / 3 GiB server heaps and runtime guards retained. Its report and
workflow step passed preparation only. It is headless, has no screenshot and does
not turn the later failed onboarding flow into a successful game test. No cache
matrix or live/user installation was exercised.

The exact [artifact 15575151499](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46818320133/artifacts/15575151499)
is **38,052,004 bytes**, SHA-256
`b9991ba4671bfd327bba3419a779f28202c8345f711cae9261f4fbc36e6f581c`.
Its 275 payload records include 220 inherited files and 55 new Run22 files. The
collector preserves all older paths and adds the 55 originals plus two unchanged
source metadata files under `attempts/run-46818320133/`:

| Original metadata | Bytes | SHA-256 |
| --- | --- | --- |
| `EVIDENCE.json` | 497,924 | `1b2b7ce12d19a0e19e2c202dd6106f1572eb5283727571c21730bb6de056f862` |
| `README.md` | 23,468 | `dfd9bed10d0c33cc3a0f390c5a7bff69d80d6426f3378b32476ec39a76fa0c09` |

The original archive's 107,892,891 uncompressed bytes remain below the 160 MiB
collection bound. Earlier startup, prompt, headless and cache evidence remains
attributed to its original run, with no duplicate nested history or relabeled PNGs.

#### Run20 missing artwork and observed memory

Within the original Run20 artifact, `current/build/production/client.log` reports
missing FancyMenu files `config/fancymenu/assets/adventure-button-normal.png` and
`config/fancymenu/assets/adventure-button-hover.png`. Neither appears in the
2,533 public-archive override entries recorded in
`current/build/production-provenance.json`. The preparer inventories every
override before applying its copy rules; these PNG paths would be allowed. All
18 listed FancyMenu asset files were copied, including the two `adventure-ui-*.ogg`
sounds and `button.png` / `button1.png`. Of 48 FancyMenu entries, only `options.txt`
and `user_variables.db` were excluded by the existing user/state-file policy.
Thus these exact PNGs were absent from the approved archive's overrides, rather
than omitted by the asset copy rules. Their intended supplier and the reason for
their absence remain unknown; the unavailable companion must not be assumed to
provide them. No replacement artwork was invented, and complete FancyMenu
artwork coverage is not established.

`current/build/production/resources.json` recorded one Java process throughout
the client phase, a peak RSS of **14,128,464 KiB (13.47 GiB)**, and minimum host
available RAM of **1,358,968 KiB (1.30 GiB)**. At elapsed **166.903 seconds**, near
the reached title/prompt stage, available RAM was **1,694,976 KiB (1.62 GiB)** and
free swap was **3,145,636 KiB (approximately 3 GiB)**. Their combined **4.62 GiB**
would pass the existing 3.5 GiB server-start gate, while a concurrent 3 GiB server
could require substantial swap. RSS is not Java used heap, and the probe's
initial heap snapshot is not a late or peak measurement. No out-of-memory error
occurred, but no server started in this attempt, so joined capacity remains
unverified. The existing memory gate and low-memory stop remain unchanged.

### Correcting the production fixture's service-module filenames

Source and exact-artifact inspection identified a collision in the disposable
fixture naming. Drippy Early `1390924/8552908` and Mods Optimizer
`947247/7330072` have neither `module-info.class` nor `Automatic-Module-Name`.
Their old `cf-1390924-8552908.jar` and `cf-947247-7330072.jar` basenames both
derive the automatic Java module name `cf`.

The exact [SecureJarHandler 3.0.8 source archive](https://maven.neoforged.net/releases/cpw/mods/securejarhandler/3.0.8/securejarhandler-3.0.8-sources.jar)
contains the filename conversion in `cpw/mods/jarhandling/JarMetadata.java` and
the first-entry duplicate-name resolver in `cpw/mods/cl/JarModuleFinder.java`.
FML 4.0.44 already recognizes Drippy's two early-window service descriptors.
No fabricated mod descriptor or additional development classpath is needed.
The collision explains the alternating observations: Run18 showed an early
window without Mods Optimizer initialization lines, while Run19 initialized
Mods Optimizer and could not find Drippy. Neither observation alone supplied
the client probe's authoritative provider-instance hash check.

The production fixture now gives each detected early-service artifact a unique
`unyielding-fixture-p<project>-f<file>.jar` basename, preserves its exact bytes,
records its service descriptors and effective module identity, and rejects
duplicate service-module names on either runtime side. Declared module names
remain authoritative. Runtime checks find the original baseline artifacts by
their pinned project/file/size/SHA identity in the prepared provenance. This
correction is confined to disposable production staging; the old completed
development fixture and the product JAR are unchanged. Run20 subsequently
verified the actual Drippy provider instance and its exact physical JAR origin;
its later title, Dex and joined-server milestones remained incomplete at the
two first-run prompts described above.

### Bounded continuation through the observed first-run prompts

The separate production probe handles the exact Run20 FancyMenu welcome window
before Xaero's update prompt. It verifies the installed versions and inspected
native class-resource hashes, captures the original visible prompt, derives the
welcome close-X position from live public geometry, and sends one press/release
through FancyMenu's own mouse handler. It observes the window's removal before
activating Xaero's unique visible, enabled **No** button and observing the native
title transition. Each action has before/after captures, callback evidence and
a 45-second overall continuation bound.

FancyMenu's ordinary welcome-close hook requests its public documentation URL
and updates its own welcome option. The probe records that native side effect;
it does not click Open Documentation, suppress the hook, directly close a window,
write the welcome setting or replace a screen. Xaero's inspected No branch does
not update or download either map mod. These native-handler/widget activations
are labeled as programmatic, separately from the external XTest Ctrl+J Dex entry.
The settled-title report also records actual used, committed and maximum heap.

### Native focus before joining and returning to the world

Run22 exposed a fixture ordering problem: the first native focus operation was
inside the Ctrl+J helper, whose entry-ready gate required a screen-free world.
An unfocused pause therefore blocked the fixture before it could restore focus.
The continuation makes one PID-verified focus-only request after the real cold
title and another after dedicated readiness. Native ConnectScreen waits for the
second atomic acknowledgement and for Minecraft and GLFW to observe focus.
These operations send no key or mouse event and do not establish Dex entry.

Server-confirmed origin choices now advance into a separate bounded return-to-world
stage. If the exact vanilla pause menu remains, the probe captures it and can
request one further focus operation only for an actually joined, confirmed and
unfocused client. With focus observed, it invokes at most one visible native
Back to Game callback, then observes and captures the same TCP world. The cause
of the original focus loss remains unknown; `pauseOnLostFocus` is unchanged.
Only the subsequent existing native Ctrl+J operation may establish the Dex opener.

## Reading the result and simple follow-ups

A green artifact upload is not an assertion that every visual or joined-server
scenario passed. Read the actual launch/probe reports, failed checks, reached
screens and capture index. Headless checks have logs/results and no screenshot;
a client PNG from any other run or a separate visual demo cannot prove them.
Missing ordinary GUI inputs, unavailable original companion/EMIAccelerator pins,
unknown provider identity, insufficient hosted memory and an unreached model must
remain visible in the result.

If the new original frame confirms the earlier FancyMenu toolbar overlap, a
small follow-up can reserve an appropriate header inset or provide a narrower
header layout while keeping actionable controls reachable. It should be evaluated
against the confirmed actual GUI setting when supplied. The baseline keeps the
toolbar/overlay behavior unchanged so the observation stays reviewable.

The useful next improvements depend on this specific production result: preserve
explicit provider identity in future startup diagnostics, keep CI input/capture
helpers separate from the product, and retain one reproducible artifact with
clearly separated current and historical scopes. None requires regenerating the
whole portrait roster or changing the already tested cache design.
