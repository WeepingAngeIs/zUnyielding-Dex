#!/usr/bin/env python3
"""Install pinned official release runtimes in a disposable GitHub-hosted fixture.

This is launcher preparation, not a ModDevGradle game launch. Only the separate
probe is built by Gradle; the tested product is retained byte-for-byte from the hosted UI candidate Run24.
Downloaded game/mod/resource assets remain private to the disposable runner.
"""
from __future__ import annotations

import argparse
import concurrent.futures
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import signal
import subprocess
import sys
import time
import tomllib
import urllib.request
import uuid
import zipfile

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "build/production"
LAUNCHER = ROOT / "build/production-launcher"
CLIENT = ROOT / "run-production-client"
SERVER = ROOT / "run-production-server"
PRODUCT_SHA = "00da2c3e83ea5e8c1fc58afb062a2b8310a52a9748eb5f254c965096ab75b9c6"
INSTALLER_SHA = "d88b448eab73cd65bdf1720844a4828262de30a15fc71bd04dd81acc61c5399a"
INSTALLER_URL = "https://maven.neoforged.net/releases/net/neoforged/neoforge/21.1.249/neoforge-21.1.249-installer.jar"
MOJANG_VERSION_SHA1 = "ff28881989ffb510d0a02b605b0aeff6aebc314b"
MOJANG_VERSION_URL = "https://piston-meta.mojang.com/v1/packages/" + MOJANG_VERSION_SHA1 + "/1.21.1.json"
FML_CONFIG_SHA = "193037e1e6e973f79227f021ce47e09994752eadd28ad3867ccf08ef571086c2"
FEATURES = {"has_custom_resolution": True}
DEADLINE = 0.0


def atomic_json(path: Path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_suffix(path.suffix + ".tmp")
    temporary.write_text(json.dumps(value, indent=2) + "\n")
    temporary.replace(path)


def digest(path: Path, algorithm="sha256") -> str:
    checksum = hashlib.new(algorithm)
    with path.open("rb") as incoming:
        while block := incoming.read(1024 * 1024):
            checksum.update(block)
    return checksum.hexdigest()


def remaining() -> float:
    seconds = DEADLINE - time.monotonic()
    if seconds < 1:
        raise RuntimeError("Production preparation deadline exhausted")
    return seconds


def safe_relative(value: str) -> Path:
    path = PurePosixPath(value)
    if path.is_absolute() or ".." in path.parts or "\\" in value or ":" in value:
        raise RuntimeError("Unsafe official artifact path")
    return Path(*path.parts)


def fetch(url: str, target: Path, expected: str, algorithm="sha1", size=None):
    if target.is_symlink():
        raise RuntimeError("Refusing a symlink artifact")
    if target.is_file() and digest(target, algorithm) == expected and (size is None or target.stat().st_size == size):
        return
    if not url.startswith("https://") or not expected:
        raise RuntimeError("Release downloads require HTTPS and a published checksum")
    target.parent.mkdir(parents=True, exist_ok=True)
    temporary = target.with_suffix(target.suffix + ".download")
    last_error = None
    for attempt in range(3):
        try:
            request = urllib.request.Request(url, headers={"User-Agent": "UnyieldingDex-disposable-production-verification/1"})
            total = 0
            checksum = hashlib.new(algorithm)
            with urllib.request.urlopen(request, timeout=min(45, remaining())) as response, temporary.open("wb") as output:
                while block := response.read(1024 * 1024):
                    remaining()
                    total += len(block)
                    if total > (size if size is not None else 600 * 1024 * 1024):
                        raise RuntimeError("Release artifact exceeds its declared size")
                    checksum.update(block)
                    output.write(block)
            if checksum.hexdigest() != expected or (size is not None and total != size):
                raise RuntimeError("Release artifact checksum or length mismatch")
            temporary.replace(target)
            return
        except Exception as failure:
            last_error = failure
            temporary.unlink(missing_ok=True)
            if attempt < 2:
                time.sleep(min(2 ** attempt, remaining()))
    raise RuntimeError("Unable to fetch verified release artifact: " + url) from last_error


def allowed(rules) -> bool:
    if not rules:
        return True
    result = False
    for rule in rules:
        platform = rule.get("os", {})
        matches = platform.get("name", "linux") == "linux"
        matches = matches and platform.get("arch", "amd64") in ("amd64", "x86_64")
        if "version" in platform:
            matches = matches and bool(re.search(platform["version"], os.uname().release))
        matches = matches and all(FEATURES.get(key, False) == value for key, value in rule.get("features", {}).items())
        if matches:
            result = rule["action"] == "allow"
    return result


def resolved_args(arguments, replacements):
    result = []
    for item in arguments:
        if isinstance(item, str):
            values = [item]
        elif allowed(item.get("rules", [])):
            values = item["value"] if isinstance(item["value"], list) else [item["value"]]
        else:
            continue
        for value in values:
            for key, replacement in replacements.items():
                value = value.replace("${" + key + "}", str(replacement))
            if "${" in value:
                raise RuntimeError("Unresolved official launcher argument: " + value)
            result.append(value)
    return result


def install(installer: Path, side: str, target: Path, report):
    log = OUT / ("installer-" + side + ".log")
    started = time.monotonic()
    # Exact official installer CLI. A synthetic empty launcher profile is used
    # solely to establish an isolated installation directory, never an account.
    command = ["java", "-Xmx1G", "-jar", str(installer), "--install-" + side, str(target)]
    with log.open("w") as output:
        process = subprocess.Popen(command, cwd=OUT, stdout=output, stderr=subprocess.STDOUT, start_new_session=True)
        try:
            code = process.wait(timeout=min(600, remaining()))
        except subprocess.TimeoutExpired:
            os.killpg(process.pid, signal.SIGTERM)
            try:
                process.wait(timeout=10)
            except subprocess.TimeoutExpired:
                os.killpg(process.pid, signal.SIGKILL)
                process.wait(timeout=10)
            raise RuntimeError("Official installer exceeded its bounded stage deadline")
    report["installer_runs"].append({"side": side, "exit_code": code,
                                    "elapsed_seconds": round(time.monotonic() - started, 3),
                                    "target": str(target.relative_to(ROOT)), "log": str(log.relative_to(ROOT))})
    atomic_json(OUT / "preparation.json", report)
    if code:
        raise RuntimeError("Official " + side + " installer failed; see its preserved log")


def main() -> int:
    global DEADLINE
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--product-jar", type=Path, required=True)
    parser.add_argument("--probe-jar", type=Path, default=ROOT / "build/libs/unyielding-dex-production-probe-1.jar")
    parser.add_argument("--deadline-seconds", type=int, default=900)
    args = parser.parse_args()
    DEADLINE = time.monotonic() + min(1200, max(30, args.deadline_seconds))
    clock = ROOT / ".ci-verification-start"
    if clock.is_file():
        DEADLINE = min(DEADLINE, time.monotonic() + max(0, 2520 - (time.time() - float(clock.read_text().strip()))))
    report = {"schema": 1, "status": "preparing", "game_version": "1.21.1", "neoforge_version": "21.1.249",
              "java_major_version": 21, "installer_runs": [], "errors": [], "launch_kind": "official_installed_release",
              "product_rebuilt": False, "actual_user_gui_scale": "unknown", "fixture_gui_scales_supported": [2, 3],
              "fixture_gui_scale_selection": "Runtime profile selects synthetic saved options before client launch; preparation does not mutate a running client's GUI scale.",
              "scope": "Approved public derived fixture, synthetic offline loopback identity, no user installation or account",
              "privacy": "Only scoped logs, hashes, results and original captures are evidence; no downloaded assets, credentials, worlds or player files"}
    try:
        if os.environ.get("GITHUB_ACTIONS") != "true" or os.environ.get("RUNNER_ENVIRONMENT") != "github-hosted":
            raise RuntimeError("Only disposable standard GitHub-hosted Actions runners are authorized")
        if Path(os.environ.get("GITHUB_WORKSPACE", "")).resolve() != ROOT:
            raise RuntimeError("Fixture root must be the checked-out GitHub workspace")
        if os.uname().machine != "x86_64":
            raise RuntimeError("This audited launcher targets the standard Linux x86_64 runner")
        OUT.mkdir(parents=True, exist_ok=True)
        java = subprocess.run(["java", "-version"], capture_output=True, text=True, timeout=15)
        java_text = java.stderr + java.stdout
        if java.returncode or not re.search(r'version "21[.\"]', java_text):
            raise RuntimeError("Java 21 is required; this script never installs a JDK")
        report["java_version_output"] = java_text.strip()
        provenance_path = ROOT / "build/production-provenance.json"
        provenance = json.loads(provenance_path.read_text())
        if not provenance.get("runtime_ready") or provenance.get("runtime_mode") != "installed_release":
            raise RuntimeError("A ready --production pack fixture is required")
        if digest(CLIENT / "config/fml.toml") != FML_CONFIG_SHA:
            raise RuntimeError("Production baseline must preserve the original early-window configuration")
        early_entries = [entry for entry in provenance["manifest_entries"]
                         if entry.get("project_id") == 1390924 and entry.get("file_id") == 8552908]
        if len(early_entries) != 1 or early_entries[0].get("status") != "resolved":
            raise RuntimeError("Exact resolved Drippy early-window artifact is required")
        early_paths = [ROOT / safe_relative(value) for value in early_entries[0].get("staged_paths", [])
                       if value.startswith("run-production-client/mods/")]
        if len(early_paths) != 1 or early_paths[0].parent != CLIENT / "mods" or early_paths[0].is_symlink():
            raise RuntimeError("Drippy early-window artifact must have one ordinary staged client path")
        early_jar = early_paths[0]
        if digest(early_jar) != "7ea6fd30ccb87a6532c66af5472e7d8dccd1d66da944081fda8050701e232870":
            raise RuntimeError("Exact Drippy early-window service JAR is required")
        report["retained_ui_mods"] = []
        for required_id in ("drippyloadingscreen", "fancymenu"):
            owners = [entry for entry in provenance["manifest_entries"]
                      if any(mod.get("id") == required_id for mod in entry.get("mods", []))]
            if len(owners) != 1 or owners[0].get("status") != "resolved":
                raise RuntimeError("Baseline requires exact resolved " + required_id)
            owner = owners[0]
            report["retained_ui_mods"].append({"mod_id": required_id, "coordinate": owner["coordinate"],
                                               "sha256": owner["sha256"], "mods": owner["mods"]})
        report["retained_ui_mods"].append({"provider": "drippy_early_window", "project_id": 1390924,
                                           "file_id": 8552908, "sha256": digest(early_jar),
                                           "staged_filename": early_jar.name,
                                           "service_module": early_entries[0].get("early_service_layer", {}),
                                           "kind": "SPI early-window service JAR, not an ordinary mod descriptor"})
        if LAUNCHER.exists():
            raise RuntimeError("Production installation root must be fresh")
        LAUNCHER.mkdir(parents=True)
        atomic_json(LAUNCHER / "launcher_profiles.json", {"profiles": {}, "settings": {}, "version": 3})
        with zipfile.ZipFile(args.probe_jar) as archive:
            probe_metadata = tomllib.loads(archive.read("META-INF/neoforge.mods.toml").decode("utf-8"))
        product_requirements = [entry for entry in probe_metadata.get("dependencies", {}).get("unyieldingdex_production_probe", [])
                                if entry.get("modId") == "unyieldingdex"]
        if len(product_requirements) != 1 or product_requirements[0].get("versionRange") != "[0.1.0-test.3]":
            raise RuntimeError("Separate probe descriptor does not require the exact frozen test.2 candidate")
        report["probe_product_requirement"] = product_requirements[0]
        for side, game in (("client", CLIENT), ("server", SERVER)):
            if any((game / folder).exists() for folder in ("world", "saves", ".unyieldingdex", "cache", "screenshots")):
                raise RuntimeError("Production cold start requires fresh world, cache and screenshot paths")
            for source, expected, filename in (
                (args.product_jar.resolve(), PRODUCT_SHA, "unyielding-dex-0.1.0-test.3.jar"),
                (args.probe_jar.resolve(), None, "unyielding-dex-production-probe-1.jar"),
            ):
                if not source.is_file() or source.is_symlink():
                    raise RuntimeError("Missing regular packaged artifact: " + source.name)
                if expected is not None and (digest(source) != expected or source.stat().st_size != 134401):
                    raise RuntimeError("Retained product differs from the exact Run24 UI candidate JAR")
                destination = game / "mods" / filename
                if destination.exists():
                    raise RuntimeError("Packaged mod would overwrite a fixture artifact")
                shutil.copyfile(source, destination)
        report["product"] = {"name": "unyielding-dex-0.1.0-test.3.jar", "sha256": PRODUCT_SHA, "bytes": 134401,
                             "original_run": "46947955318", "original_commit": "390529eae6c8ff709577ae66232eef4343faead2"}
        report["probe"] = {"name": args.probe_jar.name, "sha256": digest(args.probe_jar), "commit": os.environ.get("GITHUB_SHA")}
        installer = OUT / "neoforge-21.1.249-installer.jar"
        fetch(INSTALLER_URL, installer, INSTALLER_SHA, "sha256", 6972110)
        report["installer"] = {"url": INSTALLER_URL, "sha256": INSTALLER_SHA, "bytes": installer.stat().st_size}
        version_path = LAUNCHER / "versions/1.21.1/1.21.1.json"
        fetch(MOJANG_VERSION_URL, version_path, MOJANG_VERSION_SHA1)
        vanilla = json.loads(version_path.read_text())
        if vanilla["id"] != "1.21.1" or vanilla["javaVersion"]["majorVersion"] != 21:
            raise RuntimeError("Pinned Mojang metadata identity changed")
        client_download = vanilla["downloads"]["client"]
        client_jar = version_path.with_suffix(".jar")
        fetch(client_download["url"], client_jar, client_download["sha1"], size=client_download["size"])
        report["minecraft_metadata"] = {"url": MOJANG_VERSION_URL, "sha1": MOJANG_VERSION_SHA1,
                                         "client_sha1": client_download["sha1"]}
        atomic_json(OUT / "preparation.json", report)
        install(installer, "client", LAUNCHER, report)
        install(installer, "server", SERVER, report)
        if digest(version_path, "sha1") != MOJANG_VERSION_SHA1:
            raise RuntimeError("Installer changed the pinned inherited Mojang version metadata")
        release_path = LAUNCHER / "versions/neoforge-21.1.249/neoforge-21.1.249.json"
        release = json.loads(release_path.read_text())
        with zipfile.ZipFile(installer) as archive:
            original_release = json.loads(archive.read("version.json"))
        if release != original_release or release["inheritsFrom"] != "1.21.1":
            raise RuntimeError("Installed NeoForge metadata differs from the exact release installer")
        if release["mainClass"] != "cpw.mods.bootstraplauncher.BootstrapLauncher":
            raise RuntimeError("Unexpected release entry point")
        game_args = release["arguments"]["game"]
        if game_args[game_args.index("--launchTarget") + 1] != "forgeclient":
            raise RuntimeError("Expected actual installed-release client launch target")
        # Child libraries override inherited versions by group/artifact/classifier.
        library_by_key = {}
        for library in release["libraries"] + vanilla["libraries"]:
            if not allowed(library.get("rules", [])):
                continue
            pieces = library["name"].split(":")
            key = (pieces[0], pieces[1], tuple(pieces[3:]))
            library_by_key.setdefault(key, library)
        libraries = LAUNCHER / "libraries"
        natives = LAUNCHER / "natives"
        natives.mkdir()
        classpath, downloads, native_archives = [], [], []
        for library in library_by_key.values():
            artifact = library.get("downloads", {}).get("artifact")
            if artifact:
                path = libraries / safe_relative(artifact["path"])
                if artifact.get("url"):
                    downloads.append((artifact, path))
                elif not path.is_file():
                    raise RuntimeError("Installer-produced library is missing: " + library["name"])
                classpath.append(path)
                if ":natives-linux" in library["name"] and ":natives-linux-arm" not in library["name"]:
                    native_archives.append((path, ["META-INF/"]))
            classifier = library.get("natives", {}).get("linux")
            if classifier:
                native = library["downloads"]["classifiers"][classifier.replace("${arch}", "64")]
                path = libraries / safe_relative(native["path"])
                downloads.append((native, path))
                native_archives.append((path, library.get("extract", {}).get("exclude", ["META-INF/"])))
        index = vanilla["assetIndex"]
        index_path = LAUNCHER / "assets/indexes" / (index["id"] + ".json")
        fetch(index["url"], index_path, index["sha1"], size=index["size"])
        asset_objects = json.loads(index_path.read_text())["objects"]
        for obj in {value["hash"]: value for value in asset_objects.values()}.values():
            checksum = obj["hash"]
            downloads.append(({"url": "https://resources.download.minecraft.net/" + checksum[:2] + "/" + checksum,
                               "sha1": checksum, "size": obj["size"]}, LAUNCHER / "assets/objects" / checksum[:2] / checksum))
        if sum(value["size"] for value in asset_objects.values()) > 1200 * 1024 * 1024:
            raise RuntimeError("Unexpected asset-index size exceeds the audited fixture budget")
        def download(job):
            artifact, path = job
            fetch(artifact["url"], path, artifact["sha1"], size=artifact.get("size"))
        with concurrent.futures.ThreadPoolExecutor(max_workers=12) as executor:
            for number, _ in enumerate(executor.map(download, downloads), 1):
                if number % 500 == 0:
                    print("Verified production launcher objects:", number, "/", len(downloads), flush=True)
        for path, excludes in native_archives:
            with zipfile.ZipFile(path) as archive:
                for entry in archive.infolist():
                    if entry.is_dir() or any(entry.filename.startswith(prefix) for prefix in excludes):
                        continue
                    # Only native binaries are extracted; no metadata/class files.
                    if not entry.filename.endswith(".so"):
                        continue
                    relative = safe_relative(entry.filename)
                    target = natives / relative
                    target.parent.mkdir(parents=True, exist_ok=True)
                    data = archive.read(entry)
                    if target.exists() and target.read_bytes() != data:
                        raise RuntimeError("Conflicting native library extraction")
                    target.write_bytes(data)
        # The installed production client locator supplies the complete game
        # module from these installer outputs. The raw obfuscated vanilla JAR is
        # an installer input, not an additional runtime module: appending it as
        # 1.21.1.jar escapes the official ${version_name}.jar ignore-list entry
        # and creates a duplicate _1._21._1 module (observed in Run18).
        minecraft_game_layer_inputs = [
            libraries / "net/minecraft/client/1.21.1-20240808.144430/client-1.21.1-20240808.144430-srg.jar",
            libraries / "net/minecraft/client/1.21.1-20240808.144430/client-1.21.1-20240808.144430-extra.jar",
            libraries / "net/neoforged/neoforge/21.1.249/neoforge-21.1.249-client.jar",
            libraries / "net/neoforged/neoforge/21.1.249/neoforge-21.1.249-universal.jar",
        ]
        if any(not path.is_file() or path.is_symlink() for path in minecraft_game_layer_inputs):
            raise RuntimeError("Incomplete official installer game-layer outputs")
        if client_jar in classpath:
            raise RuntimeError("Raw vanilla installer input must not become a duplicate release game module")
        if any(not path.is_file() for path in classpath):
            raise RuntimeError("Incomplete installed-release classpath")
        # Synthetic offline identity for the disposable localhost fixture only.
        identity = bytearray(hashlib.md5(b"OfflinePlayer:DexProbe").digest())
        identity[6] = (identity[6] & 0x0F) | 0x30
        identity[8] = (identity[8] & 0x3F) | 0x80
        replacements = {"auth_player_name": "DexProbe", "version_name": release["id"],
            "game_directory": CLIENT, "assets_root": LAUNCHER / "assets", "assets_index_name": index["id"],
            "auth_uuid": uuid.UUID(bytes=bytes(identity)).hex, "auth_access_token": "0", "clientid": "0", "auth_xuid": "0",
            "user_type": "legacy", "version_type": "release", "resolution_width": 1000, "resolution_height": 700,
            "natives_directory": natives, "launcher_name": "UnyieldingDexDisposableProductionVerification",
            "launcher_version": "1", "classpath": os.pathsep.join(map(str, classpath)),
            "library_directory": libraries, "classpath_separator": os.pathsep}
        jvm_args = resolved_args(vanilla["arguments"]["jvm"] + release["arguments"]["jvm"], replacements)
        client_args = resolved_args(vanilla["arguments"]["game"] + game_args, replacements)
        server_args = SERVER / "libraries/net/neoforged/neoforge/21.1.249/unix_args.txt"
        if "--launchTarget forgeserver" not in server_args.read_text():
            raise RuntimeError("Installed server arguments are not the exact release target")
        launch = {"schema": 1, "client": {"cwd": str(CLIENT), "main_class": release["mainClass"],
                    "jvm_arguments": jvm_args, "game_arguments": client_args, "launch_target": "forgeclient"},
                  "server": {"cwd": str(SERVER), "argument_file": str(server_args), "launch_target": "forgeserver"},
                  "product_sha256": PRODUCT_SHA, "probe_sha256": report["probe"]["sha256"],
                  "source_class_directories_on_runtime_classpath": [], "production_property_override": False,
                  "minecraft_assets_index_sha1": index["sha1"], "release_metadata_sha256": digest(release_path),
                  "server_argument_file_sha256": digest(server_args),
                  "minecraft_game_layer_inputs": [{"path": str(path.relative_to(ROOT)), "sha256": digest(path)}
                                                  for path in minecraft_game_layer_inputs],
                  "raw_vanilla_client_on_runtime_classpath": False,
                  "minecraft_loading_basis": "FML4.0.44 ProductionClientProvider loads client:srg/client:extra and NeoForgeClientLaunchHandler adds NeoForge:client plus universal through libraryDirectory; the raw vanilla JAR is retained solely as installer input",
                  "classpath_artifacts": [{"path": str(path.relative_to(ROOT)), "sha256": digest(path)} for path in classpath]}
        atomic_json(OUT / "launch.json", launch)
        report.update(status="ready", launch_manifest="build/production/launch.json", classpath_artifact_count=len(classpath),
                      verified_download_count=len(downloads), asset_object_count=len(asset_objects),
                      source_class_directories_on_runtime_classpath=[], production_property_override=False,
                      early_provider_configuration="drippy_early_window", early_provider_config_sha256=FML_CONFIG_SHA)
    except Exception as failure:
        report["status"] = "failed"
        report["errors"].append(type(failure).__name__ + ": " + str(failure))
        print("Production release preparation failed:", report["errors"][-1], file=sys.stderr, flush=True)
    finally:
        if os.environ.get("GITHUB_ACTIONS") == "true":
            atomic_json(OUT / "preparation.json", report)
    print("UNYIELDING_PRODUCTION_PREPARATION " + report["status"], flush=True)
    return 0 if report["status"] == "ready" else 1


if __name__ == "__main__":
    raise SystemExit(main())
