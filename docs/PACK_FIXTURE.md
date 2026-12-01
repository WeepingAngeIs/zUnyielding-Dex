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
- Only the client `config/fml.toml` changes `earlyWindowProvider` from
  `drippy_early_window` to NeoForge's built-in `fmlearlywindow`, allowing genuine
  supported-context negotiation in this development launcher. All other FML
  settings, the server configuration and the original Drippy, ThreatenGL and
  Ixeris artifacts remain unchanged. Original/effective hashes are recorded.
- Mods Optimizer's `Database.allowRemoteDatabase` quoted string is changed from
  `"true"` to `"false"` in both disposable game directories. The archived database
  and override files remain byte-for-byte unchanged; this prevents an unrecorded
  remote classification update from changing the fixture between runs.
- Fullpack client/server launches set `-Dproduction=true` to select mods' production
  environment branches through FML's built-in `FMLEnvironment.production` property.
  The launch infrastructure remains ModDevGradle, with `FMLLoader.isProduction()`
  false. This is not a retail production JAR installation; the runtime evidence
  records and checks both flags.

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

## Client graphics setup

Run13 passed the derived dedicated-server checks, then the client failed before
opening a game window. Its configured `drippy_early_window` provider was unavailable
in the development launcher, so FML used `NoVizFallback`. ThreatenGL requested
OpenGL 4.6 immediately before GLFW returned error 65543 (`GLXBadFBConfig`). The
successful baseline had negotiated a real 4.5 context after trying 4.6 on the
runner's llvmpipe/Mesa renderer. The exact ThreatenGL artifact has no configurable
OpenGL version setting.

The fixture therefore changes only the client's early-window provider to
`fmlearlywindow`. In [FML earlydisplay 4.0.44](https://maven.neoforged.net/releases/net/neoforged/fancymodloader/earlydisplay/4.0.44/earlydisplay-4.0.44-sources.jar),
`DisplayWindow.name()` returns that provider name. It tries actual contexts from
4.6 downward, records the obtained version with `glfwGetWindowAttrib`, and hands
the successful existing window to Minecraft. It does not create another window
during handoff. By contrast, [NeoForge 21.1.249's `NoVizFallback`](https://maven.neoforged.net/releases/net/neoforged/neoforge/21.1.249/neoforge-21.1.249-sources.jar)
creates a new window using the current hints. This selects a supported loader
path; it does not claim unsupported graphics capabilities or patch mod code.

The archived `overrides/config/fml.toml` SHA-256 is
`193037e1e6e973f79227f021ce47e09994752eadd28ad3867ccf08ef571086c2`.
Preparation requires that pin and changes exactly one string in the client copy.
`earlyWindowControl = true` and `earlyWindowSkipGLVersions = []` remain intact,
and the server copy remains byte-for-byte original. The provenance's
`client_early_window_configuration` records the source/effective hashes, setting,
side, preserved values and source URLs; the override row records separate client
and server effective hashes. `generated_settings` discloses the CI setup change.
The original Drippy Early Loading Module, ThreatenGL and Ixeris JARs remain on the
client. No extra mod exclusion, version-spoofing environment variable or skipped
GL version is introduced.

This configuration is a runtime candidate, not proof of a full-pack client pass.
The initialized client must record its actual `GL_VENDOR`, `GL_RENDERER` and
`GL_VERSION` and complete the remaining checks. A later ThreatenGL hint log alone
does not establish the version of the already-created context.

## Dedicated-server placement

Run9 completed preparation with 384 resolved artifacts, two provided dependencies
and three explicit omissions, then failed before the dedicated server became ready.
Its log identifies two client bootstrap failures: Ixeris's mixin plugin loaded
`org.lwjgl.system.Platform`, and Sodium Extra's mixin plugin could not resolve
`net.caffeinemc.mods.sodium.client.services.PlatformRuntimeInformation`. The first
stack belongs to **Ixeris, not Iris**. The missing Sodium service exists in the
pinned Sodium nested JAR and Sodium Extra's declared version range includes that
pin; the server failure does not by itself prove a renderer-version mismatch or
that the class was stripped by a side filter.

Run10 then reached actual pack-provider classification: Mods Optimizer disabled
MouseTweaks on the dedicated server, but the retained MouseTweaks x Accessories Fix
declared a mandatory MouseTweaks dependency on both sides. NeoForge stopped during
preload with that missing dependency. The addon only changes client inventory GUI
input, so its original bytes belong on the client with MouseTweaks. The same run
logged Drippy Early Loading Module as an unknown mod type on the server; that
artifact provides client early-window services, rather than an ordinary game mod.

Run11 passed the earlier preload dependency check and reached mod construction.
Five more retained presentation/input mods then loaded client-only GUI or Minecraft
classes on the dedicated server: Undertale Death Screen, Shoulder Surfing Camera
Fixes, Smart Particles, Too Many Entities and Distraction Free Recipes. Their exact
JARs were inspected and matched to Run11's SHA-256 values before adding the following
server-placement rules. A sixth failure, ORB, is handled separately below because
it has actual server behavior.

The preparer now places these exact reviewed renderer/input/GUI artifacts on the
**client only**, while retaining their original bytes and versions there:

| Artifact | Exact project/file | Version | Primary placement evidence |
| --- | --- | --- | --- |
| Ixeris | 1285307/8904022 | 4.6.7+1.21.1-neoforge | [Official file page](https://www.curseforge.com/minecraft/mc-mods/ixeris/files/8904022): Environment Client; Run9's LWJGL stack names this mod. |
| Sodium Extra | 447673/8892306 | 0.9.4+mc1.21.1 | [Official file page](https://www.curseforge.com/minecraft/mc-mods/sodium-extra/files/8892306): Environment Client; Run9's fatal stack names its client mixin configuration. |
| Sodium | 394468/8756580 | 0.8.13+mc1.21.1 | [Official file page](https://www.curseforge.com/minecraft/mc-mods/sodium/files/8756580): Environment Client; renderer dependency of the retained client addons. |
| Iris Shaders | 455508/8242804 | 1.8.14-beta.1+mc1.21.1 | [Official file page](https://www.curseforge.com/minecraft/mc-mods/irisshaders/files/8242804): Environment Client; shader renderer retained on the client with shaders disabled. |
| Reese's Sodium Options | 511319/8891797 | 2.2.4+mc1.21.1 | [Official file page](https://www.curseforge.com/minecraft/mc-mods/reeses-sodium-options/files/8891797): Environment Client; Sodium's client options menu. |
| Sodium Shadowy Path Blocks | 556408/8146231 | 4.1.0 | [Author source/description](https://github.com/Rynnavinx/sodium-shadowy-path-blocks) describes Sodium smooth lighting. The exact [published artifact](https://www.curseforge.com/minecraft/mc-mods/sodium-shadowy-path-blocks/files/8146231), SHA-matched to Run9, has only client lists in both `sspb.mixins.json` and `sspb.neoforge.mixins.json`. |
| MouseTweaks x Accessories Fix | 1462896/8291252 | 1.4.0 | [Author source](https://github.com/Stalemated/mousetweaks-x-accessories-fix) describes its Accessories GUI wheel-input fix. The exact [published artifact](https://www.curseforge.com/minecraft/mc-mods/mousetweaks-x-accessories-fix/files/8291252), SHA-matched to Run10, contains only two client GUI mixins and declares Fabric environment `client`; its NeoForge MouseTweaks dependency is nevertheless mandatory on both sides. |
| Drippy Early Loading Module | 1390924/8552908 | 3.1.5 | [Official file page](https://www.curseforge.com/minecraft/mc-mods/drippy-early-loading-module/files/8552908): Environment Client. The exact pinned JAR provides `GraphicsBootstrapper` and `ImmediateWindowProvider` services for the client early window, without an ordinary top-level game-mod identity. |
| Undertale Death Screen | 1161177/7111223 | 1.3.3 | [Author source](https://github.com/Raik176/undertale-death-screen) and [published artifact](https://www.curseforge.com/minecraft/mc-mods/undertale-death-screen/files/7111223) describe the death-screen animation. The exact JAR has only client `DeathScreenMixin` and `MinecraftMixin`; Run11 fails loading Cloth Config's client `AbstractConfigListEntry` during construction. |
| Shoulder Surfing Camera Fixes & Additions | 1531224/8827465 | 2.1.1 | [Official file page](https://www.curseforge.com/minecraft/mc-mods/shoulder-surfing-reloaded-camera-fixes-additions/files/8827465): Environment Client. Run11 constructor/event registration loads client `Minecraft` on the server. The exact JAR has client camera/aiming mixins and one shared crossbow-yaw helper; the coverage distinction is explicit below. |
| Smart Particles | 1420751/7470043 | 21.8.10 | [Official file page](https://www.curseforge.com/minecraft/mc-mods/smart-particles/files/7470043): Environment Client. The exact JAR's mixins are only client particle-manager/accessor targets; Run11 construction fails on client `Screen`. |
| Too Many Entities | 1061284/6698283 | 1.2.0 | [Official file page](https://www.curseforge.com/minecraft/mc-mods/too-many-entities/files/6698283): Environment Client; its purpose is hiding rendered entities while retaining them in the world. The exact JAR has only client renderer/HUD/culling mixins; Run11 configuration registration fails on client `Screen`. |
| Distraction Free Recipes | 1167848/7411492 | 1.2.2 | [Author source](https://github.com/txnimc/DistractionFreeRecipes) and [published artifact](https://www.curseforge.com/minecraft/mc-mods/distraction-free-recipes/files/7411492) describe recipe-viewer visibility while searching. The exact mixin targets are EMI/JEI/REI screens, overlays and input; two UI targets are in a common mixin array. Run11 client-config registration fails on `Screen`. |

SSPB's aggregate CurseForge Environment field says Client & Server; that field is
not used as the basis for its placement. Its exact rendering-only mixins and the
author's stated Sodium lighting purpose establish that this fixture needs it on
the client. This placement does not claim SSPB was the fatal exception in Run9.

Every rule checks both the pinned file ID and the reviewed SHA-256, and records its
primary source URLs, reasoning and `runtime_sides` in the per-artifact provenance.
The thirteen remain `resolved`, not `explicitly_omitted`, because they are present in the
client fixture. All other resolved mods are staged in both isolated game `mods` folders;
`runtime_sides` describes placement, not proof of their dedicated-server support.
The separate missing Pride access-transformer log message and ordinary reference
map warnings do not cause further exclusions. Further runtime errors must still
be reported rather than automatically changing the retained mod set.
The Run10 dependency error named only the MouseTweaks GUI addon, so Shoulder Surfing
Camera Fixes was retained for Run11: its Shoulder Surfing dependency is correctly
declared for the client side. Run11's direct client-class constructor failure then
supplied additional evidence for its placement. Its shared
`MixinCrossbowServerHeadYaw` targets `CrossbowItem.performShooting` and refers to
player head yaw. The derived fixture does not verify dedicated-server execution of
that helper; the original client camera/aiming addon remains intact. The other four
new rules concern death-screen presentation, particles, rendered-entity visibility
and recipe-viewer UI, rather than removing entities or recipe/gameplay content.
No JAR or dependency declaration is patched to force a launch.

**ORB remains on both sides.** Its exact `1385431/7236793` artifact has SHA-256
`fe890b9024e306d799d4cd57b8c2d17461c6c85114c0ccf63b03acba3d9732d0`.
The [official file page](https://www.curseforge.com/minecraft/mc-mods/optimized-recipe-book/files/7236793)
identifies Client & Server support, and its inspected common mixins include
`MinecraftServer`, `ServerPlayer`, `ServerRecipeBook`, `PlayerList`, recipe commands
and advancement data. Its Run11 missing `DevEnvironment` failure does not justify
a client-only classification or omission.

The [exact ORB 0.3.0 source](https://github.com/Elenterius/ORB/blob/1f0ecc097e36338f2b8588e47019ab23cebcf919/src/main/java/com/github/elenterius/orb/neoforge/NeoForgeOrbMod.java)
calls `Dev.init` only when `FMLEnvironment.production` is false, while its
[release build](https://github.com/Elenterius/ORB/blob/1f0ecc097e36338f2b8588e47019ab23cebcf919/build.gradle)
excludes the `com/github/elenterius/orb/dev` classes. The fixture retains the exact
original ORB JAR and sets `-Dproduction=true` for the fullpack server and clients.
[FML 4.0.44's published implementation](https://maven.neoforged.net/releases/net/neoforged/fancymodloader/loader/4.0.44/loader-4.0.44-sources.jar)
defines `FMLEnvironment.production` as `FMLLoader.isProduction()` or the presence
of the `production` system property. This selects the mod's production environment
branch without rewriting its release JAR or supplying a fake development class.

The actual launcher remains ModDevGradle: runtime evidence must record
`FMLEnvironment.production = true` and `FMLLoader.isProduction() = false` together.
Other mods can inspect the underlying loader flag independently, so this does not
establish equivalence to a retail production installation. Baseline and coexistence
launch settings are unchanged. There are no additional per-mod opt-out flags;
actual fullpack server/client completion remains required before reporting a pass.

## Archived Mods Optimizer policy

The source pack includes [Mods Optimizer 4.3.0, project 947247/file 7330072](https://www.curseforge.com/minecraft/mc-mods/mods-optimizer/files/7330072).
Its pinned SHA-256 is
`fad15e65b22623527da3053936e5a69a9aca010f00b436a1597d17b3d6bfcbef`.
This is separate from the CobbleDex Sprite Optimizer in the coexistence suite.
The artifact provides an early dependency-discovery service. Its
[service constructor](https://github.com/MarkusBordihn/BOs-Mods-Optimizer/blob/1.21.1/NeoForge/src/main/java/de/markusbordihn/modsoptimizer/services/ModLocatorService.java)
scans the game `mods` directory, handles duplicates and disables database-classified
client mods on a dedicated server. Its
[client-side file utility](https://github.com/MarkusBordihn/BOs-Mods-Optimizer/blob/1.21.1/Common/src/main/java/de/markusbordihn/modsoptimizer/utils/ClientSideModsUtils.java)
does this by renaming a file from `.jar` to `.jar.client`. Moving external mods
into their normal folders preserves that provider behavior.

The fixture pins the policy already present in the verified public source archive:

| Source archive path | SHA-256 |
| --- | --- |
| `overrides/config/mods_optimizer/mods-database.json` | `cd6e0f100089b022189b3c492ef77d3edcc243966f1779c13dc1a86be2fe9cd8` |
| `overrides/config/mods_optimizer/mods-database-override.json` | `8726817ae38451e33e2a4554bdac7140bbf382f4baa73e16feb8a0d30866d1a2` |
| Original `overrides/config/mods_optimizer/config.toml` | `eeca329bb0b4433653e2aaa56036a6a88da1039f6c8dce888ece7eb9b0876aa1` |

The first database has 7,566 bytes, and its archived `.sha256` companion agrees
with the checksum above. The override contains only placeholder classification
entries, so it changes none of the following matches. The preparer verifies these
source bytes, records the effective config hash, and changes only the remote-update
setting. The [provider's config reader](https://github.com/MarkusBordihn/BOs-Mods-Optimizer/blob/1.21.1/Common/src/main/java/de/markusbordihn/modsoptimizer/config/ModsDatabaseConfig.java)
expects quoted string values and reads an existing file without rewriting it.

Exactly 29 top-level IDs in the pinned resolved artifacts match the archived client
list. Each candidate is additionally pinned by project, file and the SHA-256 recorded
in Run9; a changed candidate fails preparation. This is a reviewed list of possible
server renames, not permission to remove any mod automatically:

| Client-classified ID | Exact project/file | Fixture handling |
| --- | --- | --- |
| `mousetweaks` | 60089/5637846 | Preserve both staged sides; observe provider rename. |
| `modnametooltip` | 238747/6593948 | Preserve both staged sides; observe provider rename. |
| `shouldersurfing` | 243190/9013811 | Preserve both staged sides; observe provider rename. |
| `controlling` | 250398/6368976 | Preserve both staged sides; observe provider rename. |
| `clienttweaks` | 251407/8696976 | Preserve both staged sides; observe provider rename. |
| `toastcontrol` | 271740/6751464 | Preserve both staged sides; observe provider rename. |
| `fancymenu` | 367706/8752297 | Preserve both staged sides; observe provider rename. |
| `sodium` | 394468/8756580 | Already covered by the static server exclusions. |
| `betterf3` | 401648/5873258 | Preserve both staged sides; observe provider rename. |
| `cullleaves` | 423254/7324167 | Preserve both staged sides; observe provider rename. |
| `notenoughanimations` | 433760/8274908 | Preserve both staged sides; observe provider rename. |
| `entityculling` | 448233/9100286 | Preserve both staged sides; observe provider rename. |
| `iris` | 455508/8242804 | Already covered by the static server exclusions. |
| `fallingleaves` | 463155/9225531 | Preserve both staged sides; observe provider rename. |
| `durabilitytooltip` | 511040/8830219 | Preserve both staged sides; observe provider rename. |
| `drippyloadingscreen` | 511770/8552907 | Preserve both staged sides; observe provider rename. |
| `highlighter` | 521590/5591015 | Preserve both staged sides; observe provider rename. |
| `legendarytooltips` | 532127/6400660 | Preserve both staged sides; observe provider rename. |
| `betterfpsdist` | 551520/8319712 | Preserve both staged sides; observe provider rename. |
| `sspb` | 556408/8146231 | Already covered by the static server exclusions. |
| `justzoom` | 561885/6290230 | Preserve both staged sides; observe provider rename. |
| `entity_texture_features` | 568563/8908931 | Preserve both staged sides; observe provider rename. |
| `invmove` | 581854/7418949 | Preserve both staged sides; observe provider rename. |
| `invmove_compat` | 581875/7219799 | Preserve both staged sides; observe provider rename. |
| `emiffect` | 735528/6759924 | Preserve both staged sides; observe provider rename. |
| `searchables` | 858542/5831692 | Preserve both staged sides; observe provider rename. |
| `euphoria_patcher` | 915902/8884680 | Preserve both staged sides; observe provider rename. |
| `zume` | 927564/7983502 | Preserve both staged sides; observe provider rename. |
| `particle_core` | 985426/7581040 | Preserve both staged sides; observe provider rename. |

The preparer stages **360 client artifacts and 347 server artifacts**;
it does not statically exclude these 26 additional database candidates. Global
`mods_optimizer_policy` records the pinned provider, database/override hashes,
effective config and matched IDs. Each candidate's `pack_optimizer` record identifies
its exact expected `run-fullpack-server/mods/cf-PROJECT-FILE.jar.client` path and
SHA-256. Existing `runtime_sides` and `runtime_mod_sets` counts continue to describe
staging, not a claim about every mod's eventual activation. These records have
`classification_source: archived_pack_database`.

### Separately reviewed metadata classifications

[Run10](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46529927324)
also logged 18 additional top-level mod identities as disabled by the provider.
They are **not in the archived database's client list**. Each exact published JAR
was inspected and its whole-file SHA-256 matched to Run10 provenance. The
[pinned provider's metadata parser](https://github.com/MarkusBordihn/BOs-Mods-Optimizer/blob/1.21.1/Common/src/main/java/de/markusbordihn/modsoptimizer/data/ModFileParser.java)
interprets the following metadata as a client classification:

| Identity | Exact project/file | Inspected provider classification field |
| --- | --- | --- |
| `bridgingmod` | 533942/6269728 | NeoForge TOML; first dependency `neoforge`, `side = CLIENT`. |
| `entity_model_features` | 844662/8909425 | NeoForge TOML; first dependency `neoforge`, `side = CLIENT`. |
| `chatanimation` | 892086/8902951 | NeoForge TOML; first dependency `minecraft`, `side = CLIENT`. |
| `figura` | 901503/8283217 | NeoForge TOML; first dependency `neoforge`, `side = CLIENT`. |
| `chloride` | 931925/8462029 | NeoForge TOML; first dependency `neoforge`, `side = CLIENT`. |
| `emi_enchanting` | 936713/5733125 | NeoForge TOML; first dependency `neoforge`, `side = CLIENT`. |
| `badoptimizations` | 949555/7338300 | `fabric.mod.json`, `environment = client`; Run10 selected the provider's Fabric parser. |
| `reactivemusic` | 960382/8530938 | NeoForge TOML; first dependency `neoforge`, `side = CLIENT`. |
| `more_cobblemon_tweaks` | 1082538/9262012 | NeoForge TOML; first dependency `neoforge`, `side = CLIENT`. |
| `threatengl` | 1288635/7179995 | Provider-preferred `META-INF/mods.toml`; first dependency `neoforge`, `side = CLIENT`. |
| `remi` | 1411826/9154904 | NeoForge TOML; first dependency `neoforge`, `side = CLIENT`. |
| `cobblemon_emi_compat` | 1464340/7722799 | NeoForge TOML; first dependency `neoforge`, `side = CLIENT`. |
| `entity_player_compat` | 1497436/9034368 | NeoForge TOML; first dependency `neoforge`, `side = CLIENT`. |
| `controlflex` | 1590666/8931627 | NeoForge TOML; first dependency `neoforge`, `side = CLIENT`. |
| `emf_compat_core` | 1605113/8793794 | NeoForge TOML; first dependency `minecraft`, `side = CLIENT`. |
| `emf_compat_immersive_melodies` | 1605177/8540667 | NeoForge TOML; first dependency `minecraft`, `side = CLIENT`. |
| `emf_compat_not_enough_animations` | 1605181/8540272 | NeoForge TOML; first dependency `minecraft`, `side = CLIENT`. |
| `chatfaces` | 1799854/9585462 | NeoForge TOML; first dependency `neoforge`, `side = CLIENT`. |

Here “NeoForge TOML” means `META-INF/neoforge.mods.toml`; its exact field is
`dependencies.MOD_ID[0].side`. The preparer checks both that value and the first
dependency ID against the reviewed pin. BadOptimizations also has NeoForge
metadata, but the provenance uses its actual provider-selected Fabric field.
ThreatenGL's legacy TOML is selected before its additional NeoForge TOML. This
distinguishes the provider's classification from NeoForge's game-mod identity.

These are observations about the pinned provider and its metadata interpretation,
not a claim that a dependency's side universally proves physical client-only
behavior. No `clientSideOnly` flag was present in these inspected declarations.
The preparer leaves all 18 artifacts on both staged sides and records
`classification_source: pinned_mod_metadata`. Global
`reviewed_metadata_candidates` supplies the exact ID, project/file/hash,
metadata path, field, value, source URL and prior observed run for each case.
Preparation rechecks those metadata fields from the staged original JARs without
executing them.

### One verified provider-ID alias

[Run12](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46533660319)
reached dedicated-server startup and passed the production-flag, version and
content checks. Its remaining missing-ID failure was `betterbiomereblend`.
The provider logged `betterbiomeblend` as `FABRIC`, changed its environment from
`BOTH` to `CLIENT` using the archived database, and disabled it. Earlier wording
that described this as a nested library was incorrect: both IDs belong to the
same original **top-level** artifact.

| Exact artifact | NeoForge declaration | Provider-selected declaration | Frozen database entry |
| --- | --- | --- | --- |
| [1018276/6386138](https://www.curseforge.com/projects/1018276/files/6386138), 275,755 bytes, version 1.5.2 | `META-INF/neoforge.mods.toml`: `betterbiomereblend` | `fabric.mod.json`: `betterbiomeblend`, `environment = "*"` | `betterbiomeblend` in `client`; neither ID is changed by the archived override. |

The exact JAR SHA-256 is
`5f632bf837b9b3c28eeaa4182fef6b24634a492e793ca98e7ba1ec0ffbb11083`.
Its manifest contains `Fabric-Gradle-Version: 8.11` and
`Fabric-Loader-Version: 0.16.9`, and it has no legacy `META-INF/mods.toml`.
With the fixture's unchanged `cf-1018276-6386138.jar` filename, the
[pinned provider parser](https://github.com/MarkusBordihn/BOs-Mods-Optimizer/blob/7b48e10882045b6e91fee558762e1b159d8ef228/Common/src/main/java/de/markusbordihn/modsoptimizer/data/ModFileParser.java)
therefore selects the Fabric declaration before the fallback NeoForge path.
The Fabric environment itself is `*`; the archived database supplies the client
classification. This is a verified provider identity mapping, not a general
inference that Fabric metadata makes an artifact client-only.

Preparation rechecks the whole-file pin, both IDs and versions in the same JAR,
the parser-selection evidence, and the provider ID's frozen client-list
membership. The one global `reviewed_alias_candidates` row and per-entry
`classification_source: archived_pack_database_alias` preserve both identities.
`matched_ids` contains the actual NeoForge ID `betterbiomereblend`, keeping the
ordinary declared-ID gate strict. Both staged copies and the original client
bytes remain unchanged. An absent server ID still requires the exact regular
`cf-1018276-6386138.jar.client` file with the pinned checksum and no original
`.jar`; the alias alone grants no exemption.

The direct archived database list stays at **29 matched IDs**, including three
already statically excluded from the server. There are **26 direct database**,
**18 metadata** and **one explicit database-alias** possible server renames,
for **45 top-level candidates**. Candidate counts do not establish actual removals.
ReactiveMusic's pinned archive is 294,837,148 bytes, so runtime whole-file checksum
inspection streams within the existing 512 MiB artifact bound rather than loading
the archive into memory or incorrectly applying a 256 MiB cutoff.

The runtime gate may accept an absent server ID only when its reviewed candidate
record is backed by an actual regular file at that exact renamed path, inspected
without following links, with the pinned whole-JAR checksum and the original `.jar`
absent. The effective server-disabled count and IDs must be reported separately
from the 347 staged server artifacts. A classification alone grants no exception;
unrecognized absences, changed bytes, missing policy files or unproven renames fail
verification. Loaded IDs remain version-checked, and every expected client ID stays
required. This policy does not establish that the upcoming runtime will pass.

## Staging and privacy

Pack-only continuations explicitly resolve the smoke runtime configuration before
inspecting provided dependencies. Run 46525299425 exposed that compilation alone
does not fetch runtime-only Kotlin for Forge after Gradle cache cleanup. That run
stopped during preparation, before any pack runtime or new screenshot.

- Complete resolved client mod set: `run-fullpack-client/mods/*.jar`.
- Dedicated-server mod set: `run-fullpack-server/mods/*.jar`, excluding only the
  thirteen exact artifacts listed above. Retained server JARs are hard links to the same
  client artifact bytes, avoiding a second large disk copy; no JAR is rewritten.
- Isolated game directories: `run-fullpack-server` and `run-fullpack-client`.
- Intermediate public downloads: `build/fullpack-downloads`.
- **The only evidence artifact from preparation:** `build/fullpack-provenance.json`.

The JSON records public coordinates/source URLs, resolved hashes and mod versions,
explicit omissions, baseline substitutions, safe extraction hashes and failures.
Its `runtime_mod_sets` summary records both directories, counts, loading route and
exact server-only exclusions. The `fullpack-server` phase uses its isolated server
game directory; the `fullpack-cold` and `fullpack-warm` client phases use the client
game directory with its complete resolved mod set. External pack JARs are not
injected through Gradle's `smokeRuntimeOnly`; NeoForge discovers them from the
normal game `mods` folders. Provided Cobblemon and Kotlin for Forge remain on the
pinned development classpath. The baseline, coexistence and product classpaths
are unaffected.

This follows [FancyModLoader 4.0.44's published source archive](https://maven.neoforged.net/releases/net/neoforged/fancymodloader/loader/4.0.44/loader-4.0.44-sources.jar)
for early wrapper-service discovery: its
`ModDirTransformerDiscoverer` scans the game directory's `mods` folder, whereas
`ClasspathTransformerDiscoverer` skips entries supplied by `legacyClassPath`.
Using normal mod folders therefore gives external wrapper mods the supported
early discovery route. That source trace does not prove the exact cause of Run9's
Sodium service failure; the upcoming dedicated-server/client run must verify the
actual outcome with all original client renderer artifacts still present.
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

Run 46536802101 initialized the real Mesa/llvmpipe OpenGL 4.5 context and passed
all eight client mod-activation checks, but the requested 6 GiB client heap ran
out during pack resource/model loading before the Dex opened. Minecraft removed
all 13 selected file resource packs in its fallback. The subsequent `WAIT_JOIN`
timeout is not evidence of a missing native progress packet or an Origins UI
dependency. No new image or Dex timing was produced by that attempt.

Run 46540051622 requested an 8 GiB client alongside the 3 GiB server, with 512 MiB
per Gradle daemon. It remained active beyond its cooperative deadlines and ended
cancelled. Only its pre-attempt baseline snapshot was available, and completed
job-log retrieval returned404. Those observations do not establish a memory cause,
a successful client phase or a new screenshot.

The current fixture runs the dedicated bootstrap first with a 3 GiB heap and
requests native shutdown after its existing data/activation checks. Before starting
the client it requires exit code0 and a terminated process group, acquires the
closed world's POSIX session lock, and copies that fresh disposable world to
`run-fullpack-client/saves/unyielding-dex-ci`, excluding `session.lock`. No world
or player save is uploaded. Native `--quickPlaySingleplayer unyielding-dex-ci`
then opens the world in cold and warm client JVMs, each requesting 10 GiB shared
by client and integrated server. Only one 512 MiB Gradle daemon is needed at a
time, with one worker and task parallelism disabled. This removes simultaneous
game JVMs within the [standard public Ubuntu runner's 16 GB](https://docs.github.com/en/actions/reference/runners/github-hosted-runners#standard-github-hosted-runners-for-public-repositories);
it does not reserve or pay for a larger runner or establish sufficient memory
until measured. The default game GC and asset-worker settings remain unchanged.
Each JVM reports its actual maximum/committed/free heap;
`build/smoke/fullpack-resource-budget.json` records bounded numeric host/cgroup and
aggregate Java RSS samples, without command lines, environment values or heap dumps.

The broader runtime has a 26-minute suite cap and a 15-minute client-process cap,
always shortened by a 30-minute verification deadline whose clock now starts
before checkout/Java/Gradle setup. The runtime step additionally has an independent
28-minute GitHub timeout within the 35-minute job limit. Cooperative Python waits
alone cannot interrupt every stalled operation; cancellation can still prevent a
final upload, which is why the baseline snapshot is preserved first. Cleanup now
checks the recorded process group after wrapper exit and attempts both client and
server cleanup independently. Client
readiness separately observes world join, resource overlays and native progress;
strict active-pack assertions cannot be waived by extending the wait. A failure
capture, if an initialized framebuffer is available, is labeled as a failed stage
and does not establish successful Dex or headless verification.

Integrated startup records `smoke-integrated-server-<phase>.json`, while its seeded
native progress uses `smoke-progress-seed-<phase>-<connection>.json`. Every integrated
mutation requires explicit fullpack/client/integrated flags, the supported phase,
physical client distribution, a non-dedicated logical server, the exact disposable
world basename and an actual in-memory player connection. The launcher requires
both the client and integrated data reports to pass. Those data/UI/cache checks are
separate from the earlier dedicated mod-set and linkage report; they do not prove
broader remote-handshake parity. NeoForge's local payload path remains ordinary
networking rather than a fake fixture reply, but some registry/configuration
handshake work intentionally skips memory connections.

After resources and native progress are ready, a CI-only helper can complete the
original NeoOrigins 2.2.27 picker through its visible search, selection and Confirm
widgets. The reviewed neutral initial choices are `neoorigins:human` and
`neoorigins:class_nitwit`; Human's later evolution tiers can add powers. Their
initial powers are empty, and the helper rejects other pre-existing choices or
unknown layers. It requires the native server-synchronized `isHadAllOrigins` flag,
not merely the presenter's optimistic local selection. Each selected screen and
the completed native flow are captured before Dex work. These are explicitly
onboarding images, not Dex timings. There is no direct packet/attachment write or
forced screen close. The helper is excluded from the product JAR and only enabled
in the disposable broader fixture. Its reviewed [native source tag](https://github.com/CyberDay1/NeoOrigins/tree/af467a3bc118f6bbc0970d68f7e03fa631d7e6f2)
matches public artifact 1495375/8839526, SHA-256
`731e35d0623207b32431026ca0bf3a69626ae2abc07ac9706245373d0fc9a0d7`.
Runtime completion still needs its own report; source inspection is not proof that
the onboarding or Dex checks passed.

Preparation has an eight-minute maximum, at most eight download workers, a 512 MiB
per-download limit and a 4 GiB aggregate transfer limit. It additionally stops by
30 minutes after `.ci-verification-start`, leaving a nominal cleanup/collection
reserve in the overall 35-minute job. It rejects unsafe paths, symbolic links,
encrypted entries, unexpected source hashes and duplicate staging targets.

The standard GitHub-hosted runner and software renderer do not reproduce the user's
GPU, live world or full server load. Report cold/warm timings as results for this
named derived fixture; preparation success alone is not gameplay verification.
