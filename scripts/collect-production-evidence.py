"""Consolidate scoped production evidence and immutable completed Run17 evidence.

Only original PNG captures and bounded, reviewed JSON/log outputs are collected.
The delivery JAR is a separate artifact. No pack assets, dependencies, worlds,
player records, configs, credentials or desktop capture belong in this artifact.
"""

import argparse
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import struct


REPOSITORY = "WeepingAngeIs/zUnyielding-Dex"
PRIOR_RUN = f"https://github.com/{REPOSITORY}/actions/runs/46550701621"
PRIOR_COMMIT = "4ba329415f888a137bed17aa7562ba8c97353b96"
PRIOR_ARTIFACT = 15440794305
PRIOR_ZIP_SHA256 = "a0910b18d546e2b3be0ced83ed0a163990e34d87292e2929e55afa84a5e135e7"
PRIOR_METADATA = {
    "EVIDENCE.json": (69857, "ccf305e11db6e6ba7ffdd8498016ebfcbaba60abb18c9956079a07fc55aa6c4d"),
    "README.md": (19423, "5a8d374c03939a4f3b2f3b74b8b9403bd67ed53640ee4b6cfdfc42aac8663ee8"),
}
ATTEMPT_RUN = f"https://github.com/{REPOSITORY}/actions/runs/46810199229"
ATTEMPT_COMMIT = "8ce7b9dddd736a0d035a45de2e7b18d5cd750f04"
ATTEMPT_ARTIFACT = 15570467253
ATTEMPT_ZIP_SHA256 = "76483180a1fd7ba063fc997e836631f7e8be69c2af3df9c92fbb791eaf71bf3c"
ATTEMPT_METADATA = {
    "EVIDENCE.json": (164778, "b028d366eeccc2b8ba377921b374fceeaff942eec89bda277b48c1e1d62c3e53"),
    "README.md": (5627, "3b1e31c11490f072acce0923c66fc610d7cf349fad1e872fa26d73cc446ae878"),
}
JAR = {"file": "unyielding-dex-0.1.0-test.1.jar", "bytes": 133738,
       "sha256": "5c0e8a64c011447171cb7758726040e1a27b4472eb61559fd511518e492f3e2f"}
SOURCE_COMMIT = "d23e05f40d65e6bd15282dae5410d0d1b2cbc858"
MAX_FILE_BYTES = 32 * 1024 * 1024
MAX_TOTAL_BYTES = 160 * 1024 * 1024
SECRET_MARKERS = re.compile(rb"(?:github_pat_[A-Za-z0-9_]{30,}|gh[pousr]_[A-Za-z0-9]{30,}|-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----|Authorization:\s*Bearer\s+[^\s]{20,})", re.IGNORECASE)


def safe_relative(value):
    if not isinstance(value, str) or "\\" in value or "\x00" in value:
        raise ValueError("Invalid evidence relative path")
    path = PurePosixPath(value)
    if path.is_absolute() or not path.parts or any(part in (".", "..") for part in path.parts):
        raise ValueError("Unsafe evidence relative path")
    return Path(*path.parts)


def read_payload(source, base):
    if source.is_symlink() or not source.is_file() or not source.resolve().is_relative_to(base.resolve()):
        raise ValueError("Missing, symlinked or out-of-scope evidence input")
    if source.stat().st_size > MAX_FILE_BYTES:
        raise ValueError("Evidence file exceeds its byte bound")
    payload = source.read_bytes()
    if len(payload) > MAX_FILE_BYTES:
        raise ValueError("Evidence file grew beyond its byte bound")
    if source.suffix.lower() != ".png" and SECRET_MARKERS.search(payload):
        raise ValueError("Credential-like data rejected from the evidence artifact")
    return payload


def identity(payload):
    return {"bytes": len(payload), "sha256": hashlib.sha256(payload).hexdigest()}


def check_png(payload):
    if not payload.startswith(b"\x89PNG\r\n\x1a\n") or payload[12:16] != b"IHDR":
        raise ValueError("Capture is not an original PNG payload")
    width, height = struct.unpack("!II", payload[16:24])
    if width < 1 or height < 1 or width > 4096 or height > 4096:
        raise ValueError("Original capture exceeds the pixel budget")
    return {"png_width": width, "png_height": height}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--previous", type=Path, default=Path("build/previous-run17-evidence"))
    parser.add_argument("--previous-production", type=Path,
                        help="Exact extracted failed Run18 evidence; retain only its new payloads, not its nested Run17 copy")
    parser.add_argument("--destination", type=Path, default=Path("build/production-evidence"))
    args = parser.parse_args()
    if os.environ.get("GITHUB_ACTIONS") != "true":
        raise SystemExit("Production evidence collection is restricted to GitHub Actions.")
    if os.environ.get("GITHUB_REPOSITORY") != REPOSITORY:
        raise SystemExit("Unexpected repository for pinned evidence consolidation")
    root = Path.cwd().resolve()
    destination = (root / args.destination).resolve()
    previous = (root / args.previous).resolve()
    if not destination.is_relative_to(root / "build") or destination == root / "build":
        raise SystemExit("Evidence output must be a bounded directory under build/")
    staging = destination.with_name(destination.name + ".collecting")
    if staging.exists():
        raise SystemExit("A collection staging directory already exists; preserve it for diagnosis")
    staging.mkdir(parents=True)
    commit = os.environ["GITHUB_SHA"]
    run_url = f"https://github.com/{REPOSITORY}/actions/runs/{os.environ['GITHUB_RUN_ID']}"
    files, captures, errors, observations = [], [], [], {}
    total_bytes = 0
    indexed = {}

    def save(payload, relative, **attributes):
        nonlocal total_bytes
        relative = safe_relative(str(relative).replace(os.sep, "/"))
        name = relative.as_posix()
        metadata = {"file": name, **identity(payload), **attributes}
        if name in indexed:
            if any(indexed[name][key] != metadata[key] for key in ("bytes", "sha256")):
                raise ValueError("Evidence path was reused for different bytes")
            return indexed[name]
        total_bytes += len(payload)
        if total_bytes > MAX_TOTAL_BYTES:
            raise ValueError("Consolidated evidence exceeds its total byte bound")
        target = staging / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(payload)
        files.append(metadata)
        indexed[name] = metadata
        return metadata

    reused = None
    retained_attempts = []
    try:
        metadata_payloads = {}
        for name, expected in PRIOR_METADATA.items():
            payload = read_payload(previous / name, previous)
            if (len(payload), hashlib.sha256(payload).hexdigest()) != expected:
                raise ValueError("Run17 original metadata differs from its independently audited bytes")
            metadata_payloads[name] = payload
        prior = json.loads(metadata_payloads["EVIDENCE.json"])
        if (prior.get("run") != PRIOR_RUN or prior.get("commit") != PRIOR_COMMIT
                or prior.get("fullpack_runtime_outcome") != "success"
                or len(prior.get("files", [])) != 89 or len(prior.get("captures", [])) != 45):
            raise ValueError("Run17 identity, original outcome or reviewed payload count changed")
        prefix = Path("historical/run-46550701621")
        copied = {}
        for original in prior["files"]:
            relative = safe_relative(original["file"])
            payload = read_payload(previous / relative, previous)
            if (len(payload), hashlib.sha256(payload).hexdigest()) != (original["bytes"], original["sha256"]):
                raise ValueError("Run17 payload differs from its pinned source manifest")
            copied[original["file"]] = save(payload, prefix / relative, reused=True,
                origin_file=original["file"], origin_run=original.get("origin_run", PRIOR_RUN),
                origin_commit=original.get("origin_commit", PRIOR_COMMIT),
                source_consolidation_run=PRIOR_RUN, source_artifact_id=PRIOR_ARTIFACT)
        for name, payload in metadata_payloads.items():
            save(payload, prefix / name, reused=True, origin_file=name,
                 origin_run=PRIOR_RUN, origin_commit=PRIOR_COMMIT,
                 source_consolidation_run=PRIOR_RUN, source_artifact_id=PRIOR_ARTIFACT)
        for original in prior["captures"]:
            copied_file = copied[original["file"]]
            if any(copied_file[key] != original[key] for key in ("bytes", "sha256")):
                raise ValueError("Run17 capture identity conflicts with its original file record")
            captures.append({**original, **copied_file, "reused": True,
                "classification": "historical development-launcher evidence; not current production proof",
                "source_runtime_loading": prior["runtime_loading"],
                "source_fullpack_launch_mode": prior["fullpack_launch_mode"]})
        reused = {"run": PRIOR_RUN, "commit": PRIOR_COMMIT, "artifact_id": PRIOR_ARTIFACT,
                  "artifact_name": "unyielding-dex-evidence-" + PRIOR_COMMIT,
                  "audited_original_zip_sha256": PRIOR_ZIP_SHA256,
                  "directory": prefix.as_posix(), "files": 91, "captures": 45,
                  "verification": "The extracted artifact is checked against independently pinned original EVIDENCE.json and README.md bytes, then all 89 payload sizes/SHA-256 values in that pinned manifest. All 91 original files are retained byte-for-byte. The ZIP digest records the prior independent archive audit; this extracted collection does not claim a new ZIP hash.",
                  "scope": "Completed Run17 development-launcher work, including its originally attributed Run6 results and Run16 failed attempt. Reused without rerunning cache/restart/reload/coexistence tests. No previous image is proof of the new production entrypoint."}
    except Exception as error:
        errors.append("Historical Run17 consolidation incomplete: " + str(error))

    # Preserve the failed first installed-release attempt without recursively
    # duplicating its already-retained 91 historical Run17 files. The original
    # full source metadata stays byte-identical and is explicitly subset-scoped.
    if args.previous_production is not None:
        attempt_directory = (root / args.previous_production).resolve()
        try:
            metadata_payloads = {}
            for name, expected in ATTEMPT_METADATA.items():
                payload = read_payload(attempt_directory / name, attempt_directory)
                if (len(payload), hashlib.sha256(payload).hexdigest()) != expected:
                    raise ValueError("Run18 original metadata differs from its independently audited bytes")
                metadata_payloads[name] = payload
            attempt = json.loads(metadata_payloads["EVIDENCE.json"])
            originals = [item for item in attempt.get("files", []) if not item.get("reused")]
            original_captures = [item for item in attempt.get("captures", []) if not item.get("reused")]
            if (attempt.get("run") != ATTEMPT_RUN or attempt.get("commit") != ATTEMPT_COMMIT
                    or attempt.get("runtime_outcome") != "failure"
                    or attempt.get("current_original_capture_count") != 4
                    or len(originals) != 17 or len(original_captures) != 4
                    or len(attempt.get("files", [])) != 108):
                raise ValueError("Run18 identity, original failed outcome or reviewed payload count changed")
            prefix = Path("attempts/run-46810199229")
            copied = {}
            for original in originals:
                relative = safe_relative(original["file"])
                if relative.parts[0] not in ("current", "runtime", "early"):
                    raise ValueError("Run18 payload is outside its current-attempt subset")
                payload = read_payload(attempt_directory / relative, attempt_directory)
                if (len(payload), hashlib.sha256(payload).hexdigest()) != (original["bytes"], original["sha256"]):
                    raise ValueError("Run18 payload differs from its pinned source manifest")
                copied[original["file"]] = save(payload, prefix / relative, reused=True,
                    origin_file=original["file"], origin_run=ATTEMPT_RUN,
                    origin_commit=ATTEMPT_COMMIT, source_artifact_id=ATTEMPT_ARTIFACT,
                    classification="historical failed installed-release attempt")
            for name, payload in metadata_payloads.items():
                save(payload, prefix / ("source-" + name), reused=True,
                     origin_file=name, origin_run=ATTEMPT_RUN,
                     origin_commit=ATTEMPT_COMMIT, source_artifact_id=ATTEMPT_ARTIFACT)
            for original in original_captures:
                copied_file = copied[original["file"]]
                if any(copied_file[key] != original[key] for key in ("bytes", "sha256")):
                    raise ValueError("Run18 original capture conflicts with its source file record")
                captures.append({**original, **copied_file, "reused": True,
                    "run": ATTEMPT_RUN, "commit": ATTEMPT_COMMIT,
                    "report": (prefix / safe_relative(original["report"])).as_posix(),
                    "classification": "historical failed production attempt: early native window only; not a passing Dex/client/server result",
                    "provider_identity": "Run18 did not reach the Java probe's provider-instance/code-origin check. Its loader logs and original early captures have their own limited startup scope; no later instance verification is inferred.",
                    "scope": "Original Run18 early game-window capture before the duplicate-Minecraft-module launch failure. No settled title, later-loader probe, Dex header/controls/model, or joined-server success was reached."})
            retained_attempts.append({
                "run": ATTEMPT_RUN, "commit": ATTEMPT_COMMIT, "artifact_id": ATTEMPT_ARTIFACT,
                "artifact_name": "unyielding-dex-production-evidence-" + ATTEMPT_COMMIT,
                "audited_original_zip_sha256": ATTEMPT_ZIP_SHA256,
                "directory": prefix.as_posix(), "files": 19, "captures": 4,
                "runtime_outcome": "failure",
                "verification": "Independently pinned original Run18 EVIDENCE.json and README.md bytes, followed by every one of its 17 new payload sizes/SHA-256 values. The 17 current-attempt payloads and both source metadata files are retained unchanged; the nested 91-file Run17 copy is not duplicated. The ZIP digest records the independent archive audit, not a new ZIP hash of an extracted download.",
                "source_metadata_scope": "source-EVIDENCE.json and source-README.md are unchanged complete source metadata. They also reference the nested Run17 history omitted from this subset; that history is retained once at the root historical/run-46550701621 directory.",
                "scope": "Failed first installed-release attempt, with four original early-window PNGs and actual preparation/runtime/error logs. Minecraft module resolution failed before the client probe, settled title, Dex, or dedicated-server join. No completed cache work was rerun."})
        except Exception as error:
            errors.append("Historical failed Run18 consolidation incomplete: " + str(error))

    # Copy only named output types from the current launcher/probe. Build a clean
    # final directory rather than uploading any extra files that happen to exist
    # beside the probe output. The raw staging directory remains outside upload.
    patterns = ["build/production/*.json", "build/production/*.log",
                "build/production-provenance.json",
                "run-production-client/logs/latest.log", "run-production-server/logs/latest.log"]
    for pattern in patterns:
        for source in sorted(root.glob(pattern)):
            relative = source.relative_to(root)
            try:
                payload = read_payload(source, root)
                save(payload, Path("current") / relative, origin_run=run_url, origin_commit=commit)
                if source.suffix == ".json":
                    observations[relative.as_posix()] = json.loads(payload)
            except Exception as error:
                errors.append("Current launcher output rejected (" + relative.as_posix() + "): " + str(error))

    runtime = destination / "runtime"
    for source in sorted(runtime.glob("production-*.json")):
        try:
            payload = read_payload(source, runtime)
            report = json.loads(payload)
            relative = Path("runtime") / source.name
            save(payload, relative, origin_run=run_url, origin_commit=commit)
            observations[relative.as_posix()] = report
            for entry in report.get("captures", []):
                name = entry.get("filename", entry.get("file"))
                image_relative = safe_relative(name)
                if len(image_relative.parts) != 1 or not re.fullmatch(r"production-[A-Za-z0-9._-]+\.png", name):
                    raise ValueError("Probe capture path is outside its strict allowlist")
                image_payload = read_payload(runtime / image_relative, runtime)
                png = check_png(image_payload)
                record = save(image_payload, Path("runtime") / image_relative,
                              origin_run=run_url, origin_commit=commit)
                if any(entry.get(key, record[key]) != record[key] for key in ("bytes", "sha256")):
                    raise ValueError("Probe capture digest differs from its report")
                capture = {**entry, **record, **png, "run": run_url, "commit": commit,
                    "scenario": entry.get("scenario", "Actual client framebuffer; scenario not reported"),
                    "original_in_game_capture": True, "reused": False,
                    "classification": "current production-attempt client framebuffer; actual reached state is in its report",
                    "capture_method": "Minecraft framebuffer saved by the separate CI probe without modifying the product JAR",
                    "report": relative.as_posix(), "exact_test_jar": JAR,
                    "scope": entry.get("scope", "Hosted production packaged-JAR attempt with the public derived fixture; not Anya's installation or confirmed GUI setting")}
                if not any(item["file"] == capture["file"] for item in captures):
                    captures.append(capture)
        except Exception as error:
            errors.append("Current probe output incomplete (" + source.name + "): " + str(error))

    early_report = observations.get("build/production/early-captures.json", {})
    early = destination / "early"
    for entry in early_report.get("captures", []):
        try:
            name = entry["file"]
            if not re.fullmatch(r"early-[0-9]{3}\.png", name):
                raise ValueError("Early capture filename is outside its strict allowlist")
            payload = read_payload(early / name, early)
            png = check_png(payload)
            record = save(payload, Path("early") / name, origin_run=run_url, origin_commit=commit)
            if any(record[key] != entry[key] for key in ("bytes", "sha256")):
                raise ValueError("Early capture differs from the original capture index")
            captures.append({**entry, **record, **png, "run": run_url, "commit": commit,
                "original_in_game_capture": True, "reused": False,
                "classification": "current production-attempt original native game-window capture",
                "capture_method": early_report.get("capture_method"), "desktop_captured": False,
                "provider_identity": "Established separately by actual provider instance/code origin and loader logs, never inferred from this filename or the pixels alone",
                "report": "current/build/production/early-captures.json", "exact_test_jar": JAR,
                "scope": "Actual mapped window owned by the client Java PID on the fresh hosted display; no desktop, resizing or generated artwork"})
        except Exception as error:
            errors.append("Current early-window capture incomplete: " + str(error))

    current = [capture for capture in captures if not capture.get("reused")]
    report_scopes = {}
    for name in ("runtime/production-client.json", "runtime/production-server.json"):
        report = observations.get(name)
        if isinstance(report, dict):
            checks = report.get("checks", [])
            report_scopes[name] = {"reported_passed": report.get("passed"), "status": report.get("status"),
                "checks": len(checks), "passed_checks": sum(item.get("passed") is True for item in checks),
                "failed_checks": sum(item.get("passed") is False for item in checks),
                "coverage": report.get("coverage", report.get("scope")), "no_screenshot_for_headless_checks": "server" in name}
    manifest = {
        "schema": 1, "project": "Unyielding Dex", "run": run_url, "commit": commit,
        "run_attempt": os.environ.get("GITHUB_RUN_ATTEMPT", "1"),
        "artifact_name": "unyielding-dex-production-evidence-" + commit,
        "exact_test_jar": {**JAR, "original_build_commit": SOURCE_COMMIT,
            "source_artifact_id": 15428610715,
            "identity_scope": "Expected immutable product; actual installed/code-source SHA checks are in launch/probe reports. Merely listing this hash does not establish that the JVM loaded it."},
        "runtime_loading_required": "Retail installed NeoForge forgeclient/forgeserver entrypoints, FMLLoader.isProduction=true and FMLEnvironment.production=true, packaged product class origin and SHA, separate CI probe JAR. No ModDevGradle development launch or directory classpath is accepted as production proof.",
        "baseline_required": "Both exact Drippy artifacts and FancyMenu remain present; original public-pack fml.toml selects drippy_early_window. The actual selected provider instance/class/code origin must be observed independently of configuration and screenshots.",
        "fixture_scope": "Public Unyielding 1.0.14-derived fixture for Minecraft 1.21.1 / NeoForge 21.1.249 / Java 21; see current production provenance for actual pins, omissions, substitutions and side placement. Not the full exact private/user installation.",
        "gui_setting_scope": "Anya's ordinary GUI scale and resolution have not been independently confirmed. Every captured setting is the observed disposable CI fixture setting; no CI setting is labeled as hers.",
        "known_exact_input_gaps": [
            {"name": "Unyielding companion", "project_id": 1766517, "file_id": 9598277,
             "scope": "Required by the original pack; exact approved artifact returned HTTP 403. Omitted only from the derived Dex fixture, not described as optional for the original pack; no alternate download bypass."},
            {"name": "EMIAccelerator", "project_id": 1542062, "file_id": 8443308,
             "scope": "Original exact pack pin unavailable. This gap does not mean that the Dex requires a recipe viewer or that EMI itself was omitted."}],
        "probe_compile_outcome": os.environ.get("PRODUCTION_COMPILE_OUTCOME", "not reported"),
        "pack_prepare_outcome": os.environ.get("PRODUCTION_PACK_OUTCOME", "not reported"),
        "prepare_outcome": os.environ.get("PRODUCTION_PREPARE_OUTCOME", "not reported"),
        "runtime_outcome": os.environ.get("PRODUCTION_RUNTIME_OUTCOME", "not reported"),
        "current_report_scopes": report_scopes,
        "current_original_capture_count": len(current),
        "historical": reused, "retained_attempts": retained_attempts, "collection_errors": errors,
        "headless_evidence": "Dedicated server/bootstrap checks and build checks have logs/results and no screenshot. Client/early-window images are visual evidence only for their own run, time and reached scenario; they do not prove headless checks.",
        "joined_server_scope": "A passed real remote connection to the disposable matched server must be reported separately. Title-only, loading-only, integrated-world, API simulation or socket readiness are not joined-server proof. Exact original-pack parity remains unavailable where the pinned companion/EMIAccelerator inputs are missing.",
        "reused_work": "Do not rerun the already completed portrait-cache/restart/reload/coexistence matrix to manufacture production coverage. Historical images retain their original run/commit and development-launcher scope.",
        "privacy": "Allowlisted original game-window/framebuffer PNGs and JSON/log evidence only. No user account data, actual player records, worlds, resource archives, downloaded dependencies, raw artwork, config copies or credentials are included.",
        "log_snapshot_policy": "Each collected log is a byte-for-byte snapshot read once; its recorded size/hash describes that copied snapshot, which may be a prefix if a process flushes later.",
        "captures": captures, "files": files,
    }
    (staging / "EVIDENCE.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    lines = ["# Unyielding Dex — production entrypoint evidence", "",
        f"Run: [{run_url}]({run_url})  ", f"Verification commit: `{commit}`", "",
        f"Exact test JAR: `{JAR['file']}` ({JAR['bytes']:,} bytes), SHA-256 `{JAR['sha256']}`.", "",
        manifest["exact_test_jar"]["identity_scope"], "", manifest["fixture_scope"], "",
        "## What this run actually reached", "",
        f"Probe compilation: **{manifest['probe_compile_outcome']}**. Public pack preparation: **{manifest['pack_prepare_outcome']}**. Installed runtime preparation: **{manifest['prepare_outcome']}**. Runtime step: **{manifest['runtime_outcome']}**.", "",
        "Read the original `runtime/production-client.json`, `runtime/production-server.json` and `current/build/production/` reports for actual observations and failed/incomplete checks. Artifact collection by itself is not a passing test.", "",
        manifest["runtime_loading_required"], "", manifest["baseline_required"], "",
        "## Original captures from this run", "",
        "| Original PNG | Scenario | Capture path | Run / commit |", "| --- | --- | --- | --- |"]
    for capture in current:
        scenario = str(capture["scenario"]).replace("|", "\\|").replace("\n", " ")
        method = "Native game window" if capture["file"].startswith("early/") else "Minecraft framebuffer"
        lines.append(f"| [{Path(capture['file']).name}]({capture['file']}) | {scenario} | {method} | [Run]({run_url}) · `{commit[:12]}` |")
    if not current:
        lines += ["", "**No original screenshot was completed in this run.** Logs/results identify the reached stage; no substitute or simulated image is supplied."]
    lines += ["", "## GUI and joined-server coverage", "", manifest["gui_setting_scope"], "",
              manifest["joined_server_scope"], "", "## Completed evidence reused unchanged", ""]
    if reused:
        lines += [f"[Run 46550701621]({PRIOR_RUN}) at `{PRIOR_COMMIT}` is retained under [{reused['directory']}/README.md]({reused['directory']}/README.md). Its 91 files and 45 original PNGs retain their original identities, including the original attribution of Run6 and the failed Run16 attempt.", "",
                  reused["verification"], "", reused["scope"], ""]
    else:
        lines += ["Historical consolidation was incomplete; inspect collection_errors in EVIDENCE.json.", ""]
    if retained_attempts:
        lines += ["## Failed installed-release attempt retained unchanged", ""]
        for attempt in retained_attempts:
            prefix = attempt["directory"]
            lines += [f"[Run 46810199229]({attempt['run']}) at `{attempt['commit']}` remains **failed**. Its four original early-window captures, 13 other current-attempt payloads and two unchanged source metadata files are retained under `{prefix}/`.", "",
                attempt["scope"], "", attempt["verification"], "", attempt["source_metadata_scope"], "",
                f"- [Original failed runtime report]({prefix}/current/build/production/runtime.json)",
                f"- [Original client failure log]({prefix}/current/build/production/client.log)",
                f"- [Original early capture index]({prefix}/current/build/production/early-captures.json)",
                f"- [Unchanged original source manifest]({prefix}/source-EVIDENCE.json)", ""]
    lines += ["## Exact input gaps", "",
              "- Required original Unyielding companion: project `1766517`, file `9598277`; the approved exact artifact returned HTTP 403. This is a limitation of the derived fixture, not an assertion that the original companion is optional.",
              "- EMIAccelerator: project `1542062`, file `8443308`; original exact pin unavailable. See current provenance for the actual recipe-viewer artifact, if present.", "",
              "## Headless evidence and privacy", "", manifest["headless_evidence"], "",
              manifest["privacy"], "", manifest["log_snapshot_policy"], ""]
    if errors:
        lines += ["## Collection limitations", ""] + ["- " + error for error in errors] + [""]
    (staging / "README.md").write_text("\n".join(lines), encoding="utf-8")
    if destination.exists():
        raw = destination.with_name(destination.name + ".raw-" + str(os.getpid()))
        destination.rename(raw)
    staging.rename(destination)
    print(f"Consolidated {len(files)} payloads: {len(current)} current original captures, "
          f"{len(captures) - len(current)} historical captures; {len(errors)} collection limitations.", flush=True)
    return 1 if errors else 0


if __name__ == "__main__":
    raise SystemExit(main())
