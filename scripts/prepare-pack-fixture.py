#!/usr/bin/env python3
"""Prepare an explicitly derived, disposable Unyielding fixture in GitHub Actions.

Never execute this preparer on a player installation. It downloads public originals;
only fullpack-provenance.json is evidence. Downloaded mods, packs and overrides must
not be committed or uploaded. This script neither launches nor builds Minecraft.
"""
from __future__ import annotations

import argparse
import concurrent.futures
import hashlib
import io
import json
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import socket
import stat
import struct
import threading
import time
import tomllib
import urllib.error
import urllib.parse
import urllib.request
import zipfile


ROOT = Path(__file__).resolve().parents[1]
REPORT_PATH = ROOT / "build/fullpack-provenance.json"
DOWNLOADS = ROOT / "build/fullpack-downloads"
RUNS = [ROOT / "run-fullpack-server", ROOT / "run-fullpack-client"]
MODS = RUNS[1] / "mods"
SERVER_MODS = RUNS[0] / "mods"
PACK_PROJECT = 1725404
PACK_FILE = 9606006
PACK_SHA256 = "e8ca8063be848a7e7658eb7bc8cd0dc08da06cf5b8e33f7fe7e3ddac23f5e0a0"
PACK_PAGE = "https://www.curseforge.com/minecraft/modpacks/cobblemon-unyielding/files/9606006"
MAVEN = "https://cursemaven.com/"
MIB = 1024 * 1024
MAX_FILE = 512 * MIB
MAX_DOWNLOADS = 4 * 1024 * MIB
MAX_OVERRIDES = 512 * MIB
CLIENT_FML_CONFIG = "config/fml.toml"
CLIENT_FML_CONFIG_SHA256 = "193037e1e6e973f79227f021ce47e09994752eadd28ad3867ccf08ef571086c2"
PRODUCTION = False
# Exact FML 4.0.44 TransformerDiscovererConstants.SERVICES. These JARs enter
# SERVICE before ordinary mod metadata can provide a different module identity.
EARLY_SERVICE_TYPES = {
    "cpw.mods.modlauncher.api.ITransformationService",
    "net.neoforged.neoforgespi.locating.IModFileCandidateLocator",
    "net.neoforged.neoforgespi.locating.IModFileReader",
    "net.neoforged.neoforgespi.locating.IDependencyLocator",
    "net.neoforged.neoforgespi.earlywindow.GraphicsBootstrapper",
    "net.neoforged.neoforgespi.earlywindow.ImmediateWindowProvider",
}

# Explicit fixture differences, never presented as an exact full-pack reproduction.
OMIT = {
    1542062: {
        "reason": "EMIAccelerator pinned project/file pages are unavailable; explicit omitted legacy accelerator",
        "expected_file_id": 8443308,
        "source_url": "https://www.curseforge.com/minecraft/mc-mods/emiaccelerator/files/8443308",
    },
    1458447: {
        "reason": "Standalone Unyielding Dex replacement scenario; old CobbleDex would start its own roster generation",
        "expected_file_id": 9396631,
        "original_version": "2.32.14",
        "source_url": "https://www.curseforge.com/minecraft/mc-mods/cobbledex-rei-emi-jei/files/9396631",
        "separate_coverage": "Exact CobbleDex 2.32.18 + optimizer beta.2 + EMI have a separate coexistence phase",
    },
    1766517: {
        "reason": "Pinned Unyielding companion artifact returned HTTP 403 from CurseMaven in CI; explicitly omitted only from the derived Dex workload, without trying alternate artifact routes",
        "expected_file_id": 9598277,
        "source_url": "https://www.curseforge.com/minecraft/mc-mods/unyielding/files/9598277",
        "project_url": "https://www.curseforge.com/minecraft/mc-mods/unyielding",
        "dependency_evidence_url": "https://legacy.curseforge.com/minecraft/mc-mods/unyielding/relations/dependents",
        "dependency_assessment": "Official dependents lists only the source modpack; pinned UwU Dimension, Upside Down Zones/Mimic and Chat Faces metadata has no dependency on this companion. Remaining dependency/linkage validation requires actual NeoForge startup",
        "coverage_excluded": ["Companion quests/progression", "Ranks and leaderboards", "Companion server utilities", "Companion-provided content and assets"],
        "optional_in_original_pack": False,
    },
}
PROVIDED = {
    687131: {
        "expected_file_id": 9341850, "original_version": "1.8.4", "runtime_version": "1.8.4",
        "module": "cobblemon", "version_property": "cobblemon_version_id", "expected_version_id": "xsVHrAsY",
        "source_url": "https://www.curseforge.com/minecraft/mc-mods/cobblemon/files/9341850",
    },
    351264: {
        "expected_file_id": 8335665, "original_version": "5.12.0", "runtime_version": "5.13.0",
        "module": "kotlin-for-forge", "version_property": "kotlinforforge_version_id", "expected_version_id": "9ZlVvei8",
        "source_url": "https://www.curseforge.com/minecraft/mc-mods/kotlin-for-forge/files/8335665",
    },
}

# Exact client renderer/input/GUI artifacts retained on the client but not supplied
# to the dedicated server. This is an explicit placement list, never a heuristic
# based on a dependency's side=CLIENT flag or a mod's name.
CLIENT_ONLY = {
    1285307: {
        "name": "Ixeris", "expected_file_id": 8904022,
        "expected_sha256": "5eb9504cd247709ca398aecef88aeaf6af5036da5000aaa935eaa94d6f6ef065",
        "reason": "Author publishes a client input/event-polling mod; Run9 server mixin bootstrap loaded org.lwjgl.system.Platform from Ixeris and failed",
        "primary_evidence_urls": ["https://www.curseforge.com/minecraft/mc-mods/ixeris/files/8904022"],
        "primary_evidence_detail": "Official project Environment is Client; exact Run9 stack identifies IxerisMixinPlugin and PlatformHelper",
    },
    447673: {
        "name": "Sodium Extra", "expected_file_id": 8892306,
        "expected_sha256": "655b4a25d3d1ccc0f53d0589c676f0a86e46843ae537749048b4b0edc33a0f6f",
        "reason": "Author publishes client rendering options; Run9 dedicated-server bootstrap failed in SodiumExtraClientMod while resolving a Sodium client service",
        "primary_evidence_urls": ["https://www.curseforge.com/minecraft/mc-mods/sodium-extra/files/8892306"],
        "primary_evidence_detail": "Official project Environment is Client; the observed failure does not establish an incompatible Sodium version",
    },
    394468: {
        "name": "Sodium", "expected_file_id": 8756580,
        "expected_sha256": "575d187b15328d7bddd8a9b1bee64333c22c14735f5780ec49eac0cd5503c08d",
        "reason": "Author publishes a client renderer; keep the renderer on the client alongside its rendering addons",
        "primary_evidence_urls": ["https://www.curseforge.com/minecraft/mc-mods/sodium/files/8756580"],
        "primary_evidence_detail": "Official project Environment is Client",
    },
    455508: {
        "name": "Iris Shaders", "expected_file_id": 8242804,
        "expected_sha256": "60d5f8bf52f25e9986440f4a4270a6bd986d9cff994510e1108ac1547063b314",
        "reason": "Author publishes client shader rendering; retained with Sodium on the client even though fixture shaders are disabled",
        "primary_evidence_urls": ["https://www.curseforge.com/minecraft/mc-mods/irisshaders/files/8242804"],
        "primary_evidence_detail": "Official project Environment is Client; Iris is not the Ixeris LWJGL stack from Run9",
    },
    511319: {
        "name": "Reese's Sodium Options", "expected_file_id": 8891797,
        "expected_sha256": "e4c86cad7c86c3601261441c0282571dc6b1ebeb41b694c11eb58b2becb90b51",
        "reason": "Author publishes a client options menu for Sodium; retained with its renderer on the client",
        "primary_evidence_urls": ["https://www.curseforge.com/minecraft/mc-mods/reeses-sodium-options/files/8891797"],
        "primary_evidence_detail": "Official project Environment is Client",
    },
    556408: {
        "name": "Sodium Shadowy Path Blocks", "expected_file_id": 8146231,
        "expected_sha256": "97e208085bce5c42bf3e05f59b72c667cf644ccb97c22ebb5dbd05976c6e377a",
        "reason": "Sodium smooth-lighting addon has only client rendering mixins in the exact pinned JAR; retain alongside Sodium on the client",
        "primary_evidence_urls": [
            "https://www.curseforge.com/minecraft/mc-mods/sodium-shadowy-path-blocks/files/8146231",
            "https://github.com/Rynnavinx/sodium-shadowy-path-blocks",
        ],
        "primary_evidence_detail": "Exact SHA-matched JAR: sspb.mixins.json and sspb.neoforge.mixins.json contain only client lists; author describes Sodium smooth-lighting behavior. The aggregate CurseForge Environment label is Client & Server, so that label alone is not the placement basis",
    },
    1462896: {
        "name": "MouseTweaks x Accessories Fix", "expected_file_id": 8291252,
        "expected_sha256": "070f96386db7356dd202511fdbc94ab80771f8b7d221ea8a22fa2cd470314bcb",
        "reason": "Client inventory-GUI wheel-input compatibility addon; Run10 server preload failed because its mandatory BOTH-side MouseTweaks dependency was disabled by the pack's client-mod provider",
        "primary_evidence_urls": [
            "https://www.curseforge.com/minecraft/mc-mods/mousetweaks-x-accessories-fix/files/8291252",
            "https://github.com/Stalemated/mousetweaks-x-accessories-fix",
        ],
        "primary_evidence_detail": "Exact SHA-matched JAR 1.4.0: its only two mixins are client Accessories GUI classes and fabric.mod.json declares environment=client. NeoForge metadata nevertheless declares MouseTweaks mandatory with side=BOTH. Placement follows the inspected client-only GUI behavior, without editing dependency metadata or the JAR",
    },
    1390924: {
        "name": "Drippy Early Loading Module", "expected_file_id": 8552908,
        "expected_sha256": "7ea6fd30ccb87a6532c66af5472e7d8dccd1d66da944081fda8050701e232870",
        "reason": "Client early-loading-window module has no dedicated-server role; Run10 server preparation logged its service-only JAR as an unknown mod type",
        "primary_evidence_urls": [
            "https://www.curseforge.com/minecraft/mc-mods/drippy-early-loading-module/files/8552908",
            "https://github.com/Keksuccino/Drippy-Loading-Screen",
        ],
        "primary_evidence_detail": "Official project Environment is Client. Exact SHA-matched JAR 3.1.5 declares only GraphicsBootstrapper and ImmediateWindowProvider earlywindow services, with no ordinary top-level mod ID. Retain those original client services without fabricating a server mod identity",
    },
    1161177: {
        "name": "Undertale Death Screen", "expected_file_id": 7111223,
        "expected_sha256": "a64554bd6ad141cbfe1aa63f309f8a614992ccc00a087f6276b61bcae2ad77f3",
        "reason": "Client death-screen animation addon; Run11 server construction attempted to load client Cloth Config GUI classes",
        "primary_evidence_urls": [
            "https://www.curseforge.com/minecraft/mc-mods/undertale-death-screen/files/7111223",
            "https://github.com/Raik176/undertale-death-screen",
        ],
        "primary_evidence_detail": "Exact SHA-matched JAR 1.3.3 describes replacing the death screen, and its only mixins are client DeathScreenMixin and MinecraftMixin. Run11 identifies AbstractConfigListEntry invalid on DEDICATED_SERVER. The original client animation and configuration remain present",
    },
    1531224: {
        "name": "Shoulder Surfing Reloaded: Camera Fixes & Additions", "expected_file_id": 8827465,
        "expected_sha256": "191c24507424a0e45715001c2e0b4a8e996b37351aafe235b6583432273b13e3",
        "reason": "Author publishes a client camera/aiming addon; Run11 constructor/event registration loaded net.minecraft.client.Minecraft on the dedicated server",
        "primary_evidence_urls": [
            "https://www.curseforge.com/minecraft/mc-mods/shoulder-surfing-reloaded-camera-fixes-additions/files/8827465",
        ],
        "primary_evidence_detail": "Official Environment is Client; exact SHA-matched JAR 2.1.1 declares Shoulder Surfing and its optional combat-camera dependencies on CLIENT. Most mixins are client camera/aiming fixes; a shared MixinCrossbowServerHeadYaw also exists, so this placement does not assert that every bundled helper is purely visual. Run11 supplies direct client-class dist failure evidence",
        "coverage_excluded": ["Dedicated-server execution of the addon's shared crossbow-yaw helper; original client aiming/camera addon remains intact"],
    },
    1420751: {
        "name": "Smart Particles", "expected_file_id": 7470043,
        "expected_sha256": "a19d81c5a06180dd8539260c90bf42a5faa2a867ae215dc79b18c8c0b4833672",
        "reason": "Client particle-rendering/limit optimization; Run11 mod constructor loaded the client Screen class on the dedicated server",
        "primary_evidence_urls": [
            "https://www.curseforge.com/minecraft/mc-mods/smart-particles/files/7470043",
            "https://github.com/chedidandrew/Smart_Particles",
        ],
        "primary_evidence_detail": "Official Environment is Client; exact SHA-matched JAR 21.8.10 has only two client particle-manager/accessor mixins plus client configuration code. Run11 identifies Screen invalid on DEDICATED_SERVER",
    },
    1061284: {
        "name": "Too Many Entities", "expected_file_id": 6698283,
        "expected_sha256": "0a989d5d3938bec3bc576aecab38d2d67b8a59ab89bdd7f3e7f2de9da0ae3380",
        "reason": "Client entity-visibility optimization; Run11 constructor registered client GUI configuration on the dedicated server",
        "primary_evidence_urls": [
            "https://www.curseforge.com/minecraft/mc-mods/too-many-entities/files/6698283",
            "https://github.com/Discusser/TooManyEntities",
        ],
        "primary_evidence_detail": "Official Environment is Client; exact SHA-matched JAR 1.2.0 has only client WorldRenderer/DebugHud/EntityCulling mixins. Its published description explicitly retains the entities in the world and only hides their rendering. Run11 identifies Screen invalid on DEDICATED_SERVER",
    },
    1167848: {
        "name": "Distraction Free Recipes", "expected_file_id": 7411492,
        "expected_sha256": "f5cceae8395e7c15275c8c8cddecf52beb225be6a818b0be88aa43160d9305fa",
        "reason": "Client recipe-viewer visibility/input addon; Run11 constructor/client configuration bootstrap loaded Screen on the dedicated server",
        "primary_evidence_urls": [
            "https://www.curseforge.com/minecraft/mc-mods/distraction-free-recipes/files/7411492",
            "https://github.com/txnimc/DistractionFreeRecipes",
        ],
        "primary_evidence_detail": "Exact SHA-matched JAR 1.2.2 describes hiding the recipe viewer while not searching; all inspected mixins target EMI/JEI/REI screens, overlays or input (two are listed in the common mixin array but still target UI classes). Run11 identifies Screen invalid on DEDICATED_SERVER. This artifact is distinct from both-side ORB, which is retained",
    },
}

# The source pack's own startup provider may rename known client mods to
# .jar.client on a server. These are reviewed candidates, not extra omissions:
# runtime verification must observe the exact renamed bytes before accepting an
# absent server identity. All candidates remain staged on their original sides.
OPTIMIZER_PROJECT = 947247
OPTIMIZER_FILE = 7330072
OPTIMIZER_SHA256 = "fad15e65b22623527da3053936e5a69a9aca010f00b436a1597d17b3d6bfcbef"
OPTIMIZER_PAGE = "https://www.curseforge.com/minecraft/mc-mods/mods-optimizer/files/7330072"
OPTIMIZER_SERVICE_SOURCE = "https://github.com/MarkusBordihn/BOs-Mods-Optimizer/blob/7b48e10882045b6e91fee558762e1b159d8ef228/NeoForge/src/main/java/de/markusbordihn/modsoptimizer/services/ModLocatorService.java"
OPTIMIZER_RENAME_SOURCE = "https://github.com/MarkusBordihn/BOs-Mods-Optimizer/blob/7b48e10882045b6e91fee558762e1b159d8ef228/Common/src/main/java/de/markusbordihn/modsoptimizer/utils/ClientSideModsUtils.java"
OPTIMIZER_CLASSIFIER_SOURCE = "https://github.com/MarkusBordihn/BOs-Mods-Optimizer/blob/7b48e10882045b6e91fee558762e1b159d8ef228/Common/src/main/java/de/markusbordihn/modsoptimizer/data/ModFileParser.java"
OPTIMIZER_OBSERVED_RUN = "https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46529927324"
OPTIMIZER_ALIAS_OBSERVED_RUN = "https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46533660319"
OPTIMIZER_ALIAS_PIN = (1018276, 6386138, "5f632bf837b9b3c28eeaa4182fef6b24634a492e793ca98e7ba1ec0ffbb11083")
OPTIMIZER_CONFIG = "config/mods_optimizer/config.toml"
OPTIMIZER_CONFIG_SHA256 = "eeca329bb0b4433653e2aaa56036a6a88da1039f6c8dce888ece7eb9b0876aa1"
OPTIMIZER_DATABASE = "config/mods_optimizer/mods-database.json"
OPTIMIZER_DATABASE_SHA256 = "cd6e0f100089b022189b3c492ef77d3edcc243966f1779c13dc1a86be2fe9cd8"
OPTIMIZER_OVERRIDE = "config/mods_optimizer/mods-database-override.json"
OPTIMIZER_OVERRIDE_SHA256 = "8726817ae38451e33e2a4554bdac7140bbf382f4baa73e16feb8a0d30866d1a2"
OPTIMIZER_CLIENT_CANDIDATES = {
    "mousetweaks": (60089, 5637846, "68e6f4201c5de97b77929a7215c9552495696ca6a3bf3ae4eacc34e135f6cc8b"),
    "modnametooltip": (238747, 6593948, "41ae4040808e06f796d53dd4f68df266c1a6f5230b915fd16e359965c826467f"),
    "shouldersurfing": (243190, 9013811, "c5be270deba5168999fda26d71d28393dd1421397dd2708ad222f6d4e5f501c7"),
    "controlling": (250398, 6368976, "cc525fb6b030d9e4d33176983f278919e17b33935e2ca568929bdfa98f2b44a0"),
    "clienttweaks": (251407, 8696976, "d14dfd2bf6d36e6bffe95e727444d73d5c5dfaec2b59cd67ef5686ceb2ef411f"),
    "toastcontrol": (271740, 6751464, "f80bc1be4375faaac73971e6d51cc1500935f7144fa33108ee4f2fdbd8f70f66"),
    "fancymenu": (367706, 8752297, "fd0f446c22bb42a0a3ac5cbdcb614abcba5a70f99e2a0cda6556a8efad2859a5"),
    "sodium": (394468, 8756580, "575d187b15328d7bddd8a9b1bee64333c22c14735f5780ec49eac0cd5503c08d"),
    "betterf3": (401648, 5873258, "1a97b6ca5c81b3b18d653f403929908e3b48bb1bdb6e8bd8559f89cf0294dc26"),
    "cullleaves": (423254, 7324167, "6e860e8aa56dbc8bfdad0d2d3591bbc2e491bbf38fae5e19892460d54bac0df3"),
    "notenoughanimations": (433760, 8274908, "a8705202193813de291195ad6bbd03101c4ddc1ab2878aadb018ab92f903999f"),
    "entityculling": (448233, 9100286, "fa73ac70a3766568203b730a1573b4b54d88fb48dff4a33d8c4a80be9b8d17d5"),
    "iris": (455508, 8242804, "60d5f8bf52f25e9986440f4a4270a6bd986d9cff994510e1108ac1547063b314"),
    "fallingleaves": (463155, 9225531, "bd61dea7abfbe756c9dab53ec8bcd236e3f5df2767aeaa57653e4b8e48fa8ce4"),
    "durabilitytooltip": (511040, 8830219, "db7fe3561c81f36715306c16b9b79539c9f207482226f10f60210ef9d21a7e7e"),
    "drippyloadingscreen": (511770, 8552907, "f1fcb6cf3cbc7a6055fed0912bf284a7c455a0830de42460943fc5e130072759"),
    "highlighter": (521590, 5591015, "cc9480a383a8f9bcf2c6c3bfc913aa7e3b1b9ad1062c5180c4d0d281000c9f8b"),
    "legendarytooltips": (532127, 6400660, "8ba2bc2cb894e48d8e7520d41c72ef7f429659c3ee58b029f4899c760b958493"),
    "betterfpsdist": (551520, 8319712, "0c9a93977f574563b3fa425a8ea934333ce8ae4e282771dd3bcd4248d56f1b03"),
    "sspb": (556408, 8146231, "97e208085bce5c42bf3e05f59b72c667cf644ccb97c22ebb5dbd05976c6e377a"),
    "justzoom": (561885, 6290230, "83f1701f7802d4355e57f73c2751b29e4b760a4e2a18427504bbd9ce7090a0c1"),
    "entity_texture_features": (568563, 8908931, "49da793fe15a8aed2222cd42b12e87e2a09df9890f773e179770b2f462d2988d"),
    "invmove": (581854, 7418949, "e84329e06d40346a88b3eda5985500ded34efad2ad30c43f1dd3a486eff58d1b"),
    "invmove_compat": (581875, 7219799, "4ceb5103eb9f266427d0b8f6dfc4f8454d04b540c5e9107c0bc7942f5cfbd2e0"),
    "emiffect": (735528, 6759924, "a32dcfee0e21445872189c5890e61387e9cbc31cfcb843ddc8045f99c548dd11"),
    "searchables": (858542, 5831692, "ca193f0c69033d8f709f9e073a7c1ef4ea46714e5c2f94eb23ace12781c6aa68"),
    "euphoria_patcher": (915902, 8884680, "fe64a1fad6b6f39a95f22ea6ba9506b712e36b96c46b80f1cf38fe144900a4b2"),
    "zume": (927564, 7983502, "c33b99e8976dfeb0aeb1afcc2ad8e65c7310532ae5ccc38c75317d672dc95e6f"),
    "particle_core": (985426, 7581040, "38c05981d1dc8428c7ab1130b9ec7f05bca1b70f909aba9c454c9611702a8dda"),
}
# Separate from the archived database: exact metadata interpreted as CLIENT by
# the pinned provider, with a matching disable log in Run10. Dependency-side
# metadata is not a universal NeoForge physical-side guarantee. No new static
# exclusion is granted; the runtime must still prove the exact file rename.
# Tuple: project, file, SHA-256, provider-consumed metadata path, first platform ID.
OPTIMIZER_METADATA_CANDIDATES = {
    "bridgingmod": (533942, 6269728, "382f3688c1a6c93ae96c12e8c7b3f529aa1a2f7dd07c2aaabda5e0b28464715b", "META-INF/neoforge.mods.toml", "neoforge"),
    "entity_model_features": (844662, 8909425, "21881f096eb73d44f90120c07bf4cc5187d52115841a720785ac02f6c478e562", "META-INF/neoforge.mods.toml", "neoforge"),
    "chatanimation": (892086, 8902951, "fd9fd67b82930701d0a82221bdb8c91a5993bfb4e141c00b500c1fd6bca7af44", "META-INF/neoforge.mods.toml", "minecraft"),
    "figura": (901503, 8283217, "f379147b52953e8013c27ee5b9d1552618b649f80a0cbe974ed0c6e8de89515c", "META-INF/neoforge.mods.toml", "neoforge"),
    "chloride": (931925, 8462029, "d0b0a80a241078f917afb96e53821d7c70c38faebaca9adee0c86a9a8cb482c1", "META-INF/neoforge.mods.toml", "neoforge"),
    "emi_enchanting": (936713, 5733125, "c22dd7b46acb67e83dcba71b50ced95fe0fb9f2f75b9c0e8ce66f338fda301ca", "META-INF/neoforge.mods.toml", "neoforge"),
    "badoptimizations": (949555, 7338300, "22e2467892d3706f43d1cf2aa637785bb8601c20b0098a82ab956e6a8fc4d2ba", "fabric.mod.json", None),
    "reactivemusic": (960382, 8530938, "e88b01295f932899ca2a3bb378e63f44a578e4e6d30732f0faf5395652b21d94", "META-INF/neoforge.mods.toml", "neoforge"),
    "more_cobblemon_tweaks": (1082538, 9262012, "21354f8f9fa4d23229f69de6d0ef06adb31c80eba714a88dc75a87f3d87a6f85", "META-INF/neoforge.mods.toml", "neoforge"),
    "threatengl": (1288635, 7179995, "e48f523f12557626d966fafb54748ae806930b1680b1cf30c61d9da496dc4064", "META-INF/mods.toml", "neoforge"),
    "remi": (1411826, 9154904, "e91db65f6f9d95d6737f0007e1484fb9a29ab38c10852d0ff73d0f48321096e6", "META-INF/neoforge.mods.toml", "neoforge"),
    "cobblemon_emi_compat": (1464340, 7722799, "31ffac02f23f582edc3924c2e5254d6bba63f0e7a15168bec484d711dd6b04db", "META-INF/neoforge.mods.toml", "neoforge"),
    "entity_player_compat": (1497436, 9034368, "24d4e37f09d081367e3ea57cf9702fd8f83fab68675e4bde972599b9a81da09e", "META-INF/neoforge.mods.toml", "neoforge"),
    "controlflex": (1590666, 8931627, "8c8be26ca828c1c3afb4364c7ae27c87157f41ff93d91504952408ed7b4d6500", "META-INF/neoforge.mods.toml", "neoforge"),
    "emf_compat_core": (1605113, 8793794, "0bf16c45550896381f732e4c3348e8e1d8e9457c355d616536d6cf8982c66eb0", "META-INF/neoforge.mods.toml", "minecraft"),
    "emf_compat_immersive_melodies": (1605177, 8540667, "d1f5019f5b61bdf05ffa7d49b30f1dace331502a9312517cb79f657c21ef988b", "META-INF/neoforge.mods.toml", "minecraft"),
    "emf_compat_not_enough_animations": (1605181, 8540272, "6200e37888f313ce7e5c2857616fe2629eb222f01e4ff5c721d0806157153a6c", "META-INF/neoforge.mods.toml", "minecraft"),
    "chatfaces": (1799854, 9585462, "25dda3c165e56e8e278e3451119eda7d2b1de7207815a79deb5134b79894c44c", "META-INF/neoforge.mods.toml", "neoforge"),
}

# Public 1.0.14 manifest assets. All other entries must actually contain mod/library
# metadata or classes; the script does not infer NeoForge sides from dependency sides.
ASSET_KINDS = {
    1348314: "shader", 855381: "shader", 678384: "shader", 627557: "shader",
    758336: "shader", 610844: "shader", 1490563: "shader", 534748: "shader",
    322270: "shader", 1092607: "shader", 322360: "shader", 602290: "shader", 431203: "shader",
    1281029: "resourcepack", 580683: "resourcepack", 1118199: "resourcepack",
    958737: "resourcepack", 453763: "resourcepack",
    1395613: "datapack", 1600691: "datapack", 1390000: "datapack",
    1333295: "datapack", 1268754: "datapack", 1367962: "datapack",
}
# Preserve names required by Default Options, plus the official name of the
# remaining manifest resource pack. Staging a pack does not enable it.
RESOURCE_ALIASES = {
    1281029: (8245230, "FA+Player-v1.1.zip"),
    958737: (9506114, "E19-Cobblemon-Minimap-Icons.zip"),
    580683: (5944547, "LowOnFire 1.21.3.zip"),
    1118199: (8642626, "RCT Trainers+ [1.7] v2.2.zip"),
    453763: (9261871, "FreshAnimations_v1.11.1_1.20+.zip"),
}


class PreparationError(Exception):
    pass


class Budget:
    def __init__(self, seconds: float):
        self.deadline = time.monotonic() + seconds
        self.bytes = 0
        self.lock = threading.Lock()
        self.stop = threading.Event()

    def remaining(self) -> float:
        left = self.deadline - time.monotonic()
        if self.stop.is_set() or left <= 0:
            raise PreparationError("Preparation time budget exhausted")
        return left

    def consume(self, count: int):
        self.remaining()
        with self.lock:
            self.bytes += count
            if self.bytes > MAX_DOWNLOADS:
                raise PreparationError("Aggregate download byte budget exceeded")


def safe_error(error: BaseException) -> str:
    if isinstance(error, urllib.error.HTTPError):
        return f"HTTP {error.code} from the public artifact provider"
    if isinstance(error, (TimeoutError, socket.timeout)):
        return "Public artifact request timed out"
    if isinstance(error, urllib.error.URLError):
        return "Public artifact connection failed: " + type(error.reason).__name__
    if isinstance(error, PreparationError):
        return str(error)
    if isinstance(error, OSError):
        return f"Filesystem operation failed (errno={error.errno})"
    return type(error).__name__


class PublicRedirects(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, request, fp, code, msg, headers, newurl):
        parsed = urllib.parse.urlsplit(newurl)
        host = (parsed.hostname or "").lower()
        allowed = any(host == suffix or host.endswith("." + suffix)
                      for suffix in ("cursemaven.com", "curseforge.com", "forgecdn.net"))
        if parsed.scheme != "https" or not allowed or parsed.username or parsed.password:
            raise PreparationError("Artifact provider returned an unsupported redirect")
        return super().redirect_request(request, fp, code, msg, headers, newurl)


def coordinate(project: int, file_id: int) -> str:
    return f"curse.maven:fixture-{project}:{file_id}"


def download_url(project: int, file_id: int) -> str:
    # The descriptor is arbitrary by the provider's documented project/file API.
    return f"{MAVEN}curse/maven/fixture-{project}/{file_id}/fixture-{project}-{file_id}.jar"


def ensure_directory(path: Path):
    relative = path.relative_to(ROOT)
    current = ROOT
    for part in relative.parts:
        current = current / part
        if current.is_symlink():
            raise PreparationError("Fixture paths must not contain symbolic links")
        current.mkdir(exist_ok=True)
        if not current.is_dir():
            raise PreparationError("Fixture path is not a directory")


def hash_file(path: Path, budget: Budget) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        while block := stream.read(MIB):
            budget.remaining()
            digest.update(block)
    return digest.hexdigest()


def fetch(project: int, file_id: int, destination: Path, budget: Budget) -> dict:
    url = download_url(project, file_id)
    temporary = destination.with_suffix(destination.suffix + ".part")
    ensure_directory(destination.parent)
    if destination.exists() or temporary.exists():
        raise PreparationError("Refusing to replace an existing fixture download")
    for attempt in range(2):
        budget.remaining()
        try:
            request = urllib.request.Request(url, headers={"User-Agent": "UnyieldingDex-CI-Fixture/1.0"})
            opener = urllib.request.build_opener(PublicRedirects())
            with opener.open(request, timeout=min(10.0, budget.remaining())) as response:
                length = response.headers.get("Content-Length")
                original_name = response.headers.get_filename()
                if not original_name:
                    original_name = urllib.parse.unquote(PurePosixPath(urllib.parse.urlsplit(response.url).path).name)
                if (not original_name or len(original_name) > 255 or "\\" in original_name or ":" in original_name
                        or PurePosixPath(original_name).name != original_name
                        or any(ord(character) < 32 for character in original_name)):
                    original_name = None
                if length and int(length) > MAX_FILE:
                    raise PreparationError("Artifact exceeds the per-file download limit")
                size = 0
                digest = hashlib.sha256()
                with temporary.open("xb") as output:
                    while block := response.read(MIB):
                        budget.consume(len(block))
                        size += len(block)
                        if size > MAX_FILE:
                            raise PreparationError("Artifact exceeds the per-file download limit")
                        if shutil.disk_usage(ROOT).free < 128 * MIB:
                            raise PreparationError("Insufficient free space for a bounded fixture")
                        digest.update(block)
                        output.write(block)
                if size == 0 or (length and size != int(length)):
                    raise PreparationError("Incomplete public artifact download")
            temporary.replace(destination)
            return {"download_url": url, "bytes": size, "sha256": digest.hexdigest(),
                    "public_response_filename": original_name}
        except Exception as failure:
            temporary.unlink(missing_ok=True)
            if isinstance(failure, urllib.error.HTTPError) and failure.code in (401, 403, 404, 410):
                raise
            if attempt or isinstance(failure, PreparationError):
                raise
            budget.remaining()
    raise PreparationError("Public artifact download did not complete")


def small_member(archive: zipfile.ZipFile, name: str, maximum: int = 2 * MIB) -> bytes:
    info = archive.getinfo(name)
    if info.file_size > maximum:
        raise PreparationError("Archive metadata exceeds its byte limit")
    return archive.read(info)


def inspect_jarjar(archive: zipfile.ZipFile, budget: Budget | None) -> list[dict]:
    """Validate declared nested libraries without extracting or executing any code."""
    metadata = json.loads(small_member(archive, "META-INF/jarjar/metadata.json"))
    jars = metadata.get("jars") if isinstance(metadata, dict) else None
    if not isinstance(jars, list) or len(jars) > 128:
        raise PreparationError("Invalid or oversized Jar-in-Jar metadata")
    rows, paths = [], set()
    expanded_bytes = 0
    for declared in jars:
        if budget:
            budget.remaining()
        if not isinstance(declared, dict) or not isinstance(declared.get("path"), str):
            raise PreparationError("Invalid Jar-in-Jar library declaration")
        path = declared["path"]
        safe_relative(path)
        if len(path) > 1024 or not path.endswith(".jar") or path in paths:
            raise PreparationError("Unsafe or duplicate Jar-in-Jar library path")
        paths.add(path)
        if path not in archive.namelist():
            raise PreparationError("Declared Jar-in-Jar library is missing from its container")
        info = archive.getinfo(path)
        expanded_bytes += info.file_size
        if (info.is_dir() or stat.S_ISLNK(info.external_attr >> 16) or info.flag_bits & 1
                or info.file_size > 64 * MIB or expanded_bytes > 256 * MIB):
            raise PreparationError("Jar-in-Jar libraries exceed safe inspection bounds")
        raw = small_member(archive, path, 64 * MIB)
        identifier, version = declared.get("identifier", {}), declared.get("version", {})
        if not isinstance(identifier, dict) or not isinstance(version, dict):
            raise PreparationError("Invalid Jar-in-Jar identity/version metadata")
        row = {"path": path, "group": str(identifier.get("group", ""))[:256],
               "artifact": str(identifier.get("artifact", "unknown"))[:256],
               "artifact_version": str(version.get("artifactVersion", "unknown"))[:256],
               "version_range": str(version.get("range", "unknown"))[:256],
               "bytes": len(raw), "sha256": hashlib.sha256(raw).hexdigest(), "mods": []}
        with zipfile.ZipFile(io.BytesIO(raw)) as nested:
            if len(nested.infolist()) > 200_000:
                raise PreparationError("Nested library ZIP directory exceeds the entry limit")
            names = set(nested.namelist())
            row["contains_java_classes"] = any(name.endswith(".class") for name in names)
            toml_path = next((name for name in ("META-INF/neoforge.mods.toml", "META-INF/mods.toml") if name in names), None)
            if toml_path:
                mod_metadata = tomllib.loads(small_member(nested, toml_path).decode("utf-8"))
                row["metadata_path"] = toml_path
                row["mods"] = [{"id": str(mod.get("modId", "unknown"))[:256],
                                "version": str(mod.get("version", "unknown"))[:256]}
                               for mod in mod_metadata.get("mods", [])]
            if not row["contains_java_classes"] and not toml_path and not {
                    "fabric.mod.json", "META-INF/jarjar/metadata.json"}.intersection(names):
                raise PreparationError("Declared nested library has no Java or loader metadata")
        rows.append(row)
    return rows


def module_descriptor_identity(raw: bytes) -> tuple[str, set[str]]:
    """Read module identity/provides metadata only; never load or execute classes."""
    if len(raw) > MIB or raw[:4] != b"\xca\xfe\xba\xbe":
        raise PreparationError("Invalid bounded module-info.class")
    offset = 8
    def u2():
        nonlocal offset
        value = struct.unpack_from(">H", raw, offset)[0]
        offset += 2
        return value
    def u4():
        nonlocal offset
        value = struct.unpack_from(">I", raw, offset)[0]
        offset += 4
        return value
    pool = {}
    count, index = u2(), 1
    while index < count:
        tag = raw[offset]
        offset += 1
        if tag == 1:
            length = u2()
            pool[index] = raw[offset:offset + length].decode("utf-8")
            offset += length
        elif tag in (7, 8, 16, 19, 20):
            pool[index] = (tag, u2())
        elif tag in (3, 4, 9, 10, 11, 12, 17, 18):
            offset += 4
        elif tag in (5, 6):
            offset += 8
            index += 1
        elif tag == 15:
            offset += 3
        else:
            raise PreparationError("Unsupported module descriptor constant type")
        index += 1
    offset += 6  # access, this, super
    interface_count = u2()
    offset += 2 * interface_count
    for _ in range(2):  # fields and methods
        for _ in range(u2()):
            offset += 6
            for _ in range(u2()):
                u2()
                length = u4()
                offset += length
    for _ in range(u2()):
        name, length = pool[u2()], u4()
        end = offset + length
        if name != "Module":
            offset = end
            continue
        module = pool[pool[u2()][1]]
        offset += 4  # module flags and version
        requires_count = u2()
        offset += 6 * requires_count
        for _ in range(2):  # exports and opens
            for _ in range(u2()):
                offset += 4
                target_count = u2()
                offset += 2 * target_count
        uses_count = u2()
        offset += 2 * uses_count
        services = set()
        for _ in range(u2()):
            services.add(pool[pool[u2()][1]].replace("/", "."))
            provider_count = u2()
            offset += 2 * provider_count
        if offset != end or not isinstance(module, str):
            raise PreparationError("Malformed Module attribute")
        return module, services
    raise PreparationError("module-info.class has no Module attribute")


def early_service_identity(archive: zipfile.ZipFile, names: set[str], manifest: dict) -> dict | None:
    descriptor = "module-info.class" if "module-info.class" in names else None
    if manifest.get("Multi-Release", "").lower() == "true":
        versions = [(int(match.group(1)), name) for name in names
                    if (match := re.fullmatch(r"META-INF/versions/(\d+)/module-info.class", name))
                    and int(match.group(1)) <= 21]
        if versions:
            descriptor = max(versions)[1]
    if descriptor:
        module_name, services = module_descriptor_identity(small_member(archive, descriptor, MIB))
        basis = "module-info.class"
    else:
        services = set()
        for service in EARLY_SERVICE_TYPES:
            path = "META-INF/services/" + service
            if path in names and any(line.split("#", 1)[0].strip()
                                     for line in small_member(archive, path, MIB).decode("utf-8").splitlines()):
                services.add(service)
        module_name = manifest.get("Automatic-Module-Name")
        basis = "Automatic-Module-Name" if module_name else "staged_filename"
    matched = sorted(services.intersection(EARLY_SERVICE_TYPES))
    return {"services": matched, "declared_module_name": module_name,
            "module_identity_basis": basis, "module_descriptor": descriptor} if matched else None


def inspect_artifact(path: Path, expected_kind: str | None, budget: Budget | None = None) -> dict:
    with zipfile.ZipFile(path) as archive:
        if len(archive.infolist()) > 200_000:
            raise PreparationError("Artifact ZIP directory exceeds the entry limit")
        names = set(archive.namelist())
        result = {"kind": expected_kind or "mod", "mods": []}
        manifest = {}
        if "META-INF/MANIFEST.MF" in names:
            lines = small_member(archive, "META-INF/MANIFEST.MF").decode("utf-8", "replace")
            lines = re.sub(r"\r?\n ", "", lines)
            manifest = dict(line.split(": ", 1) for line in lines.splitlines() if ": " in line)
        if PRODUCTION:
            services = early_service_identity(archive, names, manifest)
            if services:
                result["early_service_layer"] = services
        embedded = inspect_jarjar(archive, budget) if "META-INF/jarjar/metadata.json" in names else []
        if embedded:
            result["embedded_libraries"] = embedded
            result["packaging"] = "jar-in-jar"
        toml_path = next((name for name in ("META-INF/neoforge.mods.toml", "META-INF/mods.toml") if name in names), None)
        if toml_path:
            metadata = tomllib.loads(small_member(archive, toml_path).decode("utf-8"))
            result["metadata_path"] = toml_path
            for mod in metadata.get("mods", []):
                declared = str(mod.get("version", "unknown"))
                resolved = declared.replace("${file.jarVersion}", manifest.get("Implementation-Version", "${file.jarVersion}"))
                result["mods"].append({"id": str(mod.get("modId", "unknown"))[:256],
                                       "version": resolved[:256], "declared_version": declared[:256]})
            result["loader"] = str(metadata.get("modLoader", "unknown"))[:256]
        elif "fabric.mod.json" in names:
            metadata = json.loads(small_member(archive, "fabric.mod.json"))
            result["metadata_path"] = "fabric.mod.json"
            result["mods"] = [{"id": str(metadata.get("id", "unknown"))[:256],
                               "version": str(metadata.get("version", "unknown"))[:256]}]
            result["fabric_environment"] = str(metadata.get("environment", "*"))[:64]
            result["loader"] = "fabric-metadata-only; runtime compatibility not inferred"
        elif expected_kind is None and not any(name.endswith(".class") for name in names):
            if not embedded:
                raise PreparationError("Expected mod has no mod metadata, Java classes, or valid Jar-in-Jar libraries")
            result["metadata_path"] = "META-INF/jarjar/metadata.json"
            result["loader"] = "Jar-in-Jar aggregate; embedded identities recorded without executing code"
        if expected_kind and (toml_path or "fabric.mod.json" in names or embedded):
            raise PreparationError("Pinned asset unexpectedly contains mod-loader metadata")
        if expected_kind in ("resourcepack", "datapack") and "pack.mcmeta" not in names:
            raise PreparationError("Pinned pack has no root pack.mcmeta")
        if expected_kind == "shader" and not any(name.startswith("shaders/") for name in names):
            raise PreparationError("Pinned shader archive has no root shaders directory")
        if "pack.mcmeta" in names:
            metadata = json.loads(small_member(archive, "pack.mcmeta"))
            result["pack_format"] = metadata.get("pack", {}).get("pack_format")
        if manifest.get("FMLModType"):
            result["fml_mod_type"] = manifest["FMLModType"][:128]
        return result


def copy_owned(source: Path, destination: Path, budget: Budget):
    budget.remaining()
    ensure_directory(destination.parent)
    if destination.exists() or destination.is_symlink():
        raise PreparationError("Duplicate fixture target; no file was overwritten")
    with source.open("rb") as incoming, destination.open("xb") as outgoing:
        while block := incoming.read(MIB):
            budget.remaining()
            outgoing.write(block)


def resolve_one(entry: dict, budget: Budget) -> dict:
    project, file_id = entry["project_id"], entry["file_id"]
    result = dict(entry)
    path = DOWNLOADS / f"{project}-{file_id}.zip"
    try:
        result.update(fetch(project, file_id, path, budget))
        kind = ASSET_KINDS.get(project)
        result.update(inspect_artifact(path, kind, budget))
        filename = f"cf-{project}-{file_id}.zip"
        original_name = result.get("public_response_filename")
        if kind and original_name and original_name.lower().endswith(".zip"):
            filename = original_name
        if project in RESOURCE_ALIASES:
            expected, filename = RESOURCE_ALIASES[project]
            if file_id != expected:
                raise PreparationError("Pinned resource filename mapping changed")
            result["filename_mapping_source"] = (
                "https://www.curseforge.com/minecraft/texture-packs/fa-player-extension/files/8245230"
                if project == 1281029 else "Verified public 1.0.14 Default Options resource order")
        targets = []
        if kind is None:
            rule = CLIENT_ONLY.get(project)
            if rule and (file_id != rule["expected_file_id"] or result["sha256"] != rule["expected_sha256"]):
                raise PreparationError("Client-only placement no longer matches the reviewed artifact bytes")
            filename = f"cf-{project}-{file_id}.jar"
            if PRODUCTION and "early_service_layer" in result:
                original_filename = filename
                filename = f"unyielding-fixture-p{project}-f{file_id}.jar"
                identity = result["early_service_layer"]
                identity.update(staged_filename=filename, previous_fixture_filename=original_filename,
                    effective_module_name=identity["declared_module_name"] or f"unyielding.fixture.p{project}.f{file_id}",
                    jar_bytes_changed=False,
                    reason="Unique production SERVICE module identity; generic cf-numeric filenames collapse to cf in SecureJarHandler3.0.8")
            target = MODS / filename
            if target.exists():
                raise PreparationError("Duplicate staged mod target")
            path.replace(target)
            targets.append(str(target.relative_to(ROOT)))
            result["runtime_sides"] = ["client"] if rule else ["client", "server"]
            if rule:
                result["side_decision"] = {**rule, "server_excluded": True,
                    "basis": "Explicit pinned client placement; not an omission from the client fixture"}
            else:
                # Both paths are immutable views of the same downloaded bytes.
                # Hard links avoid duplicating the large retained mod set on disk.
                budget.remaining()
                server_target = SERVER_MODS / target.name
                os.link(target, server_target, follow_symlinks=False)
                targets.append(str(server_target.relative_to(ROOT)))
                result["side_decision"] = {"server_excluded": False,
                    "basis": "Preserved in both isolated game mods folders; no explicit reviewed server exclusion",
                    "server_staging": "Hard link to the same immutable client artifact bytes; no JAR rewriting"}
        else:
            folder = {"resourcepack": "resourcepacks", "datapack": "datapacks", "shader": "shaderpacks"}[kind]
            # Global Packs reads resourcepacks as data on both sides; keep that behavior.
            for run in RUNS if kind != "shader" else [RUNS[1]]:
                target = run / folder / filename
                copy_owned(path, target, budget)
                targets.append(str(target.relative_to(ROOT)))
            path.unlink()
            result["runtime_sides"] = ["client"] if kind == "shader" else ["client", "server"]
            result["side_decision"] = {"basis": "Shader archives are client resources; Global Packs retains resource/data directories on both sides"}
        result.update(status="resolved", staged_paths=targets)
    except Exception as failure:
        result.update(status="failed", error=safe_error(failure))
    return result


def properties() -> dict[str, str]:
    values = {}
    for line in (ROOT / "gradle.properties").read_text().splitlines():
        if "=" in line and not line.lstrip().startswith("#"):
            name, value = line.split("=", 1)
            values[name.strip()] = value.strip()
    return values


def provided_entry(entry: dict, definition: dict, values: dict, budget: Budget) -> dict:
    if entry["file_id"] != definition["expected_file_id"]:
        raise PreparationError("Classpath replacement does not match the pinned manifest file")
    version_id = values.get(definition["version_property"])
    if version_id != definition["expected_version_id"]:
        raise PreparationError("Development classpath dependency changed; update explicit fixture provenance")
    module = definition["module"]
    cache = Path(os.environ.get("GRADLE_USER_HOME", str(Path.home() / ".gradle")))
    candidates = list((cache / "caches/modules-2/files-2.1/maven.modrinth" / module / version_id).glob("*/*.jar"))
    candidates = [path for path in candidates if not path.name.endswith(("-sources.jar", "-javadoc.jar"))]
    if not candidates:
        raise PreparationError("Required baseline dependency is absent from the already-built Gradle cache: " + module)
    hashes = {hash_file(path, budget): path for path in candidates}
    if len(hashes) != 1:
        raise PreparationError("Baseline dependency resolves to multiple different artifacts: " + module)
    digest, path = next(iter(hashes.items()))
    if PRODUCTION:
        inspected = inspect_artifact(path, None, budget)
        filename = module + "-" + definition["runtime_version"] + ".jar"
        if "early_service_layer" in inspected:
            original_filename = filename
            filename = f"unyielding-fixture-p{entry['project_id']}-f{entry['file_id']}.jar"
            identity = inspected["early_service_layer"]
            identity.update(staged_filename=filename, previous_fixture_filename=original_filename,
                effective_module_name=identity["declared_module_name"] or f"unyielding.fixture.p{entry['project_id']}.f{entry['file_id']}",
                jar_bytes_changed=False,
                reason="Unique production SERVICE module identity for the verified published dependency")
        targets = []
        for run in RUNS:
            target = run / "mods" / filename
            copy_owned(path, target, budget)
            targets.append(str(target.relative_to(ROOT)))
        return {**entry, **inspected, "status": "provided_as_production_jar",
                "reason": "The verified published dependency is staged as a normal release JAR in each isolated mods folder",
                "runtime_sides": ["client", "server"], "staged_paths": targets,
                "side_decision": {"basis": "Published dependency JAR on both installed-release runtimes"},
                "original_version": definition["original_version"], "runtime_version": definition["runtime_version"],
                "same_version": definition["original_version"] == definition["runtime_version"],
                "runtime_coordinate": f"maven.modrinth:{module}:{version_id}",
                "runtime_bytes": path.stat().st_size, "runtime_sha256": digest,
                "sha256": digest, "bytes": path.stat().st_size,
                "runtime_metadata": inspected, "source_page": definition["source_url"]}
    return {**entry, "status": "provided_by_classpath", "reason": "Avoid duplicate mod IDs on the development classpath",
            "runtime_sides": ["client", "server"],
            "side_decision": {"basis": "Pinned baseline runtime dependency is provided to both fixture classpaths"},
            "original_version": definition["original_version"], "runtime_version": definition["runtime_version"],
            "same_version": definition["original_version"] == definition["runtime_version"],
            "runtime_coordinate": f"maven.modrinth:{module}:{version_id}",
            "runtime_bytes": path.stat().st_size, "runtime_sha256": digest,
            "runtime_metadata": inspect_artifact(path, None, budget), "source_page": definition["source_url"]}


def safe_relative(name: str) -> PurePosixPath:
    path = PurePosixPath(name)
    if "\\" in name or "\0" in name or path.is_absolute() or any(part in ("..", "") or ":" in part for part in path.parts):
        raise PreparationError("Unsafe override archive path")
    return path


SENSITIVE = re.compile(r"(?im)[\"']?(?:password|api[_-]?key|access[_-]?token|refresh[_-]?token|client[_-]?secret|auth[_-]?token|discord[_-]?token|webhook(?:url)?)[\"']?\s*[:=]\s*[\"']?[^\s\"'#,}\]]+")


def override_reason(path: PurePosixPath) -> str | None:
    parts = tuple(part.lower() for part in path.parts)
    name = parts[-1] if parts else ""
    if not parts or parts[0] not in {"config", "datapacks", "resourcepacks", "shaderpacks", "emotes"}:
        return "Not an allowed static configuration/data/resource directory"
    if any(part in {"saves", "world", "worlds", "playerdata", "players", "accounts", "credentials", "sessions", "cache", "caches", "logs", "screenshots", "backups"} for part in parts):
        return "World/player/account/cache data is excluded"
    if name in {"servers.dat", "servers.dat_old", "usercache.json", "usernamecache.json", "launcher_accounts.json", "launcher_profiles.json", "options.txt", "keybindings.txt", "optionsof.txt", "optionsshaders.txt"}:
        return "User options, accounts and server lists are excluded"
    if name in {"defaultoptions-common.toml", "iris.properties"}:
        return "Replaced by explicit fixture-only resource order / disabled-shader settings"
    if any(word in name for word in ("credential", "password", "account", "secret", "access_token", "refresh_token")):
        return "Potential account or credential file is excluded"
    if name.endswith((".pem", ".key", ".p12", ".keystore", ".sqlite", ".sqlite3", ".db")):
        return "Credential or state database file is excluded"
    return None


def configure_optimizer(archive: zipfile.ZipFile, report: dict, budget: Budget) -> set[str]:
    """Freeze the pack's supplied policy; do not execute or replace its provider."""
    originals = {}
    for relative, expected in ((OPTIMIZER_CONFIG, OPTIMIZER_CONFIG_SHA256),
                               (OPTIMIZER_DATABASE, OPTIMIZER_DATABASE_SHA256),
                               (OPTIMIZER_OVERRIDE, OPTIMIZER_OVERRIDE_SHA256)):
        budget.remaining()
        raw = small_member(archive, "overrides/" + relative, MIB)
        if hashlib.sha256(raw).hexdigest() != expected:
            raise PreparationError("Archived Mods Optimizer policy differs from the reviewed source")
        originals[relative] = raw
        for run in RUNS:
            target = run / relative
            if target.is_symlink() or not target.is_file() or target.stat().st_size != len(raw):
                raise PreparationError("Archived Mods Optimizer policy was not safely staged on both sides")
            if target.read_bytes() != raw:
                raise PreparationError("Staged Mods Optimizer policy differs from its source bytes")
    checksum = small_member(archive, "overrides/" + OPTIMIZER_DATABASE + ".sha256", 256)
    if checksum.decode("ascii").strip() != OPTIMIZER_DATABASE_SHA256:
        raise PreparationError("Archived Mods Optimizer database checksum does not match")
    database = json.loads(originals[OPTIMIZER_DATABASE])
    overrides = json.loads(originals[OPTIMIZER_OVERRIDE])
    for document in (database, overrides):
        if not isinstance(document, dict):
            raise PreparationError("Mods Optimizer policy is not an object")
        for side in ("client", "server", "both"):
            ids = document.get(side, [])
            if (not isinstance(ids, list) or len(ids) > 4096
                    or any(not isinstance(mod_id, str) or not re.fullmatch(r"[A-Za-z0-9_-]{1,128}", mod_id)
                           for mod_id in ids)):
                raise PreparationError("Mods Optimizer policy has an invalid side list")
    client_ids = set(database.get("client", [])) | set(overrides.get("client", []))
    # The pinned override has only placeholder entries. Still apply its explicit
    # server/both overrides rather than granting a client exemption over them.
    client_ids -= set(overrides.get("server", [])) | set(overrides.get("both", []))
    original = originals[OPTIMIZER_CONFIG]
    setting = b'allowRemoteDatabase = "true"'
    if original.count(setting) != 1:
        raise PreparationError("Archived Mods Optimizer remote-update setting is not the reviewed value")
    effective = original.replace(setting, b'allowRemoteDatabase = "false"')
    if tomllib.loads(effective.decode("utf-8")).get("Database", {}).get("allowRemoteDatabase") != "false":
        raise PreparationError("Mods Optimizer remote database refresh was not disabled")
    # This provider expects a quoted string, not a TOML boolean. Only that value
    # changes; debug settings, supplied database and override bytes stay intact.
    effective_sha = hashlib.sha256(effective).hexdigest()
    for run in RUNS:
        budget.remaining()
        target = run / OPTIMIZER_CONFIG
        temporary = target.with_suffix(".toml.fixture.tmp")
        with temporary.open("xb") as output:
            output.write(effective)
        temporary.replace(target)
    for row in report["overrides"]:
        if row["path"] == OPTIMIZER_CONFIG:
            row.update(status="modified_fixture", source_sha256=OPTIMIZER_CONFIG_SHA256,
                       sha256=effective_sha, bytes=len(effective), source_bytes=len(original),
                       reason="Only allowRemoteDatabase is changed from the quoted true string to false; freeze the archived classification database")
    report["mods_optimizer_policy"] = {
        "project_id": OPTIMIZER_PROJECT, "file_id": OPTIMIZER_FILE,
        "artifact_sha256": OPTIMIZER_SHA256,
        "source_database": {"archive_path": "overrides/" + OPTIMIZER_DATABASE,
                            "runtime_path": OPTIMIZER_DATABASE, "sha256": OPTIMIZER_DATABASE_SHA256},
        "source_override": {"archive_path": "overrides/" + OPTIMIZER_OVERRIDE,
                            "runtime_path": OPTIMIZER_OVERRIDE, "sha256": OPTIMIZER_OVERRIDE_SHA256},
        "remote_database_updates": False,
        "configuration": {"archive_path": "overrides/" + OPTIMIZER_CONFIG,
                          "runtime_path": OPTIMIZER_CONFIG,
                          "original_sha256": OPTIMIZER_CONFIG_SHA256, "effective_sha256": effective_sha,
                          "changed_setting": "Database.allowRemoteDatabase", "original_value": "true",
                          "effective_value": "false", "value_type": "quoted TOML string"},
        "matched_client_ids": [], "reviewed_metadata_candidates": [], "reviewed_alias_candidates": [],
        "primary_evidence_urls": [PACK_PAGE, OPTIMIZER_PAGE, OPTIMIZER_SERVICE_SOURCE, OPTIMIZER_RENAME_SOURCE],
        "scope": "Archived database matches, one exact same-artifact provider-ID alias, and separately reviewed exact metadata cases retain distinct classification sources. Classification is a rename candidate, never an automatic missing-mod exemption. Server absence requires an observed regular no-follow .jar.client file with the pinned SHA and the original .jar absent. Every client identity remains required",
    }
    report["generated_settings"].append(
        "Mods Optimizer remote database updates disabled on both sides; archived database/override preserved and their hashes recorded")
    return client_ids


def staged_client_mod(entry: dict) -> Path:
    if not PRODUCTION:
        return MODS / f"cf-{entry['project_id']}-{entry['file_id']}.jar"
    candidates = [ROOT / Path(*safe_relative(value).parts) for value in entry.get("staged_paths", [])
                  if (ROOT / Path(*safe_relative(value).parts)).parent == MODS]
    if len(candidates) != 1:
        raise PreparationError("Production artifact requires one authoritative staged client path")
    return candidates[0]


def inspect_optimizer_classification(entry: dict, mod_id: str, rule: tuple, budget: Budget) -> dict:
    """Recheck only the pinned provider-consumed metadata, without executing it."""
    project, file_id, expected_sha, metadata_path, platform_id = rule
    if (entry["project_id"], entry["file_id"], entry["sha256"]) != (project, file_id, expected_sha):
        raise PreparationError("A metadata-classified rename candidate differs from its reviewed project/file/hash")
    if not any(mod.get("id") == mod_id for mod in entry.get("mods", [])):
        raise PreparationError("Metadata-classified artifact has no matching NeoForge top-level identity")
    budget.remaining()
    path = staged_client_mod(entry)
    if (path.is_symlink() or not path.is_file() or path.stat().st_size != entry["bytes"]
            or path.stat().st_size > MAX_FILE):
        raise PreparationError("Metadata-classified artifact is not the bounded staged client file")
    with zipfile.ZipFile(path) as archive:
        raw = small_member(archive, metadata_path, MIB)
        if metadata_path == "fabric.mod.json":
            metadata = json.loads(raw)
            if metadata.get("id") != mod_id or metadata.get("environment") != "client":
                raise PreparationError("Pinned Fabric classification metadata differs from the reviewed evidence")
            field, value = "environment", "client"
        elif metadata_path in {"META-INF/mods.toml", "META-INF/neoforge.mods.toml"}:
            metadata = tomllib.loads(raw.decode("utf-8"))
            mods = metadata.get("mods", [])
            dependencies = metadata.get("dependencies", {}).get(mod_id, [])
            if (not mods or mods[0].get("modId") != mod_id or not dependencies
                    or dependencies[0].get("modId") != platform_id
                    or dependencies[0].get("side") != "CLIENT"):
                raise PreparationError("Pinned platform-dependency classification differs from the reviewed evidence")
            field, value = f"dependencies.{mod_id}[0].side", "CLIENT"
        else:
            raise PreparationError("Unreviewed metadata classification path")
    budget.remaining()
    result = {
        "id": mod_id, "project_id": project, "file_id": file_id, "sha256": expected_sha,
        "metadata_path": metadata_path, "field": field, "value": value,
        "source_url": entry["download_url"], "provider_source_url": OPTIMIZER_CLASSIFIER_SOURCE,
        "observed_run_url": OPTIMIZER_OBSERVED_RUN,
        "rationale": "The exact pinned provider interprets this inspected metadata as CLIENT, corroborated by its Run10 disable log. This is provider behavior, not a universal physical-side guarantee or an archived-database entry. A new actual rename and matching whole-file SHA are still required",
    }
    if platform_id:
        result["platform_dependency"] = platform_id
    return result


def optimizer_candidate_record(entry: dict, mod_id: str, classification_source: str) -> dict:
    candidate = "server" in entry["runtime_sides"]
    renamed = SERVER_MODS / (staged_client_mod(entry).name + ".client")
    sources = {
        "archived_pack_database": "Exact top-level ID is in the archived pack database's client list",
        "pinned_mod_metadata": "Exact pinned metadata is interpreted as CLIENT by the pinned provider; separate reviewed metadata evidence records the field and observed prior behavior",
        "archived_pack_database_alias": "The sole reviewed provider ID betterbiomeblend is in the archived client database; the same pinned top-level JAR declares NeoForge ID betterbiomereblend",
    }
    if classification_source not in sources:
        raise PreparationError("Unreviewed Mods Optimizer classification source")
    evidence = [PACK_PAGE, OPTIMIZER_PAGE, OPTIMIZER_RENAME_SOURCE]
    if classification_source == "pinned_mod_metadata":
        evidence += [OPTIMIZER_CLASSIFIER_SOURCE, OPTIMIZER_OBSERVED_RUN]
    elif classification_source == "archived_pack_database_alias":
        evidence += [OPTIMIZER_CLASSIFIER_SOURCE, OPTIMIZER_ALIAS_OBSERVED_RUN]
    return {
        "classification": "client", "classification_source": classification_source, "matched_ids": [mod_id],
        "database_sha256": OPTIMIZER_DATABASE_SHA256, "override_sha256": OPTIMIZER_OVERRIDE_SHA256,
        "server_disable_candidate": candidate,
        "expected_server_renamed_path": str(renamed.relative_to(ROOT)),
        "expected_sha256": entry["sha256"],
        "primary_evidence_urls": evidence,
        "reason": sources[classification_source] + "; actual provider rename and matching bytes are required before accepting absence on the server" if candidate
                  else "Archived client classification agrees with an already-reviewed static server exclusion; no additional omission",
    }


def inspect_optimizer_alias(entry: dict, client_ids: set[str], budget: Budget) -> dict:
    """Validate the one reviewed top-level alias; never infer aliases generically."""
    project, file_id, expected_sha = OPTIMIZER_ALIAS_PIN
    mod_id, provider_id = "betterbiomereblend", "betterbiomeblend"
    if (entry["project_id"], entry["file_id"], entry["sha256"]) != OPTIMIZER_ALIAS_PIN:
        raise PreparationError("The database alias candidate differs from its reviewed project/file/hash")
    if provider_id not in client_ids or mod_id in client_ids:
        raise PreparationError("The reviewed provider alias no longer matches the archived client database")
    if entry.get("mods") != [{"id": mod_id, "version": "1.5.2", "declared_version": "1.5.2"}]:
        raise PreparationError("The reviewed alias has different top-level NeoForge metadata")
    budget.remaining()
    path = staged_client_mod(entry)
    if (path.is_symlink() or not path.is_file() or path.stat().st_size != entry["bytes"]
            or path.stat().st_size != 275755):
        raise PreparationError("The database alias candidate is not the bounded staged client artifact")
    if hashlib.sha256(path.read_bytes()).hexdigest() != expected_sha:
        raise PreparationError("The staged database alias artifact does not match its reviewed checksum")
    runtime_path, provider_path = "META-INF/neoforge.mods.toml", "fabric.mod.json"
    with zipfile.ZipFile(path) as archive:
        runtime = tomllib.loads(small_member(archive, runtime_path, MIB).decode("utf-8"))
        provider = json.loads(small_member(archive, provider_path, MIB))
        manifest = small_member(archive, "META-INF/MANIFEST.MF", MIB).decode("utf-8")
        mods = runtime.get("mods", [])
        if (len(mods) != 1 or mods[0].get("modId") != mod_id or mods[0].get("version") != "1.5.2"
                or provider.get("id") != provider_id or provider.get("version") != "1.5.2"
                or provider.get("environment") != "*"):
            raise PreparationError("Same-artifact provider and NeoForge alias declarations differ from the reviewed evidence")
        # With the fixed cf-P-F.jar filename, these exact manifest attributes and
        # absence of legacy Forge TOML select FABRIC in the pinned provider.
        if ("META-INF/mods.toml" in archive.namelist()
                or "Fabric-Gradle-Version: 8.11" not in manifest.splitlines()
                or "Fabric-Loader-Version: 0.16.9" not in manifest.splitlines()):
            raise PreparationError("The reviewed alias no longer selects the pinned provider's Fabric parser")
    budget.remaining()
    return {
        "id": mod_id, "provider_id": provider_id, "project_id": project, "file_id": file_id,
        "sha256": expected_sha, "runtime_metadata_path": runtime_path,
        "provider_metadata_path": provider_path, "database_id": provider_id,
        "database_classification": "client", "source_url": entry["download_url"],
        "provider_source_url": OPTIMIZER_CLASSIFIER_SOURCE,
        "observed_run_url": OPTIMIZER_ALIAS_OBSERVED_RUN,
        "rationale": "One original top-level JAR declares NeoForge betterbiomereblend and Fabric betterbiomeblend. The pinned provider selects its Fabric metadata (environment '*', initially BOTH), then the frozen archived database changes that exact provider ID to CLIENT, as observed in Run12. This is not a nested mod or a general alias exemption; actual renamed bytes and original absence remain required",
    }


def record_optimizer_candidates(report: dict, client_ids: set[str], budget: Budget):
    """Record exact reviewed policy matches without changing physical placement."""
    resolved = [entry for entry in report["manifest_entries"]
                if entry.get("status") == "resolved" and entry.get("kind") == "mod"]
    provider = next((entry for entry in resolved if entry["project_id"] == OPTIMIZER_PROJECT), None)
    if not provider or provider["file_id"] != OPTIMIZER_FILE or provider.get("sha256") != OPTIMIZER_SHA256:
        raise PreparationError("Mods Optimizer provider differs from the reviewed pinned artifact")
    matches = [(entry, mod["id"]) for entry in resolved for mod in entry.get("mods", [])
               if mod["id"] in client_ids]
    if {mod_id for _, mod_id in matches} != set(OPTIMIZER_CLIENT_CANDIDATES):
        raise PreparationError("Archived Mods Optimizer client matches differ from the reviewed 29 identities")
    for entry, mod_id in matches:
        budget.remaining()
        expected = OPTIMIZER_CLIENT_CANDIDATES[mod_id]
        if (entry["project_id"], entry["file_id"], entry["sha256"]) != expected:
            raise PreparationError("A Mods Optimizer rename candidate differs from the reviewed project/file/hash")
        entry["pack_optimizer"] = optimizer_candidate_record(entry, mod_id, "archived_pack_database")
    metadata_candidates = []
    by_project = {entry["project_id"]: entry for entry in resolved}
    for mod_id, rule in OPTIMIZER_METADATA_CANDIDATES.items():
        entry = by_project.get(rule[0])
        if not entry or mod_id in client_ids or "pack_optimizer" in entry:
            raise PreparationError("Metadata classification is missing, duplicated, or incorrectly attributed to the archived database")
        metadata_candidates.append(inspect_optimizer_classification(entry, mod_id, rule, budget))
        entry["pack_optimizer"] = optimizer_candidate_record(entry, mod_id, "pinned_mod_metadata")
    alias_entry = by_project.get(OPTIMIZER_ALIAS_PIN[0])
    if not alias_entry or "pack_optimizer" in alias_entry:
        raise PreparationError("The reviewed database alias candidate is missing or duplicated")
    alias = inspect_optimizer_alias(alias_entry, client_ids, budget)
    alias_entry["pack_optimizer"] = optimizer_candidate_record(
        alias_entry, alias["id"], "archived_pack_database_alias")
    policy = report["mods_optimizer_policy"]
    policy["matched_client_ids"] = sorted({mod_id for _, mod_id in matches})
    policy["matched_artifact_count"] = len(matches)
    policy["reviewed_metadata_candidates"] = sorted(metadata_candidates, key=lambda row: row["project_id"])
    policy["reviewed_metadata_candidate_count"] = len(metadata_candidates)
    policy["reviewed_alias_candidates"] = [alias]
    policy["database_server_rename_candidate_count"] = sum(
        bool(entry["pack_optimizer"]["server_disable_candidate"]) for entry, _ in matches)
    policy["metadata_server_rename_candidate_count"] = sum(
        bool(entry.get("pack_optimizer", {}).get("server_disable_candidate"))
        for entry in resolved if entry.get("pack_optimizer", {}).get("classification_source") == "pinned_mod_metadata")
    policy["alias_server_rename_candidate_count"] = int(alias_entry["pack_optimizer"]["server_disable_candidate"])
    policy["server_rename_candidate_count"] = sum(
        bool(entry.get("pack_optimizer", {}).get("server_disable_candidate")) for entry in resolved)
    policy["placement_changed_by_preparer"] = False


def configure_client_early_window(archive: zipfile.ZipFile, report: dict, budget: Budget):
    """Preserve release provider, or retain the explicitly scoped legacy dev fixture."""
    budget.remaining()
    original = small_member(archive, "overrides/" + CLIENT_FML_CONFIG, MIB)
    if hashlib.sha256(original).hexdigest() != CLIENT_FML_CONFIG_SHA256:
        raise PreparationError("Archived client FML configuration differs from the reviewed source")
    config = tomllib.loads(original.decode("utf-8"))
    old = b'earlyWindowProvider = "drippy_early_window"'
    if (original.count(old) != 1 or config.get("earlyWindowProvider") != "drippy_early_window"
            or config.get("earlyWindowControl") is not True
            or config.get("earlyWindowSkipGLVersions") != []):
        raise PreparationError("Archived early-window settings differ from the reviewed values")
    for run in RUNS:
        target = run / CLIENT_FML_CONFIG
        if (target.is_symlink() or not target.is_file() or target.stat().st_size != len(original)
                or target.read_bytes() != original):
            raise PreparationError("Original FML configuration was not safely staged on both sides")
    if PRODUCTION:
        report["client_early_window_configuration"] = {
            "archive_path": "overrides/" + CLIENT_FML_CONFIG,
            "runtime_path": CLIENT_FML_CONFIG, "side": "client",
            "original_sha256": CLIENT_FML_CONFIG_SHA256,
            "effective_sha256": CLIENT_FML_CONFIG_SHA256,
            "original_value": "drippy_early_window", "effective_value": "drippy_early_window",
            "configuration_changed": False, "server_configuration_changed": False,
            "preserved_settings": {"earlyWindowControl": True, "earlyWindowSkipGLVersions": []},
            "mod_artifact_changes": [], "actual_provider": "Requires runtime evidence; configuration is not proof of selection",
            "reason": "Production release baseline retains the exact approved source configuration and both Drippy JARs",
        }
        return
    effective = original.replace(old, b'earlyWindowProvider = "fmlearlywindow"')
    expected = dict(config)
    expected["earlyWindowProvider"] = "fmlearlywindow"
    if tomllib.loads(effective.decode("utf-8")) != expected:
        raise PreparationError("Client early-window change altered another FML setting")
    target = RUNS[1] / CLIENT_FML_CONFIG
    temporary = target.with_suffix(".toml.fixture.tmp")
    with temporary.open("xb") as output:
        output.write(effective)
    temporary.replace(target)
    effective_sha = hashlib.sha256(effective).hexdigest()
    for row in report["overrides"]:
        if row["path"] == CLIENT_FML_CONFIG:
            row.pop("sha256", None)
            row.pop("bytes", None)
            row.update(status="modified_fixture", source_sha256=CLIENT_FML_CONFIG_SHA256,
                       source_bytes=len(original), effective_by_side={
                           "server": {"sha256": CLIENT_FML_CONFIG_SHA256, "bytes": len(original)},
                           "client": {"sha256": effective_sha, "bytes": len(effective)}},
                       reason="Only the client earlyWindowProvider changes to the built-in fmlearlywindow; all other FML settings and the server configuration retain their source bytes")
    report["client_early_window_configuration"] = {
        "archive_path": "overrides/" + CLIENT_FML_CONFIG, "runtime_path": CLIENT_FML_CONFIG,
        "side": "client", "original_sha256": CLIENT_FML_CONFIG_SHA256,
        "effective_sha256": effective_sha, "changed_setting": "earlyWindowProvider",
        "original_value": "drippy_early_window", "effective_value": "fmlearlywindow",
        "preserved_settings": {"earlyWindowControl": True, "earlyWindowSkipGLVersions": []},
        "server_configuration_changed": False, "mod_artifact_changes": [],
        "retained_drippy_module": {"project_id": 1390924, "file_id": 8552908,
                                   "sha256": "7ea6fd30ccb87a6532c66af5472e7d8dccd1d66da944081fda8050701e232870"},
        "primary_evidence_urls": [
            "https://maven.neoforged.net/releases/net/neoforged/fancymodloader/earlydisplay/4.0.44/earlydisplay-4.0.44-sources.jar",
            "https://maven.neoforged.net/releases/net/neoforged/fancymodloader/loader/4.0.44/loader-4.0.44-sources.jar",
            "https://maven.neoforged.net/releases/net/neoforged/neoforge/21.1.249/neoforge-21.1.249-sources.jar"],
        "reason": "The source requests an unavailable drippy early-window provider in this development launcher. FML's built-in provider negotiates a real supported OpenGL context and hands the same window to Minecraft. This CI setup choice does not spoof capabilities, patch renderer code or remove any renderer mod; actual initialized GL vendor/renderer/version remain runtime evidence",
    }
    report["generated_settings"].append(
        "Client-only FML earlyWindowProvider drippy_early_window -> fmlearlywindow; all other FML settings, server config and original Drippy/ThreatenGL/Ixeris artifacts retained; real context negotiation without GL capability spoofing")
    budget.remaining()


def extract_overrides(archive: zipfile.ZipFile, report: dict, budget: Budget) -> set[str]:
    infos = [info for info in archive.infolist() if info.filename.startswith("overrides/") and not info.is_dir()]
    if len(infos) > 10_000 or sum(info.file_size for info in infos) > MAX_OVERRIDES:
        raise PreparationError("Override archive exceeds its extraction budget")
    original_defaults = tomllib.loads(small_member(archive, "overrides/config/defaultoptions-common.toml").decode("utf-8"))
    order = original_defaults.get("defaultResourcePacks", [])
    if not isinstance(order, list) or len(order) > 128 or any(not isinstance(value, str) or len(value) > 512 for value in order):
        raise PreparationError("Invalid default resource-pack order")
    report["resource_pack_order"] = order
    records = report["overrides"]
    for info in infos:
        budget.remaining()
        relative = safe_relative(info.filename).relative_to("overrides")
        if stat.S_ISLNK(info.external_attr >> 16) or info.flag_bits & 1:
            raise PreparationError("Override archive contains a link or encrypted entry")
        row = {"path": str(relative), "bytes": info.file_size}
        reason = override_reason(relative)
        if reason:
            row.update(status="omitted", reason=reason)
            records.append(row)
            continue
        if info.file_size > 192 * MIB:
            raise PreparationError("Override entry exceeds its extraction byte limit")
        # Only text configuration is examined for credential keys; contents never enter evidence.
        if relative.parts[0] == "config" and relative.suffix.lower() in {".json", ".json5", ".toml", ".cfg", ".conf", ".properties", ".txt", ".yaml", ".yml"}:
            if info.file_size > 8 * MIB:
                row.update(status="omitted", reason="Configuration exceeds safe credential-inspection bound")
                records.append(row)
                continue
            text = archive.read(info).decode("utf-8", "replace")
            if SENSITIVE.search(text):
                row.update(status="omitted", reason="Potential nonempty credential/webhook setting; contents not copied or recorded")
                records.append(row)
                continue
            if str(relative) == "config/global_packs.toml":
                global_packs = tomllib.loads(text)
                if global_packs.get("enable_system_global_packs", False):
                    raise PreparationError("System-global pack folders are not allowed in the fixture")
                for section in ("resourcepacks", "datapacks"):
                    for mode in ("required", "optional"):
                        for folder in global_packs.get(section, {}).get(mode, []):
                            safe_relative(folder)
        digest = hashlib.sha256()
        targets = RUNS if relative.parts[0] != "shaderpacks" else [RUNS[1]]
        for index, run in enumerate(targets):
            target = run.joinpath(*relative.parts)
            ensure_directory(target.parent)
            if target.exists() or target.is_symlink():
                raise PreparationError("Duplicate override target; no file was overwritten")
            size = 0
            with archive.open(info) as incoming, target.open("xb") as outgoing:
                while block := incoming.read(MIB):
                    budget.remaining()
                    size += len(block)
                    if size > info.file_size:
                        raise PreparationError("Override expanded beyond its declared size")
                    if index == 0:
                        digest.update(block)
                    outgoing.write(block)
            if size != info.file_size:
                raise PreparationError("Truncated override entry")
        row.update(status="extracted", sha256=digest.hexdigest(), sides=["client"] if len(targets) == 1 else ["server", "client"])
        records.append(row)
    for run in RUNS:
        ensure_directory(run / "config")
        (run / "config/defaultoptions-common.toml").write_text("# Fixture: only public pack resource order is retained.\ndefaultResourcePacks = " + json.dumps(order, ensure_ascii=True) + "\n", encoding="utf-8")
        (run / "config/iris.properties").write_text("# Fixture: software OpenGL; do not activate a shader pack.\nenableShaders=false\n", encoding="utf-8")
        for folder in ("datapacks", "resourcepacks", "global_packs/required_resources", "global_packs/required_data", "global_packs/optional_data"):
            ensure_directory(run / folder)
    report["generated_settings"] = [
        "Original account/server/options/keybinding data excluded",
        "Only defaultResourcePacks retained from public Default Options configuration",
        "Shaders explicitly disabled; shader archives retained only on the client",
        "Global Packs relative folder configuration retained; system-global folders forbidden",
        "Runner supplies localhost-only disposable world, low view/simulation distance and independent cache",
    ]
    configure_client_early_window(archive, report, budget)
    return configure_optimizer(archive, report, budget)


def save_report(report: dict):
    ensure_directory(REPORT_PATH.parent)
    temporary = REPORT_PATH.with_suffix(".json.tmp")
    temporary.write_text(json.dumps(report, indent=2, ensure_ascii=True) + "\n", encoding="utf-8")
    temporary.replace(REPORT_PATH)


def main() -> int:
    global PRODUCTION, RUNS, MODS, SERVER_MODS, REPORT_PATH
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--deadline-seconds", type=int, default=480)
    parser.add_argument("--workers", type=int, default=8)
    parser.add_argument("--production", action="store_true",
                        help="Stage ordinary installed-release mods and preserve the original early-window provider")
    args = parser.parse_args()
    PRODUCTION = args.production
    if PRODUCTION:
        RUNS = [ROOT / "run-production-server", ROOT / "run-production-client"]
        MODS, SERVER_MODS = RUNS[1] / "mods", RUNS[0] / "mods"
        REPORT_PATH = ROOT / "build/production-provenance.json"
    report = {
        "schema": 1, "fixture": "Unyielding-derived 1.0.14 standalone replacement",
        "preparation_status": "running", "runtime_ready": False,
        "source": {"project_id": PACK_PROJECT, "file_id": PACK_FILE, "source_page": PACK_PAGE,
                   "coordinate": coordinate(PACK_PROJECT, PACK_FILE), "expected_sha256": PACK_SHA256},
        "not_exact_fullpack": True, "not_user_hardware_performance": True,
        "manifest_entries": [], "overrides": [], "resource_pack_order": [], "errors": [],
        "artifact_policy": "Only this JSON report is evidence; never upload downloaded JARs, overrides, assets or caches",
        "runtime_mode": "installed_release" if PRODUCTION else "legacy_development_classpath",
    }
    started = time.monotonic()
    budget = None
    try:
        if os.environ.get("GITHUB_ACTIONS", "").lower() != "true":
            raise PreparationError("This preparer is restricted to disposable GitHub Actions runners")
        seconds = min(480, max(1, args.deadline_seconds))
        marker = ROOT / ".ci-verification-start"
        if marker.exists():
            elapsed = time.time() - float(marker.read_text().strip())
            seconds = min(seconds, (2520 if PRODUCTION else 1800) - max(0, elapsed))
        if seconds < 20:
            raise PreparationError("Insufficient job budget: reserve the final five minutes for cleanup/evidence")
        # Ten seconds of headroom for bounded socket teardown and the final report.
        budget = Budget(seconds - 10)
        report["time_budget_seconds"] = seconds
        report["parallel_downloads"] = min(8, max(1, args.workers))
        for directory in (DOWNLOADS, MODS, SERVER_MODS, *RUNS):
            ensure_directory(directory)
        if any(MODS.glob("*.jar*")) or any(SERVER_MODS.glob("*.jar*")):
            raise PreparationError("Refusing to mix an existing mod set into a fresh fullpack fixture")
        if shutil.disk_usage(ROOT).free < 2 * 1024 * MIB:
            raise PreparationError("Less than 2 GiB free before preparing the bounded fixture")
        for run in RUNS:
            if any((run / folder).exists() for folder in ("world", "saves", "playerdata", "accounts", "cache")):
                raise PreparationError("Fullpack preparation requires independent fresh run directories")
        pack_path = DOWNLOADS / "public-unyielding-1.0.14.zip"
        report["source"].update(fetch(PACK_PROJECT, PACK_FILE, pack_path, budget))
        if report["source"]["sha256"] != PACK_SHA256:
            raise PreparationError("Public pack SHA-256 differs from the supplied 1.0.14 source; do not substitute silently")
        values = properties()
        with zipfile.ZipFile(pack_path) as archive:
            manifest = json.loads(small_member(archive, "manifest.json"))
            if manifest.get("name") != "Cobblemon Unyielding" or manifest.get("version") != "1.0.14":
                raise PreparationError("Unexpected public pack manifest identity")
            minecraft = manifest.get("minecraft", {})
            if minecraft.get("version") != "1.21.1" or {loader.get("id") for loader in minecraft.get("modLoaders", [])} != {"neoforge-21.1.249"}:
                raise PreparationError("Public pack game/loader version differs from the fixture")
            if values.get("neo_version") != "21.1.249":
                raise PreparationError("Development NeoForge version does not match the public pack")
            files = manifest.get("files", [])
            if len(files) != 389 or len({entry["projectID"] for entry in files}) != len(files):
                raise PreparationError("Public pack manifest count/unique project invariant changed")
            report["source"].update(manifest_version="1.0.14", minecraft="1.21.1", neoforge="21.1.249",
                                    recommended_ram_mib=minecraft.get("recommendedRam"), manifest_reference_count=len(files))
            optimizer_client_ids = extract_overrides(archive, report, budget)
        pending = []
        for source in files:
            project, file_id = int(source["projectID"]), int(source["fileID"])
            entry = {"project_id": project, "file_id": file_id, "required": bool(source.get("required", True)),
                     "runtime_sides": [],
                     "coordinate": coordinate(project, file_id),
                     "source_page": f"https://www.curseforge.com/projects/{project}/files/{file_id}"}
            if project in OMIT:
                rule = OMIT[project]
                if file_id != rule["expected_file_id"]:
                    raise PreparationError("Explicit omission no longer matches the pinned file")
                report["manifest_entries"].append({**entry, **rule, "status": "explicitly_omitted",
                    "side_decision": {"basis": "Explicitly omitted on both sides; see the pinned omission reason"}})
            elif project in PROVIDED:
                try:
                    report["manifest_entries"].append(provided_entry(entry, PROVIDED[project], values, budget))
                except Exception as failure:
                    report["manifest_entries"].append({**entry, "status": "failed", "phase": "baseline_classpath_inspection",
                                                       "error": safe_error(failure)})
                    raise PreparationError(f"Classpath artifact {project}/{file_id} could not be inspected: {safe_error(failure)}") from failure
            else:
                pending.append(entry)
        save_report(report)
        executor = concurrent.futures.ThreadPoolExecutor(max_workers=report["parallel_downloads"])
        futures = {executor.submit(resolve_one, entry, budget): entry for entry in pending}
        completed = set()
        try:
            for future in concurrent.futures.as_completed(futures, timeout=budget.remaining()):
                completed.add(future)
                result = future.result()
                report["manifest_entries"].append(result)
                if result["status"] == "failed":
                    report["errors"].append(f"Required artifact {result['project_id']}/{result['file_id']} unresolved: {result['error']}")
                save_report(report)
                print(f"Pack artifacts processed: {len(completed)}/{len(pending)}; failures: {len(report['errors'])}", flush=True)
        except (TimeoutError, PreparationError):
            report["errors"].append("Preparation time budget exhausted; remaining manifest references are recorded as unresolved")
            budget.stop.set()
        finally:
            executor.shutdown(wait=True, cancel_futures=True)
            for future, entry in futures.items():
                if future not in completed:
                    if future.done() and not future.cancelled():
                        result = future.result()
                    else:
                        result = {**entry, "status": "failed", "error": "Not resolved within the preparation time budget"}
                    report["manifest_entries"].append(result)
                    if result["status"] == "failed":
                        report["errors"].append(f"Required artifact {entry['project_id']}/{entry['file_id']} unresolved")
        mod_owners = {}
        for entry in report["manifest_entries"]:
            for mod in entry.get("mods", []):
                owner = mod_owners.setdefault(mod["id"], entry["project_id"])
                if owner != entry["project_id"]:
                    report["errors"].append("Duplicate resolved top-level mod ID: " + mod["id"])
        if PRODUCTION:
            service_owners = {}
            report["service_layer_modules"] = []
            for entry in report["manifest_entries"]:
                identity = entry.get("early_service_layer")
                if not identity or entry.get("status") not in ("resolved", "provided_as_production_jar"):
                    continue
                module_name = identity.get("effective_module_name")
                if not module_name:
                    report["errors"].append("Early SERVICE artifact has no established staged module identity: " + str(entry["project_id"]))
                    continue
                for side in entry["runtime_sides"]:
                    owner = service_owners.setdefault((side, module_name), entry["project_id"])
                    if owner != entry["project_id"]:
                        report["errors"].append(f"Duplicate early SERVICE module {module_name} on {side}")
                report["service_layer_modules"].append({"project_id": entry["project_id"], "file_id": entry["file_id"],
                    "sha256": entry["sha256"], "bytes": entry["bytes"], "runtime_sides": entry["runtime_sides"],
                    "staged_paths": entry["staged_paths"], **identity})
            report["service_layer_modules"].sort(key=lambda row: row["project_id"])
        if len(report["manifest_entries"]) != 389:
            report["errors"].append("Not every manifest reference has a recorded outcome")
        record_optimizer_candidates(report, optimizer_client_ids, budget)
        # A successfully downloaded pack is insufficient if its enabled file/... ID
        # does not point at an actual staged file/folder. Never silently test vanilla.
        report["selected_resource_packs"] = []
        for pack_id in report["resource_pack_order"]:
            if not pack_id.startswith("file/"):
                report["selected_resource_packs"].append({"id": pack_id, "status": "requires_runtime_confirmation",
                    "reason": "Builtin/generated pack availability is determined by the actual loaded game"})
                continue
            relative = safe_relative(pack_id[5:])
            target = RUNS[1] / "resourcepacks" / Path(*relative.parts)
            present = target.exists() and not target.is_symlink()
            report["selected_resource_packs"].append({"id": pack_id, "status": "staged" if present else "unresolved",
                "staged_path": str(target.relative_to(ROOT))})
            if not present:
                report["errors"].append("Selected file resource pack could not be staged: " + pack_id)
        report["preparation_status"] = "failed" if report["errors"] else "ready"
        report["runtime_ready"] = not report["errors"]
    except Exception as failure:
        report["errors"].append(safe_error(failure))
        report["preparation_status"] = "failed"
        report["runtime_ready"] = False
    finally:
        report["elapsed_seconds"] = round(time.monotonic() - started, 3)
        report["downloaded_bytes_including_retries"] = budget.bytes if budget else 0
        report["manifest_entries"].sort(key=lambda entry: entry["project_id"])
        report["summary"] = {status: sum(entry.get("status") == status for entry in report["manifest_entries"])
                             for status in ("resolved", "provided_by_classpath", "provided_as_production_jar", "explicitly_omitted", "failed")}
        resolved_mods = [entry for entry in report["manifest_entries"]
                         if entry.get("status") == "resolved" and entry.get("kind") == "mod"]
        report["runtime_mod_sets"] = {
            "client_directory": str(MODS.relative_to(ROOT)),
            "server_directory": str(SERVER_MODS.relative_to(ROOT)),
            "external_mod_loading": "Normal isolated game mods folders, allowing NeoForge early mod-folder service discovery; no external pack JARs are injected through smokeRuntimeOnly",
            "client_artifacts": sum("client" in entry["runtime_sides"] for entry in resolved_mods),
            "server_artifacts": sum("server" in entry["runtime_sides"] for entry in resolved_mods),
            "server_exclusions": [{"project_id": entry["project_id"], "file_id": entry["file_id"],
                                   "sha256": entry["sha256"], "reason": entry["side_decision"]["reason"]}
                                  for entry in resolved_mods if entry["side_decision"].get("server_excluded")],
            "baseline_classpath_artifacts": sum(entry.get("status") == "provided_by_classpath"
                                                for entry in report["manifest_entries"]),
            "baseline_packaged_artifacts": sum(entry.get("status") == "provided_as_production_jar"
                                               for entry in report["manifest_entries"]),
            "scope": "All resolved mods remain in the client mods folder; only exact reviewed client renderer/input/GUI/early-window artifacts are excluded from the dedicated-server mods folder. "
                     + ("Cobblemon and Kotlin for Forge are verified published JARs in normal mods directories."
                        if PRODUCTION else "Provided Cobblemon/Kotlin for Forge remain on the development classpath."),
        }
        save_report(report)
    print("UNYIELDING_DERIVED_PACK_PREPARATION " + report["preparation_status"], flush=True)
    return 0 if report["runtime_ready"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
