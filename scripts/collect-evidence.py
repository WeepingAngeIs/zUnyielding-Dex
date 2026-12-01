"""Collect original CI captures and explicitly scoped results; never collect worlds or player data."""
import hashlib
import json
import os
from pathlib import Path
import shutil

if os.environ.get("GITHUB_ACTIONS") != "true":
    raise SystemExit("Evidence collection runs in GitHub Actions only.")

root = Path.cwd()
destination = root / "build/evidence"
destination.mkdir(parents=True, exist_ok=True)
commit = os.environ["GITHUB_SHA"]
run_url = f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/actions/runs/{os.environ['GITHUB_RUN_ID']}"
scope = "Actual Minecraft 1.21.1 / NeoForge 21.1.249 / Cobblemon 1.8.4 client and disposable localhost server, software OpenGL; not the full Unyielding pack or a live Xaero integration."

def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def copied_metadata(target, relative):
    # A source log can grow after copyfile returns. Describe the stable copied
    # payload, using one byte read for both its digest and its size.
    payload = target.read_bytes()
    return {"file": relative.as_posix(), "sha256": hashlib.sha256(payload).hexdigest(), "bytes": len(payload)}

def scenario(name):
    if "failure-" in name:
        return "Actual client framebuffer at a failed fixture stage; diagnostic only, not a passing Dex or headless test"
    if "native-loading-warning-" in name:
        return "Actual native NeoForge loading-warning screen; see the client report for its exact warning review and any Proceed action. Diagnostic startup evidence, not a passing Dex frame or world-entry result"
    if "native-experimental-world-warning-" in name:
        return "Actual native experimental-world backup/load confirmation screen captured before Create Backup and Load. Startup diagnostic, not a Dex frame or proof that backup or world loading succeeded"
    if "origin-onboarding" in name or "native-origin-" in name:
        return "Actual native NeoOrigins onboarding of the disposable synthetic CI player; not a Dex performance result"
    if "pack-custom-form" in name:
        return "Actual derived-pack Alloette Vex custom-form portrait through the Dex UI; see runtime READY/cache checks"
    if "coexistence-new-art" in name:
        return "Actual Dex renders one newly requested portrait while Cobbledex, optimizer and EMI are loaded"
    if "small" in name:
        return "Actual Dex at 320×240 logical size (960×720 window, GUI scale 3)"
    if "reloaded" in name:
        return "Actual Dex after native resource reload; consult results for cache reuse"
    if "shiny" in name:
        return "Actual Dex shiny preview"
    if "alolan" in name or "alternate" in name:
        return "Actual Dex alternate-form preview"
    if "missing" in name:
        return "Actual Dex custom species/form without artwork"
    if "map" in name:
        return "Optional map API test fixture only; not Xaero integration"
    return "Actual Dex first visible page"

# A narrow allowlist excludes worlds, saves, accounts, player records, downloaded
# dependencies, pack overrides and source textures. PNG captures remain byte-for-byte original.
patterns = [
    "run-smoke-client/smoke-*.png",
    "run-smoke-client/smoke-client-*.json",
    "run-smoke-server/smoke-server.json",
    "run-smoke-server/smoke-progress-seed-*.json",
    "run-smoke-server/logs/latest.log",
    "run-smoke-client/logs/latest.log",
    "build/smoke/*-process.log",
    "build/smoke/coexistence-inputs.json",
    "build/smoke/fullpack-resource-budget.json",
    "build/fullpack-provenance.json",
    "run-fullpack-client/smoke-*.png",
    "run-fullpack-client/smoke-client-*.json",
    "run-fullpack-client/smoke-integrated-server-*.json",
    "run-fullpack-client/smoke-progress-seed-*.json",
    "run-fullpack-server/smoke-server.json",
    "run-fullpack-server/smoke-progress-seed-*.json",
    "run-fullpack-server/logs/latest.log",
    "run-fullpack-client/logs/latest.log",
    "build/test-results/test/TEST-*.xml",
]
files = []
captures = []
reused_baseline = None
reused_attempts = []
previous = root / "build/previous-evidence"
if (previous / "EVIDENCE.json").is_file():
    prior = json.loads((previous / "EVIDENCE.json").read_text())
    if prior.get("commit") != "d23e05f40d65e6bd15282dae5410d0d1b2cbc858":
        raise RuntimeError("Unexpected baseline evidence identity")
    prefix = Path("baseline-46521807630")
    reused_baseline = {"run": prior["run"], "commit": prior["commit"],
                       "built_jars": prior["built_jars"], "directory": prefix.as_posix(),
                       "scope": "Original completed baseline, unit/server and targeted coexistence evidence; not rerun in this continuation."}
    baseline_files = {}
    for original in prior["files"]:
        relative = Path(original["file"])
        source = (previous / relative).resolve()
        if not source.is_relative_to(previous.resolve()) or not source.is_file():
            raise RuntimeError("Invalid or changed baseline evidence file")
        target = destination / prefix / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source, target)
        item = copied_metadata(target, prefix / relative)
        if item["sha256"] != original["sha256"] or item["bytes"] != original["bytes"]:
            raise RuntimeError("Copied baseline evidence differs from its original manifest")
        baseline_files[original["file"]] = item
        files.append({**original, **item, "reused": True,
                      "origin_run": prior["run"], "origin_commit": prior["commit"]})
    for name in ("EVIDENCE.json", "README.md"):
        source = previous / name
        target = destination / prefix / name
        shutil.copyfile(source, target)
        files.append({**copied_metadata(target, prefix / name),
                      "reused": True, "origin_run": prior["run"], "origin_commit": prior["commit"]})
    for original in prior["captures"]:
        item = baseline_files[original["file"]]
        if item["sha256"] != original["sha256"] or item["bytes"] != original["bytes"]:
            raise RuntimeError("Baseline capture differs from its original file record")
        captures.append({**original, **item, "reused": True})

# actions/download-artifact supplies this extracted, immutable Run16 artifact.
# Retain only the reviewed failure and its context, never its nested Run6 copy.
# Pin each selected payload because this input does not expose the original ZIP.
previous_broader = root / "build/previous-broader-evidence"
if previous_broader.exists():
    prior_run = "https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46546870033"
    prior_commit = "dfb4520d336abf24220221a280438e9fd4a74992"
    prior_artifact = 15440695021
    selected = {
        "EVIDENCE.json": (40326, "16d7f1e496515bb7b5d35eec6f708b1e843439086dede549a975017b247b5798"),
        "build/fullpack-provenance.json": (1469558, "0248008d72064b421648d9831914f65f5b5a81fd858d73eab66a69e186e105ab"),
        "build/smoke/fullpack-resource-budget.json": (44676, "c41d62a2d29bd294c77404efb4e59a61f4ee00373c28d0c0aa85103eedc8c0fc"),
        "run-fullpack-server/smoke-server.json": (201441, "420b2bf5c301783de78d07088bb69ba47f7fe61d11bcefe7794e8ca5e44e8615"),
        "run-fullpack-client/smoke-client-fullpack-cold.json": (290232, "2e8c67e46bc035aca6dcccc1bcde6752e226d2f67af9d59c04439c0c986cb308"),
        "run-fullpack-client/smoke-failure-wait-world-fullpack-cold.png": (47119, "2afd8e5da356b206677400ad9fbe6eab15711e299285e36bf607c213017772f7"),
    }
    payloads = {}
    for name, (expected_bytes, expected_sha256) in selected.items():
        source = previous_broader / name
        if source.is_symlink() or not source.is_file() or not source.resolve().is_relative_to(previous_broader.resolve()):
            raise RuntimeError("Missing or unsafe selected Run16 evidence: " + name)
        payload = source.read_bytes()
        if len(payload) != expected_bytes or hashlib.sha256(payload).hexdigest() != expected_sha256:
            raise RuntimeError("Selected Run16 evidence differs from the independently audited original: " + name)
        payloads[name] = payload
    prior = json.loads(payloads["EVIDENCE.json"])
    if prior.get("run") != prior_run or prior.get("commit") != prior_commit or prior.get("fullpack_runtime_outcome") != "failure":
        raise RuntimeError("Run16 origin or failed outcome changed")
    prior_files = {item["file"]: item for item in prior["files"]}
    for name, (expected_bytes, expected_sha256) in selected.items():
        if name == "EVIDENCE.json":
            continue
        original = prior_files.get(name, {})
        if original.get("bytes") != expected_bytes or original.get("sha256") != expected_sha256:
            raise RuntimeError("Run16 source manifest does not identify the selected original: " + name)
    failure_name = "run-fullpack-client/smoke-failure-wait-world-fullpack-cold.png"
    original_captures = [item for item in prior["captures"] if item["file"] == failure_name]
    if len(original_captures) != 1 or original_captures[0].get("run") != prior_run or original_captures[0].get("commit") != prior_commit:
        raise RuntimeError("Run16 failure capture origin changed")
    prefix = Path("attempt-46546870033")
    retained_paths = []
    for name, payload in payloads.items():
        relative = prefix / ("source-EVIDENCE.json" if name == "EVIDENCE.json" else name)
        target = destination / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(payload)
        item = copied_metadata(target, relative)
        if (item["bytes"], item["sha256"]) != selected[name]:
            raise RuntimeError("Copied Run16 payload differs from its original: " + name)
        retained_paths.append(relative.as_posix())
        files.append({**item, "reused": True, "origin_run": prior_run, "origin_commit": prior_commit,
                      "origin_artifact_id": prior_artifact, "origin_file": name})
        if name == failure_name:
            captures.append({**original_captures[0], **item, "reused": True,
                             "origin_artifact_id": prior_artifact, "origin_file": name})
    reused_attempts.append({
        "run": prior_run, "commit": prior_commit, "artifact_id": prior_artifact,
        "artifact_name": "unyielding-dex-evidence-" + prior_commit,
        "audited_original_zip_sha256": "61360e89c39f8adbb875b913cfec1097b28209445224b96fd98f075ddec16b12",
        "verification": "The ZIP hash records the prior independent archive audit. This extracted download is checked against six pinned original payload hashes and sizes, then the copied payloads are hashed again; no ZIP re-hash is claimed here.",
        "directory": prefix.as_posix(), "files": retained_paths, "runtime_outcome": "failure",
        "scope": "Original Run16 failed WAIT_WORLD capture and client report, numeric memory/cleanup observations, dedicated bootstrap report and pack provenance. Not rerun or reclassified as a current passing result. No nested baseline, logs, worlds, saves or extracted assets copied.",
        "source_manifest_scope": "source-EVIDENCE.json is the unchanged complete original manifest. It also references originals outside this deliberately selected subset; only this record's files are copied here.",
    })
elif os.environ.get("PACK_ONLY") == "true":
    raise RuntimeError("Consolidated pack-only evidence requires Run16 at build/previous-broader-evidence")

for pattern in patterns:
    for source in sorted(root.glob(pattern)):
        relative = source.relative_to(root)
        target = destination / relative
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(source, target)
        item = copied_metadata(target, relative)
        files.append(item)
        if source.suffix == ".png":
            phase = "coexistence" if "coexistence" in source.name else "warm / fresh JVM" if "warm" in source.name else "cold"
            capture_scope = scope
            if "fullpack" in relative.as_posix():
                capture_scope = "Actual client attempt using a public Unyielding 1.0.14-derived fixture, configured for a disposable integrated world after a separate dedicated bootstrap. Read the phase reports for actual reached state and fullpack-provenance.json for omissions/substitutions. Software OpenGL; not the user's installation or broader remote-handshake parity."
                phase = "derived-pack " + phase
            elif phase == "coexistence":
                capture_scope += " Targeted coexistence adds exact public Cobbledex 2.32.18, optimizer beta.2 and EMI 1.1.24; see dependency hashes."
            captures.append({**item, "scenario": scenario(source.name),
                             "phase": phase,
                             "original_in_game_capture": True, "run": run_url, "commit": commit, "scope": capture_scope})

jars = [{"file": p.name, "sha256": digest(p)} for p in sorted((root / "build/libs").glob("unyielding-dex-*.jar"))
        if not p.name.endswith("-sources.jar")]
manifest = {
    "project": "Unyielding Dex", "commit": commit, "run": run_url,
    "run_attempt": os.environ.get("GITHUB_RUN_ATTEMPT", "1"),
    "scope": scope,
    "runtime_loading": "ModDevGradle development classpath compiled at this exact commit; JARs below were built in the same job. CI-only fixtures are excluded from the delivery JAR.",
    "fullpack_launch_mode": "Only the broader fixture supplies FML's production system property so released mods do not call absent development helpers. FMLEnvironment.production must be true while FMLLoader.isProduction remains false. This is still a development launcher, not a retail installation; actual flags are required in completed runtime reports.",
    "fullpack_topology": "This continuation requires the dedicated bootstrap to save and terminate before copying its disposable world for native Quick Play singleplayer. Client/integrated-server cold and warm phases share one game JVM at a time. Their data reports are separate from dedicated linkage/mod-set evidence and do not prove broader remote-handshake parity.",
    "built_jars": jars,
    "reused_baseline": reused_baseline,
    "reused_attempts": reused_attempts,
    "fullpack_prepare_outcome": os.environ.get("FULLPACK_PREPARE_OUTCOME", "not attempted"),
    "fullpack_runtime_outcome": os.environ.get("FULLPACK_RUNTIME_OUTCOME", "not attempted"),
    "delivery_gate": "The separate test JAR artifact is uploaded only when compilation, unit tests, baseline cold/warm client phases and targeted coexistence pass. The broader derived-pack attempt is reported separately and does not silently determine this gate.",
    "headless_evidence": "Unit tests and dedicated-server checks have logs/results and no screenshot. Client screenshots do not prove those headless checks.",
    "log_snapshot_policy": "Logs are snapshots of the bytes copied during evidence collection. Processes may still flush their source logs during shutdown, so a snapshot can be a prefix. Hashes and byte sizes describe the copied payload, read once, rather than the later live source.",
    "privacy": "Only synthetic disposable fixture state. No user installation, player save, credentials or extracted artwork is included.",
    "captures": captures, "files": files,
}
(destination / "EVIDENCE.json").write_text(json.dumps(manifest, indent=2) + "\n")
lines = ["# Unyielding Dex — verification evidence", "", f"- Run: {run_url}", f"- Commit: `{commit}`", "",
         scope, "", manifest["runtime_loading"], ""]
if reused_baseline:
    lines += ["## Reused completed baseline", "",
              f"The original baseline and coexistence captures/results below remain attributed to [{reused_baseline['run']}]({reused_baseline['run']}) at `{reused_baseline['commit']}`. They were copied byte-for-byte with SHA-256 checks; those completed tests were not rerun.", "",
              "This continuation reproduces and checks the exact tested JAR checksum before attempting the broader pack. Each image retains its original run and commit.", ""]
if reused_attempts:
    retained = reused_attempts[0]
    retained_prefix = retained["directory"]
    lines += ["## Retained broader failure", "",
              f"[Run 46546870033]({retained['run']}) at `{retained['commit']}` remains a **failed** broader attempt. Its one original failure screenshot and five JSON files are retained under `{retained_prefix}/`; no completed test was rerun to produce this history.", "",
              f"Source artifact: `{retained['artifact_id']}`. Previously audited ZIP SHA-256: `{retained['audited_original_zip_sha256']}`.", "",
              retained["verification"], "", retained["source_manifest_scope"], "",
              f"- [Failed client result]({retained_prefix}/run-fullpack-client/smoke-client-fullpack-cold.json): WAIT_WORLD timeout and actual failure-frame identity.",
              f"- [Resource measurements]({retained_prefix}/build/smoke/fullpack-resource-budget.json): observed heaps/RSS, process cleanup and world-copy boundary.",
              f"- [Dedicated bootstrap result]({retained_prefix}/run-fullpack-server/smoke-server.json): separately completed server checks and native data scope.",
              f"- [Pack provenance]({retained_prefix}/build/fullpack-provenance.json): that attempt's exact public inputs, omissions and substitutions.",
              f"- [Original source manifest]({retained_prefix}/source-EVIDENCE.json): unchanged provenance, including its original capture record.", ""]
lines += ["## Original in-game screenshots", ""]
if captures:
    lines += ["| Capture | Scenario | Phase | Actual run / commit |", "| --- | --- | --- | --- |"]
    for capture in captures:
        lines.append(f"| [{Path(capture['file']).name}]({capture['file']}) | {capture['scenario']} | {capture['phase']} | [Run]({capture['run']}) · `{capture['commit'][:12]}` |")
else:
    lines += ["No screenshot was completed in this run. See the client results/logs for the failure stage."]
baseline_prefix = "baseline-46521807630/" if reused_baseline else ""
lines += ["", "## Headless checks", "", manifest["headless_evidence"], "",
          f"Unit XML: `{baseline_prefix}build/test-results/test/`. Server results: `{baseline_prefix}run-smoke-server/smoke-server.json`.", "",
          manifest["log_snapshot_policy"], "",
          "## Broader pack attempt", "",
          f"Preparation: **{manifest['fullpack_prepare_outcome'] or 'not attempted'}**. Runtime: **{manifest['fullpack_runtime_outcome'] or 'not attempted'}**.", "",
          "This separately reported attempt does not turn baseline results into full-pack evidence. See `build/fullpack-provenance.json` and the fullpack logs/results for its actual coverage and deviations.", "",
          manifest["fullpack_launch_mode"], "",
          manifest["fullpack_topology"], "",
          "## Exact build identity", ""]
for jar in jars:
    lines.append(f"- `{jar['file']}` — SHA-256 `{jar['sha256']}`")
lines += ["", manifest["delivery_gate"], "", "Every captured file's SHA-256 is recorded in `EVIDENCE.json`.", "",
          "## Earlier evidence retained", "",
          "[Run 46516732329](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46516732329) has passing unit/server and early native-client checks, followed by a fixture form-lookup failure. It has no Dex screenshot. This evidence is retained rather than recreated as a visual demo.", "",
          "[Run 46535065752](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46535065752) passed the broader server checks but could not create the client GL window; no new screenshot. Its copied server-log snapshot has a disclosed manifest discrepancy in `docs/RESULTS.md`; subsequent collectors hash the copied payload.", "",
          "[Run 46536802101](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46536802101) initialized real OpenGL 4.5 and passed client mod checks, then exhausted the Java heap during pack resource loading before opening the Dex. Minecraft dropped selected file packs; no new screenshot or valid Dex timing. Its 55 payload hashes match. These earlier results are linked, not reclassified as this run's results.", "",
          "[Run 46540051622](https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46540051622) ended cancelled after its runtime remained active beyond the expected deadlines. Only its pre-attempt reused baseline snapshot was available; completed job-log retrieval returned404. No new broader result or screenshot is claimed, and the cause was not established by those observations.", "",
          manifest["privacy"], ""]
(destination / "README.md").write_text("\n".join(lines))
if os.environ.get("GITHUB_STEP_SUMMARY") and "FULLPACK_RUNTIME_OUTCOME" in os.environ:
    new_captures = sum(not capture.get("reused", False) for capture in captures)
    reused_captures = len(captures) - new_captures
    with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a") as summary:
        summary.write("\n## Verification scope and evidence\n\n")
        if reused_baseline:
            summary.write(f"Completed baseline/coexistence evidence is reused from [{reused_baseline['run']}]({reused_baseline['run']}); it was not rerun.\n\n")
        if reused_attempts:
            summary.write("The artifact also retains Run 46546870033's original failed WAIT_WORLD screenshot and five pinned JSON files. That historical failure remains separate from this attempt's outcome; its tests were not rerun.\n\n")
        summary.write(f"Broader derived-pack preparation: **{manifest['fullpack_prepare_outcome']}**. Runtime: **{manifest['fullpack_runtime_outcome']}**. These are the actual outcomes even when this optional attempt leaves the overall job green.\n\n")
        summary.write(f"Original screenshots in this run: **{new_captures}**. Reused originals with their own provenance: **{reused_captures}**. Headless checks have logs/results and no screenshot.\n\n")
        summary.write(f"Evidence artifact: `unyielding-dex-evidence-{commit}`. Consult its `EVIDENCE.json` and README for per-scenario scope, hashes and originating run/commit.\n\n")
print(f"Collected {len(captures)} original screenshots and {len(files) - len(captures)} log/result files for {commit}")
