#!/usr/bin/env python3
"""Bounded cold installed-release client, then matching localhost server join.

No Gradle game target, production-property override, synthetic Dex screen or user
instance is involved. A focused restart profile retains the exact same client data.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import signal
import shutil
import socket
import subprocess
import sys
import time

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "build/production"
EVIDENCE = ROOT / "build/production-evidence/runtime"
CLIENT = ROOT / "run-production-client"
SERVER = ROOT / "run-production-server"
PRODUCT_SHA = "00da2c3e83ea5e8c1fc58afb062a2b8310a52a9748eb5f254c965096ab75b9c6"
PRODUCT_FILE = "unyielding-dex-0.1.0-test.3.jar"
SAMPLES = []
STARTED = time.monotonic()
DEADLINE = 0.0
PROCESS_LOGS = []
CLEANUP = []


def atomic_json(path: Path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_suffix(path.suffix + ".tmp")
    temporary.write_text(json.dumps(value, indent=2) + "\n")
    temporary.replace(path)


def load(path: Path):
    if not path.is_file():
        return None
    try:
        return json.loads(path.read_text())
    except (OSError, ValueError):
        return None


def sample(stage):
    memory = {}
    for line in Path("/proc/meminfo").read_text().splitlines():
        key, value = line.split(":", 1)
        if key in {"MemTotal", "MemAvailable", "SwapTotal", "SwapFree"}:
            memory[key] = int(value.split()[0])
    java_rss = []
    for path in Path("/proc").glob("[0-9]*/status"):
        try:
            values = dict(line.split(":", 1) for line in path.read_text().splitlines() if ":" in line)
            if values.get("Name", "").strip() == "java":
                java_rss.append(int(values.get("VmRSS", "0 kB").split()[0]))
        except (OSError, ValueError):
            continue
    row = {"stage": stage, "elapsed_seconds": round(time.monotonic() - STARTED, 3),
           "host_kib": memory, "java_process_count": len(java_rss),
           "java_rss_descending_kib": sorted(java_rss, reverse=True), "java_rss_sum_kib": sum(java_rss)}
    cgroup = {}
    for name in ("memory.current", "memory.max", "memory.swap.current", "memory.swap.max", "memory.events"):
        path = Path("/sys/fs/cgroup") / name
        if path.is_file():
            value = path.read_text().strip()
            cgroup[name] = int(value) if value.isdecimal() else value
    row["cgroup"] = cgroup
    if len(SAMPLES) < 600:
        SAMPLES.append(row)
    atomic_json(OUT / "resources.json", {"schema": 1, "samples": SAMPLES, "cleanup": CLEANUP,
        "scope": "Numeric shared-host samples, not Anya's hardware or an isolated Dex allocation profile",
        "requested_heap_mib": {"client": 10240, "server": 3072},
        "topology": "10GiB client first to real title, then matching derived 3GiB dedicated server",
        "server_heap_basis": "Run17 measured server-ready heap used2720057432bytes; a2GiB ceiling is below that observation",
        "server_start_gate": "MemAvailable+SwapFree at least3.5GiB after client title",
        "low_memory_stop": "MemAvailable<256MiB and SwapFree<256MiB for three consecutive samples",
        "privacy": "No argv, environment, heap dumps, saves or player files collected"})
    return row


def start(command, cwd, label, stdin=False):
    output = (OUT / (label + ".log")).open("w")
    PROCESS_LOGS.append(output)
    # The game and visual helpers receive display/runtime settings and public run
    # identity only. Actions service credentials and Java injection variables are
    # unnecessary in the disposable game process and are not inherited.
    allowed_environment = {"PATH", "JAVA_HOME", "HOME", "USER", "LOGNAME", "SHELL", "TMPDIR", "TMP", "TEMP",
        "DISPLAY", "XAUTHORITY", "LANG", "TZ", "XDG_RUNTIME_DIR", "XDG_CONFIG_HOME", "XDG_CACHE_HOME",
        "LIBGL_ALWAYS_SOFTWARE", "ALSOFT_DRIVERS", "GITHUB_ACTIONS", "GITHUB_SHA", "GITHUB_RUN_ID",
        "GITHUB_RUN_ATTEMPT", "GITHUB_REPOSITORY", "GITHUB_REF", "GITHUB_WORKSPACE", "RUNNER_ENVIRONMENT", "RUNNER_OS"}
    environment = {key: value for key, value in os.environ.items() if key in allowed_environment or key.startswith("LC_")}
    return subprocess.Popen(command, cwd=cwd, stdout=output, stderr=subprocess.STDOUT,
                            stdin=subprocess.PIPE if stdin else subprocess.DEVNULL,
                            env=environment, text=True, start_new_session=True)


def stop(process, label, graceful=False):
    if process is None:
        return
    record = {"label": label}
    if process.poll() is not None:
        record.update(exit_code=process.returncode, already_exited=True, termination_signal_sent=False)
        CLEANUP.append(record)
        return
    if graceful and process.poll() is None and process.stdin:
        try:
            process.stdin.write("stop\n")
            process.stdin.flush()
            process.wait(timeout=20)
            record["graceful_stop"] = True
        except (BrokenPipeError, OSError, subprocess.TimeoutExpired):
            record["graceful_stop"] = False
    try:
        os.killpg(process.pid, signal.SIGTERM)
    except ProcessLookupError:
        pass
    try:
        process.wait(timeout=10)
    except subprocess.TimeoutExpired:
        try:
            os.killpg(process.pid, signal.SIGKILL)
        except ProcessLookupError:
            pass
        process.wait(timeout=10)
        record["sigkill_required"] = True
    record["exit_code"] = process.returncode
    CLEANUP.append(record)


def properties(side, profile, phase="seed"):
    game = CLIENT if side == "client" else SERVER
    return ["-Dunyieldingdex.productionProbe=true", "-Dunyieldingdex.productionProbe.side=" + side,
            "-Dunyieldingdex.productionProbe.profile=" + profile,
            "-Dunyieldingdex.productionProbe.restartPhase=" + phase,
            "-Dunyieldingdex.productionProbe.evidence=" + str(EVIDENCE),
            "-Dunyieldingdex.productionProbe.productJar=" + str(game / "mods" / PRODUCT_FILE),
            "-Dunyieldingdex.productionProbe.provenance=" + str(ROOT / "build/production-provenance.json")]


def focus_once(client, marker_name, ack_name, milestone, report):
    actions = report.setdefault("native_focus_actions", {})
    if milestone in actions:
        raise RuntimeError("Native focus is limited to one attempt per genuine milestone: " + milestone)
    ready_path, ack_path = EVIDENCE / marker_name, EVIDENCE / ack_name
    if not ready_path.is_file() or ready_path.is_symlink() or ack_path.exists() or ack_path.is_symlink():
        raise RuntimeError("Native focus requires a real fresh milestone marker and new acknowledgment")
    marker = ready_path.read_bytes()
    if len(marker) > 1024 * 1024:
        raise RuntimeError("Native focus readiness marker exceeds its bound")
    ready_digest = hashlib.sha256(marker).hexdigest()
    remaining = DEADLINE - time.monotonic()
    if remaining <= 1:
        raise RuntimeError("Runtime deadline reached before native focus: " + milestone)
    action = {"ready_marker": marker_name, "ready_sha256": ready_digest,
              "acknowledgment": ack_name, "attempted": True,
              "scope": "One native focus-only request for the PID-owned game window; no key/mouse event or UI-success assertion"}
    actions[milestone] = action
    atomic_json(OUT / "runtime.json", report)
    result = subprocess.run([sys.executable, str(ROOT / "scripts/production-native-input.py"),
        "--focus-only", "--pid", str(client.pid), "--ready", str(ready_path), "--ack", str(ack_path)],
        cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
        timeout=min(20, remaining), check=False)
    (OUT / (milestone + "-native-focus.log")).write_text(result.stdout)
    ack = load(ack_path) or {}
    verified = (result.returncode == 0 and ack.get("action") == "native-x11-focus-only"
                and ack.get("outcome") == "focused" and ack.get("focus_verified") is True
                and ack.get("events_sent") is False and ack.get("keys") == []
                and ack.get("owner_pid") == client.pid and ack.get("pid") == client.pid
                and ack.get("commit") == os.environ.get("GITHUB_SHA")
                and ack.get("ready_marker", {}).get("sha256") == ready_digest)
    action.update(helper_exit_code=result.returncode, focus_verified=verified, events_sent=ack.get("events_sent"))
    atomic_json(OUT / "runtime.json", report)
    if not verified:
        raise RuntimeError("Native focus-only milestone did not verify: " + milestone)


def wait_until(predicate, seconds, stage, processes, on_poll=None):
    end = min(DEADLINE, time.monotonic() + seconds)
    low = 0
    next_sample = 0.0
    while time.monotonic() < end:
        value = predicate()
        if value:
            return value
        for label, process in processes:
            if process.poll() is not None:
                raise RuntimeError(label + " exited before " + stage + "; exit=" + str(process.returncode))
        if on_poll is not None:
            on_poll()
        if time.monotonic() >= next_sample:
            row = sample(stage)
            next_sample = time.monotonic() + 5
            memory = row["host_kib"]
            low = low + 1 if memory.get("MemAvailable", 0) < 256 * 1024 and memory.get("SwapFree", 0) < 256 * 1024 else 0
            if low >= 3:
                raise RuntimeError("Bounded host memory guard stopped stage: " + stage)
        time.sleep(.5)
    raise RuntimeError("Stage deadline reached: " + stage)


def report_final():
    document = load(EVIDENCE / "production-client.json")
    return document if document and document.get("status") in ("passed", "failed", "incomplete") else None


def record_provider_logs(report):
    log = OUT / "client.log"
    if not log.is_file():
        return
    # Only explicit known early-provider diagnostic lines are summarized here.
    lines = log.read_text(errors="replace").splitlines()
    requested = [line for line in lines if "Loading ImmediateWindowProvider " in line]
    unavailable = [line for line in lines if "Failed to find ImmediateWindowProvider " in line]
    disabled = [line for line in lines if "ImmediateWindowProvider not loading because" in line]
    report["early_provider_launcher_log"] = {"requested_selection_lines": requested[:4],
        "missing_provider_lines": unavailable[:4], "disabled_provider_lines": disabled[:4],
        "scope": "Loader selection/failure diagnostics; selected instance and overlay class are separately observed by the probe",
        "configuration_sha256_after_launch": hashlib.sha256((CLIENT / "config/fml.toml").read_bytes()).hexdigest()
            if (CLIENT / "config/fml.toml").is_file() else "missing"}


def observe_early_captures(report, process, client_pid):
    index = load(OUT / "early-captures.json") or {}
    verified, rejected = [], []
    for entry in index.get("captures", []):
        name = entry.get("file", "")
        path = ROOT / "build/production-evidence/early" / name
        try:
            if (Path(name).name != name or not name.startswith("early-") or not name.endswith(".png")
                    or path.is_symlink() or not path.is_file() or path.stat().st_size > 24 * 1024 * 1024
                    or entry.get("window_owner_pid") != client_pid):
                raise ValueError("Invalid original game-window capture identity")
            data = path.read_bytes()
            if (not data.startswith(b"\x89PNG\r\n\x1a\n") or len(data) != entry.get("bytes")
                    or hashlib.sha256(data).hexdigest() != entry.get("sha256")):
                raise ValueError("Original PNG does not match its capture index")
            verified.append(name)
        except (OSError, ValueError) as failure:
            rejected.append({"file": name, "reason": str(failure)})
    report.setdefault("visual_coverage", {})["early_original_window_captures"] = {
        "helper_exit_code": process.poll() if process is not None else None,
        "helper_outcome": index.get("outcome", "missing"),
        "indexed_count": len(index.get("captures", [])), "verified_count": len(verified),
        "verified_files": verified, "rejected": rejected, "original_capture_present": bool(verified),
        "scope": "Original native game-owned window PNG presence and integrity; exact early/later scene remains tied to timestamps, runtime provider and image review",
    }


def complete_client_flow(client, server, report, profile, tag=""):
    report["matching_remote_join"] = "server_ready_verifying_native_focus"
    focus_once(client, "production-server.json", "production-client-before-connect-focus.json",
               tag + "before-connect", report)
    report["matching_remote_join"] = "server_ready_waiting_native_join"
    atomic_json(OUT / "runtime.json", report)
    late_focus_attempted = False
    def recover_confirmed_join_pause():
        nonlocal late_focus_attempted
        if late_focus_attempted:
            return
        request = load(EVIDENCE / "production-client-join-focus-ready.json")
        if request is None:
            return
        if (request.get("status") != "ready" or request.get("passed") is not True
                or request.get("product_sha256") != PRODUCT_SHA
                or request.get("joined_actual_tcp") is not True
                or request.get("origins_server_confirmed") is not True
                or request.get("screen") != "net.minecraft.client.gui.screens.PauseScreen"
                or not all(isinstance(request.get(key), bool) for key in ("minecraft_window_active", "glfw_focused"))
                or not any(request.get(key) is False for key in ("minecraft_window_active", "glfw_focused"))):
            raise RuntimeError("Unreviewed late-focus request; no native focus attempt made")
        late_focus_attempted = True
        focus_once(client, "production-client-join-focus-ready.json", "production-client-join-focus.json",
                   tag + "confirmed-joined-pause", report)
    entry = wait_until(lambda: load(EVIDENCE / "production-client-entry-ready.json") or report_final(),
                       240, "native_remote_join", [("client", client), ("server", server)],
                       on_poll=recover_confirmed_join_pause)
    if entry.get("status") != "ready":
        raise RuntimeError("Native joined entry did not become ready: " + entry.get("status", "unknown"))
    report["matching_remote_join"] = "joined_probe_entry_ready"
    input_result = subprocess.run([sys.executable, str(ROOT / "scripts/production-native-input.py"),
        "--pid", str(client.pid), "--ready", str(EVIDENCE / "production-client-entry-ready.json"),
        "--ack", str(EVIDENCE / "production-client-entry-input.json")], cwd=ROOT,
        stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, timeout=30, check=False)
    (OUT / (tag + "native-input-helper.log")).write_text(input_result.stdout)
    report["native_dex_entry"] = "input_sent" if input_result.returncode == 0 else "input_failed"
    if input_result.returncode:
        raise RuntimeError("Native XTest key input failed; no Dex entry was fabricated")
    last_ui_request = 0
    native_actions = report.setdefault(tag + "native_ui_actions", [])
    def dispatch_native_ui():
        nonlocal last_ui_request
        request_path = EVIDENCE / "production-client-ui-request.json"
        request = load(request_path)
        if not request or request.get("request_id", 0) == last_ui_request:
            return
        number = request.get("request_id")
        if (number != last_ui_request + 1 or not 1 <= number <= 80
                or request.get("pid") != client.pid or request.get("product_sha256") != PRODUCT_SHA
                or request.get("commit") != os.environ.get("GITHUB_SHA")
                or str(request.get("run_id")) != os.environ.get("GITHUB_RUN_ID")):
            raise RuntimeError("Unreviewed or out-of-order native UI request")
        last_ui_request = number  # Never replay a partially sent action.
        request_digest = hashlib.sha256(request_path.read_bytes()).hexdigest()
        result = subprocess.run([sys.executable, str(ROOT / "scripts/production-ui-input.py"),
            "--pid", str(client.pid), "--request", str(request_path),
            "--ack", str(EVIDENCE / "production-client-ui-input.json")], cwd=ROOT,
            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
            timeout=min(20, max(1, DEADLINE - time.monotonic())), check=False)
        with (OUT / (tag + "native-ui-input-helper.log")).open("a") as output:
            output.write(result.stdout)
        acknowledgment = load(EVIDENCE / "production-client-ui-input.json") or {}
        native_actions.append({"request_id": number, "name": request.get("name"),
            "request_sha256": request_digest, "helper_exit_code": result.returncode,
            "acknowledgment": acknowledgment})
        atomic_json(OUT / "runtime.json", report)
        if (result.returncode or acknowledgment.get("request_id") != number
                or acknowledgment.get("request_sha256") != request_digest
                or acknowledgment.get("events_sent") is not True):
            raise RuntimeError("Actual native UI input failed; no callback substitute used")
    final = wait_until(report_final, 540 if profile == "cache-recovery" else 300, "joined_dex_visual_probe", [("client", client), ("server", server)],
                       on_poll=dispatch_native_ui)
    report["client_probe_status"] = final.get("status")
    report["status"] = "passed" if final.get("status") == "passed" else final.get("status", "incomplete")
    report["native_dex_entry"] = "probe_observed" if final.get("status") == "passed" else "see_scoped_probe_result"
    return final


def cache_inventory():
    directory = CLIENT / "cache/unyieldingdex/v1"
    for parent in [directory, *directory.parents]:
        if parent.is_symlink():
            raise RuntimeError("Symlinked owned cache ancestor")
    result = {}
    for path in sorted(directory.glob("*.udx")):
        if (not path.is_file() or path.is_symlink() or len(result) >= 64
                or len(path.stem) != 64 or any(c not in "0123456789abcdef" for c in path.stem)
                or path.stat().st_size > 1048660):
            raise RuntimeError("Unexpected bounded cache inventory")
        data = path.read_bytes()
        result[path.name] = {"bytes": len(data), "sha256": hashlib.sha256(data).hexdigest()}
    return result


def clean_client_exit(client, phase):
    remaining = min(60, max(1, DEADLINE - time.monotonic()))
    try:
        code = client.wait(timeout=remaining)
    except subprocess.TimeoutExpired as failure:
        raise RuntimeError("Normal Minecraft shutdown did not complete; no clean restart claimed") from failure
    if code != 0:
        raise RuntimeError("Client normal shutdown returned nonzero: " + str(code))
    return {"phase": phase, "pid": client.pid, "exit_code": code, "normal_exit_observed": True,
            "termination_signal_sent": False,
            "shutdown_path": "Minecraft.stop() after actual native Dex Close; external process wait observed exit0"}


def restart_client(seed_client, server, report, launch, profile):
    if report.get("status") != "passed":
        raise RuntimeError("Warm phase requires a fully passed seed phase")
    seed = load(EVIDENCE / "production-cache-restart-seed.json")
    if (not seed or seed.get("status") != "passed" or seed.get("phase") != "seed"
            or seed.get("product_sha256") != PRODUCT_SHA or seed.get("pid") != seed_client.pid):
        raise RuntimeError("Missing exact first-JVM cache receipt")
    original = cache_inventory()
    target_name = seed["target"]["key"] + ".udx"
    if original.get(target_name) != {"bytes": seed["target"]["entry_bytes"], "sha256": seed["target"]["entry_sha256"]}:
        raise RuntimeError("Target cache file does not match actual first-JVM model proof")
    exit_receipt = clean_client_exit(seed_client, "seed")
    if cache_inventory() != original:
        raise RuntimeError("Owned cache bytes changed during seed client shutdown")
    disconnected = wait_until(lambda: load(EVIDENCE / "production-server-disconnected.json"),
        30, "seed_client_disconnected", [("server", server)])
    if disconnected.get("login_sequence") != 1 or disconnected.get("player_count") != 0:
        raise RuntimeError("Same dedicated server did not observe the first client leave")
    report["seed_clean_exit"] = exit_receipt
    report["seed_cache_files"] = original
    atomic_json(OUT / "runtime-seed.json", report)
    archive = EVIDENCE / "restart-seed"
    archive.mkdir(exist_ok=False)
    # Archive only our own probe JSON/PNGs. Keep the running server's readiness
    # report in place; remove its old connection receipt to require a new login.
    for path in list(EVIDENCE.glob("production-*")):
        if path.suffix not in {".json", ".png"} or not path.is_file() or path.is_symlink():
            raise RuntimeError("Unreviewed seed evidence path")
        if path.name == "production-server.json":
            shutil.copyfile(path, archive / path.name)
        else:
            path.replace(archive / path.name)
    proof_path = EVIDENCE / "production-cache-restart-seed-proof.json"
    shutil.copyfile(archive / "production-cache-restart-seed.json", proof_path)
    exit_receipt.update(seed_pid=seed_client.pid, seed_proof_sha256=hashlib.sha256(proof_path.read_bytes()).hexdigest(),
                        product_sha256=PRODUCT_SHA, cache_files=original,
                        same_client_directory="run-production-client", same_server_pid=server.pid)
    atomic_json(EVIDENCE / "production-cache-restart-clean-exit.json", exit_receipt)
    for name in ["client.log", "native-input-helper.log", "native-ui-input-helper.log"]:
        source = OUT / name
        if source.is_file():
            source.replace(OUT / (source.stem + "-seed.log"))
    report["status"] = "running"
    report["restart_phase"] = "warm"
    report["early_visual_scope"] = "No repeated early-window capture matrix. Existing exact test.3 Run35 loading originals are retained; the two new model framebuffers establish the restart path."
    atomic_json(OUT / "runtime.json", report)
    command = ["java", "-Xms512M", "-Xmx10G"] + properties("client", profile, "warm") + [
        "-Dunyieldingdex.productionProbe.connect=127.0.0.1:25575",
    ] + launch["client"]["jvm_arguments"] + [launch["client"]["main_class"]] + launch["client"]["game_arguments"]
    warm = start(command, CLIENT, "client")
    try:
        if warm.pid == seed_client.pid:
            raise RuntimeError("Restart did not create a distinct client process")
        report["restart_processes"] = {"seed_pid": seed_client.pid, "warm_pid": warm.pid,
            "server_pid": server.pid, "client_data_directory_reused": True,
            "launcher_arguments_reused": True, "fixture_reprepared": False,
            "cache_modified_by_launcher": False}
        ready = wait_until(lambda: load(EVIDENCE / "production-client-cold-ready.json") or report_final(),
            720, "restarted_client_title", [("client", warm), ("server", server)])
        if ready.get("status") != "ready":
            raise RuntimeError("Restarted client failed before its normal title")
        focus_once(warm, "production-client-cold-ready.json", "production-client-cold-focus.json", "restart-title", report)
        complete_client_flow(warm, server, report, profile, "restart-")
        if report.get("status") != "passed":
            raise RuntimeError("Warm client probe did not pass")
        warm_exit = clean_client_exit(warm, "warm")
        if cache_inventory() != original:
            raise RuntimeError("Owned cache bytes changed during warm reuse/normal shutdown")
        report["warm_clean_exit"] = warm_exit
        report["retained_cache_bytes_unchanged"] = True
        atomic_json(EVIDENCE / "production-cache-restart-warm-exit.json", warm_exit)
        atomic_json(OUT / "runtime.json", report)
        return warm
    except Exception as failure:
        # A failed restart cannot escape cleanup or be called a normal exit.
        atomic_json(EVIDENCE / "production-launcher-stop.json", {"status": "incomplete", "reason": str(failure)})
        end = min(DEADLINE, time.monotonic() + 12)
        while time.monotonic() < end and report_final() is None and warm.poll() is None:
            time.sleep(.25)
        stop(warm, "failed_warm_client")
        raise


def main() -> int:
    global DEADLINE
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--deadline-seconds", type=int, default=1500)
    parser.add_argument("--profile", choices=("native-ui", "cold-gui3", "cache-recovery", "world-visibility", "world-visibility-resume", "warm-cache-restart", "compact-search-filter", "compact-progress-filter"), default="native-ui")
    args = parser.parse_args()
    if args.profile in {"world-visibility", "world-visibility-resume", "warm-cache-restart", "compact-search-filter", "compact-progress-filter"} and PRODUCT_FILE != "unyielding-dex-0.1.0-test.3.jar":
        raise SystemExit("World visibility is awaiting the hosted test.3 artifact and its frozen identity; do not run the older test.2 candidate for this check")
    gui_scale = 3 if args.profile in {"cold-gui3", "cache-recovery", "warm-cache-restart", "compact-search-filter", "compact-progress-filter"} else 2
    DEADLINE = time.monotonic() + min(1500, max(30, args.deadline_seconds))
    clock = ROOT / ".ci-verification-start"
    if clock.is_file():
        DEADLINE = min(DEADLINE, time.monotonic() + max(0, 2520 - (time.time() - float(clock.read_text().strip()))))
    report = {"schema": 1, "status": "running", "errors": [], "tested_commit": os.environ.get("GITHUB_SHA"),
              "run_id": os.environ.get("GITHUB_RUN_ID"), "product_sha256": PRODUCT_SHA,
              "launch_mode": "official installed-release packaged JARs",
              "scope": ("One ordinary compact Seen-to-Caught transition on unchanged test.3 with controlled synthetic native journal setup: Bulbasaur SEEN, Eevee OWNED and Vulpix UNREGISTERED. Actual native clicks and sync, original captures, unchanged full native journal verified on client and server. No search/type, header, visibility, cache or restart reruns; no private collection or catch-mechanics claim."
                        if args.profile == "compact-progress-filter" else "One combined compact native search/type interaction on unchanged test.3: native char query, bug type, clear query and reset type; observe exact full result IDs/order and unchanged unrelated controls/progress. No cache, restart, header, visibility or full UI matrix repeated."
                        if args.profile == "compact-search-filter" else "One direct warm-cache reuse check on exact test.3: native model in a seed client, normal Minecraft shutdown with observed exit0, then a distinct client JVM and the same data/server with target disk-hit proof. No corrupt-cache, reload, header, size or legacy-replacement matrix."
                        if args.profile == "warm-cache-restart" else "Resume the unfinished Run34 normal search/model and compact native-input checks using the identical frozen test.3 JAR. Reuse Run34's four passing GUI2 actions and original roster. Startup/TCP join are prerequisites; no cache/profile matrix is repeated."
                        if args.profile == "world-visibility-resume" else "Focused own-world visibility check for the exact UI-only candidate at normal GUI2 and in-session compact GUI3, using native controls and original game captures. Passing cache recovery and prior matrices are preserved without repeats."
                        if args.profile == "world-visibility" else "One uncovered recovery case: a single simulated checksum fault in an owned disposable portrait entry, followed by real native F3+T and packaged-client regeneration with an untouched disk-hit control. No asset mutation or repeated cache/UI matrix."
                        if args.profile == "cache-recovery" else "One uncovered startup profile: GUI3 saved before cold client launch, then first native Ctrl+J opening and first search hit. No in-session scale/window mutation. Run27's passing UI matrix and earlier cache evidence are retained, not repeated."
                        if args.profile == "cold-gui3" else "Packaged UI candidate: actual native mouse hits and scrolling at GUI2 and compact GUI3. Passing cold-start/cache/coexistence evidence is retained with original scope, not rerun as a matrix."),
              "profile": args.profile,
              "actual_user_gui_scale": "unknown", "fixture_options": {"gui_scale": gui_scale, "requested_launcher_resolution": [1000, 700],
                  "dimension_scope": "Actual provider/window dimensions are recorded by the client; requested launcher dimensions are not assumed to be honored."},
              "budgets": {"job_seconds": 2700, "evidence_reserve_seconds": 180, "runtime_cap_seconds": 1500,
                          "cold_title_seconds": 720, "server_start_seconds": 420,
                          "joined_probe_seconds": 540 if args.profile == "cache-recovery" else 300,
                          "client_heap_mib": 10240, "server_heap_mib": 3072},
              "cold_title": "not_started", "matching_remote_join": "not_started", "native_dex_entry": "not_started"}
    client = server = capture = None
    early_client_pid = None
    capture_stop = OUT / "window-capture.stop"
    try:
        if os.environ.get("GITHUB_ACTIONS") != "true" or os.environ.get("RUNNER_ENVIRONMENT") != "github-hosted":
            raise RuntimeError("Production verification is restricted to disposable standard GitHub-hosted runners")
        if Path(os.environ.get("GITHUB_WORKSPACE", "")).resolve() != ROOT:
            raise RuntimeError("Runtime root must be the checked-out workspace")
        if not os.environ.get("DISPLAY"):
            raise RuntimeError("Actual Xvfb graphical display is required; headless results cannot be screenshots")
        OUT.mkdir(parents=True, exist_ok=True)
        EVIDENCE.mkdir(parents=True, exist_ok=True)
        if any(EVIDENCE.iterdir()) or capture_stop.exists():
            raise RuntimeError("Production evidence directory must be fresh for this cold run")
        preparation = load(OUT / "preparation.json")
        launch = load(OUT / "launch.json")
        if not preparation or preparation.get("status") != "ready" or not launch:
            raise RuntimeError("Verified official installed-release preparation is required")
        if launch.get("production_property_override") or launch.get("source_class_directories_on_runtime_classpath"):
            raise RuntimeError("Development classpaths or production overrides are not production evidence")
        if (CLIENT / "cache/unyieldingdex").exists() or (SERVER / "world").exists():
            raise RuntimeError("Cold fixture must not reuse a Dex cache or world")
        for game in (CLIENT, SERVER):
            product = game / "mods" / PRODUCT_FILE
            if hashlib.sha256(product.read_bytes()).hexdigest() != PRODUCT_SHA:
                raise RuntimeError("Exact tested packaged product changed before launch")
        provenance = load(ROOT / "build/production-provenance.json")
        options = ["version:3955", "guiScale:" + str(gui_scale), "renderDistance:2", "simulationDistance:5", "maxFps:60",
                   "enableVsync:false", "graphicsMode:1", "narrator:0", "soundCategory_master:0.0",
                   "onboardAccessibility:false", "lang:en_us", "tutorialStep:none", "joinedFirstServer:true",
                   "hideBundleTutorial:true", "skipMultiplayerWarning:true",
                   "resourcePacks:" + json.dumps(provenance.get("resource_pack_order", ["vanilla", "mod_resources"]))]
        (CLIENT / "options.txt").write_text("\n".join(options) + "\n")
        report["startup_profile"] = {"name": args.profile, "saved_gui_scale": gui_scale,
            "options_written_before_jvm": True,
            "synthetic_options_sha256": hashlib.sha256((CLIENT / "options.txt").read_bytes()).hexdigest(),
            "origin": "Generated disposable CI options only; no user profile or private configuration imported"}
        (SERVER / "eula.txt").write_text("eula=true\n")
        (SERVER / "server.properties").write_text("\n".join([
            "server-ip=127.0.0.1", "server-port=25575", "online-mode=false", "enforce-secure-profile=false",
            "max-players=1", "view-distance=2", "simulation-distance=2", "level-seed=424242", "difficulty=peaceful",
            "level-type=minecraft:flat", "spawn-protection=0", "max-tick-time=180000", "enable-rcon=false",
            'generator-settings={"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:dirt","height":2},{"block":"minecraft:grass_block","height":1}],"biome":"minecraft:plains"}',
            "motd=Disposable Unyielding Dex production verification",
        ]) + "\n")
        # Reject an unrelated listener rather than joining a pre-existing server.
        with socket.socket() as port:
            port.bind(("127.0.0.1", 25575))
        report["cold_cache_before_launch"] = {"path": "run-production-client/cache/unyieldingdex", "existed": False}
        atomic_json(OUT / "runtime.json", report)
        sample("before_client")
        command = ["java", "-Xms512M", "-Xmx10G"] + properties("client", args.profile) + [
            "-Dunyieldingdex.productionProbe.connect=127.0.0.1:25575",
        ] + launch["client"]["jvm_arguments"] + [launch["client"]["main_class"]] + launch["client"]["game_arguments"]
        if any("forgeclientdev" in argument or argument.startswith("-Dproduction=") for argument in command):
            raise RuntimeError("Forbidden development launcher argument")
        client = start(command, CLIENT, "client")
        early_client_pid = client.pid
        capture = None if args.profile in {"warm-cache-restart", "compact-search-filter", "compact-progress-filter"} else start([sys.executable, str(ROOT / "scripts/capture-production-window.py"), "--pid", str(client.pid),
            "--output-dir", str(ROOT / "build/production-evidence/early"), "--index", str(OUT / "early-captures.json"),
            "--stop-file", str(capture_stop), "--max-seconds", "720", "--interval", "5", "--max-captures", "24"],
            ROOT, "capture-helper")
        ready = wait_until(lambda: load(EVIDENCE / "production-client-cold-ready.json") or report_final(),
                           720, "cold_client_title", [("client", client)])
        if ready.get("status") != "ready":
            raise RuntimeError("Client probe finalized before a verified title milestone: " + ready.get("status", "unknown"))
        report["cold_title"] = "passed"
        report["cold_title_elapsed_seconds"] = round(time.monotonic() - STARTED, 3)
        capture_stop.write_text("cold title milestone observed\n")
        if capture is not None and capture.poll() is None:
            try:
                capture.wait(timeout=10)
            except subprocess.TimeoutExpired:
                stop(capture, "early_capture")
        observe_early_captures(report, capture, client.pid)
        atomic_json(OUT / "runtime.json", report)
        focus_once(client, "production-client-cold-ready.json", "production-client-cold-focus.json",
                   "cold-title", report)
        available = sample("client_title_before_server")["host_kib"]
        combined = available.get("MemAvailable", 0) + available.get("SwapFree", 0)
        report["server_start_capacity_gate"] = {"available_plus_swap_kib": combined, "required_kib": 3584 * 1024}
        if combined < 3584 * 1024:
            report["matching_remote_join"] = "incomplete_capacity_gate"
            raise RuntimeError("Matching derived server not started: client-title host headroom below3.5GiB including free swap")
        command = ["java", "-Xms512M", "-Xmx3G"] + properties("server", args.profile) + ["@" + launch["server"]["argument_file"], "nogui"]
        server = start(command, SERVER, "server", stdin=True)
        report["matching_remote_join"] = "server_starting"
        atomic_json(OUT / "runtime.json", report)
        def server_ready():
            result = load(EVIDENCE / "production-server.json")
            return result if result and result.get("status") in ("passed", "failed", "incomplete") else None
        server_report = wait_until(server_ready, 420, "matching_server_start", [("client", client), ("server", server)])
        if server_report.get("status") != "passed":
            raise RuntimeError("Matching derived server did not pass packaged startup")
        final = complete_client_flow(client, server, report, args.profile)
        if args.profile == "warm-cache-restart":
            client = restart_client(client, server, report, launch, args.profile)

    except Exception as failure:
        report["status"] = "incomplete"
        report["errors"].append(type(failure).__name__ + ": " + str(failure))
        print("Production runtime incomplete:", report["errors"][-1], flush=True)
        if EVIDENCE.is_dir():
            atomic_json(EVIDENCE / "production-launcher-stop.json", {"status": "incomplete", "reason": report["errors"][-1]})
            if client is not None and client.poll() is None:
                # Give the real render loop time to save its current incomplete
                # frame; never manufacture a screenshot after game failure.
                end = time.monotonic() + 12
                while time.monotonic() < end and report_final() is None and client.poll() is None:
                    time.sleep(.25)
    finally:
        if OUT.is_dir() and os.environ.get("GITHUB_ACTIONS") == "true":
            capture_stop.write_text("runtime finished\n")
            if capture is not None and capture.poll() is None:
                try:
                    capture.wait(timeout=2)
                except subprocess.TimeoutExpired:
                    pass
            stop(capture, "early_capture")
            stop(client, "client")
            stop(server, "server", graceful=True)
            for output in PROCESS_LOGS:
                output.close()
            observe_early_captures(report, capture, early_client_pid)
            if (report["status"] == "passed" and args.profile not in {"warm-cache-restart", "compact-search-filter", "compact-progress-filter"}
                    and not report["visual_coverage"]["early_original_window_captures"]["original_capture_present"]):
                report["status"] = "incomplete"
                report["errors"].append("Client functional probe passed, but no verified original early-window PNG was captured")
            record_provider_logs(report)
            report["elapsed_seconds"] = round(time.monotonic() - STARTED, 3)
            report["cleanup"] = CLEANUP
            sample("after_cleanup")
            atomic_json(OUT / "runtime.json", report)
    print("UNYIELDING_PRODUCTION_RUNTIME " + report["status"], flush=True)
    return 0 if report["status"] == "passed" else 1


if __name__ == "__main__":
    raise SystemExit(main())
