# Source and dependency provenance

Unyielding Dex is original Java code. No Cobbledex implementation or Pokémon art is
bundled. Existing artifacts were inspected for compatibility, not patched/migrated.

## Supplied references

| Input | SHA-256 |
| --- | --- |
| Cobblemon Unyielding-1.0.14.zip | `e8ca8063be848a7e7658eb7bc8cd0dc08da06cf5b8e33f7fe7e3ddac23f5e0a0` |
| Cobblemon Unyielding-1.0.15.zip | `a8675046c89baef05428269218160e121f1452e7bf6c7ce07f1cb1b171dcc27e` |
| cobbledex-sprite-optimizer-0.1.0-beta.2.jar | `ba716e12061cb1b061e559603c16586ddad7288a54a6c65244ae751170c4f670` |
| cobbledex-rei-emi-jei-neoforge-2.32.18.jar | `14e2c8ad4ad6b4e27110cbf1300a4fefd782b923df02ca5ef81e7ffd67867a1b` |

Both manifests select Minecraft 1.21.1, NeoForge 21.1.249 and CurseForge Cobblemon
project 687131/file 9341850. The author's file page identifies Cobblemon 1.8.4.
Both modlists identify Xaero's Minimap, World Map and E19 icon resources. The later
launcher audit is historical context, not proof of the present live instance.

Optimizer metadata requires client `cobbledex_rei_emi_jei` version `[2.32.18]`.
This is specific to that inspected optimizer, not all future versions/mod combinations.

## Dependencies and primary API references

- [Official Cobblemon 1.8.4 source](https://gitlab.com/cable-mc/cobblemon/-/tree/1.8.4),
  commit `b79dbcca802e10fb7eda89c568a874f7891a2d28`, inspected for public APIs.
- [Official NeoForge artifact](https://modrinth.com/mod/cobblemon/version/1.8.4NF),
  fixed Modrinth version `xsVHrAsY`; SHA-512
  `060579fb8ac67ddd131c9cc9076ef512cda9e66e7a584c7c82326be9ef0cbb69ce6c99ff772aa78f990dc1b771bac02f3bbba68a9c7ff68c557009c64f733d04`.
- [CurseForge file 9341850](https://www.curseforge.com/minecraft/mc-mods/cobblemon/files/9341850).
- Kotlin for Forge fixed Modrinth version `9ZlVvei8` (5.13.0), a runtime dependency
  of Cobblemon, not shaded into this JAR.
- Official NeoForge MDK 1.21.1 ModDevGradle template at
  `82b1a8d55938b8209e09848c626e5b8d0f9caaf9`, used for the Gradle wrapper/toolchain.
- [NeoForge payload documentation](https://docs.neoforged.net/docs/1.21.1/networking/payload/)
  and [key mapping documentation](https://docs.neoforged.net/docs/1.21.1/misc/keymappings/).

Runtime dependencies/assets are resolved separately in CI. The delivered JAR contains
only Unyielding Dex classes, metadata and text resources. The standard Gradle wrapper
is build tooling under the Apache-2.0 license; it is not packaged in the mod.
