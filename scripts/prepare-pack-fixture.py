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
MODS = ROOT / "build/fullpack-mods"
RUNS = [ROOT / "run-fullpack-server", ROOT / "run-fullpack-client"]
PACK_PROJECT = 1725404
PACK_FILE = 9606006
PACK_SHA256 = "e8ca8063be848a7e7658eb7bc8cd0dc08da06cf5b8e33f7fe7e3ddac23f5e0a0"
PACK_PAGE = "https://www.curseforge.com/minecraft/modpacks/cobblemon-unyielding/files/9606006"
MAVEN = "https://cursemaven.com/"
MIB = 1024 * 1024
MAX_FILE = 512 * MIB
MAX_DOWNLOADS = 4 * 1024 * MIB
MAX_OVERRIDES = 512 * MIB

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
            target = MODS / f"cf-{project}-{file_id}.jar"
            if target.exists():
                raise PreparationError("Duplicate staged mod target")
            path.replace(target)
            targets.append(str(target.relative_to(ROOT)))
        else:
            folder = {"resourcepack": "resourcepacks", "datapack": "datapacks", "shader": "shaderpacks"}[kind]
            # Global Packs reads resourcepacks as data on both sides; keep that behavior.
            for run in RUNS if kind != "shader" else [RUNS[1]]:
                target = run / folder / filename
                copy_owned(path, target, budget)
                targets.append(str(target.relative_to(ROOT)))
            path.unlink()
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
    return {**entry, "status": "provided_by_classpath", "reason": "Avoid duplicate mod IDs on the development classpath",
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


def extract_overrides(archive: zipfile.ZipFile, report: dict, budget: Budget):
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


def save_report(report: dict):
    ensure_directory(REPORT_PATH.parent)
    temporary = REPORT_PATH.with_suffix(".json.tmp")
    temporary.write_text(json.dumps(report, indent=2, ensure_ascii=True) + "\n", encoding="utf-8")
    temporary.replace(REPORT_PATH)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--deadline-seconds", type=int, default=480)
    parser.add_argument("--workers", type=int, default=8)
    args = parser.parse_args()
    report = {
        "schema": 1, "fixture": "Unyielding-derived 1.0.14 standalone replacement",
        "preparation_status": "running", "runtime_ready": False,
        "source": {"project_id": PACK_PROJECT, "file_id": PACK_FILE, "source_page": PACK_PAGE,
                   "coordinate": coordinate(PACK_PROJECT, PACK_FILE), "expected_sha256": PACK_SHA256},
        "not_exact_fullpack": True, "not_user_hardware_performance": True,
        "manifest_entries": [], "overrides": [], "resource_pack_order": [], "errors": [],
        "artifact_policy": "Only this JSON report is evidence; never upload downloaded JARs, overrides, assets or caches",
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
            seconds = min(seconds, 1800 - max(0, elapsed))
        if seconds < 20:
            raise PreparationError("Insufficient job budget: reserve the final five minutes for cleanup/evidence")
        # Ten seconds of headroom for bounded socket teardown and the final report.
        budget = Budget(seconds - 10)
        report["time_budget_seconds"] = seconds
        report["parallel_downloads"] = min(8, max(1, args.workers))
        for directory in (DOWNLOADS, MODS, *RUNS):
            ensure_directory(directory)
        if any(MODS.glob("*.jar")):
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
            extract_overrides(archive, report, budget)
        pending = []
        for source in files:
            project, file_id = int(source["projectID"]), int(source["fileID"])
            entry = {"project_id": project, "file_id": file_id, "required": bool(source.get("required", True)),
                     "coordinate": coordinate(project, file_id),
                     "source_page": f"https://www.curseforge.com/projects/{project}/files/{file_id}"}
            if project in OMIT:
                rule = OMIT[project]
                if file_id != rule["expected_file_id"]:
                    raise PreparationError("Explicit omission no longer matches the pinned file")
                report["manifest_entries"].append({**entry, **rule, "status": "explicitly_omitted"})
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
        if len(report["manifest_entries"]) != 389:
            report["errors"].append("Not every manifest reference has a recorded outcome")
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
                             for status in ("resolved", "provided_by_classpath", "explicitly_omitted", "failed")}
        save_report(report)
    print("UNYIELDING_DERIVED_PACK_PREPARATION " + report["preparation_status"], flush=True)
    return 0 if report["runtime_ready"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
