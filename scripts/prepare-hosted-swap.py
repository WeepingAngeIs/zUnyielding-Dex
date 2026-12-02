#!/usr/bin/env python3
"""Add one bounded swap file on the disposable standard GitHub-hosted runner.

This is CI resource preparation, not a game test. Existing swap, JVM heaps,
runtime guards and system configuration are unchanged. The private swap file
is outside the checkout/evidence tree and expires with the hosted VM.
"""
from __future__ import annotations

import json
import os
from pathlib import Path
import re
import shutil
import signal
import stat
import subprocess
import tempfile
import time

ROOT = Path(__file__).resolve().parents[1]
REPORT = ROOT / "build/production/hosted-swap.json"
GIB = 1024 ** 3
EXTRA_BYTES = 4 * GIB
DISK_RESERVE_BYTES = 4 * GIB
MAX_SECONDS = 120


def atomic_report(report):
    REPORT.parent.mkdir(parents=True, exist_ok=True)
    temporary = REPORT.with_suffix(".json.tmp")
    temporary.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    temporary.replace(REPORT)


def hosted_guard():
    expected = {"GITHUB_ACTIONS": "true", "RUNNER_ENVIRONMENT": "github-hosted",
                "RUNNER_OS": "Linux", "RUNNER_ARCH": "X64",
                "GITHUB_REF": "refs/heads/work/unyielding-dex-0.1.0"}
    if any(os.environ.get(key) != value for key, value in expected.items()):
        raise RuntimeError("Swap preparation is restricted to the authorized branch on a disposable GitHub-hosted Linux x64 runner")
    if os.environ.get("GITHUB_REPOSITORY", "").casefold() != "WeepingAngeIs/zUnyielding-Dex".casefold():
        raise RuntimeError("Swap preparation requires the authorized repository")
    if Path(os.environ.get("GITHUB_WORKSPACE", "")).resolve() != ROOT:
        raise RuntimeError("Swap preparation root must equal the checked-out GitHub workspace")
    image = dict(line.split("=", 1) for line in Path("/etc/os-release").read_text().splitlines() if "=" in line)
    if image.get("ID", "").strip('"') != "ubuntu" or image.get("VERSION_ID", "").strip('"') != "24.04":
        raise RuntimeError("Swap preparation requires the existing Ubuntu 24.04 runner image")
    raw = os.environ.get("RUNNER_TEMP", "")
    if not raw or not Path(raw).is_absolute():
        raise RuntimeError("A real hosted RUNNER_TEMP directory is required")
    temporary = Path(raw).resolve(strict=True)
    if not temporary.is_dir() or temporary == ROOT or temporary.is_relative_to(ROOT) or ROOT.is_relative_to(temporary):
        raise RuntimeError("Swap must live in the runner temporary directory outside the checkout")
    return temporary


def swaps():
    records = []
    for line in Path("/proc/swaps").read_text().splitlines()[1:]:
        name, kind, size, used, priority = line.split()
        name = re.sub(r"\\([0-7]{3})", lambda match: chr(int(match.group(1), 8)), name)
        records.append({"path": name, "type": kind, "size_kib": int(size),
                        "used_kib": int(used), "priority": int(priority)})
    return records


def snapshot(directory, added_path=None):
    memory = {}
    for line in Path("/proc/meminfo").read_text().splitlines():
        key, value = line.split(":", 1)
        if key in {"MemTotal", "MemAvailable", "SwapTotal", "SwapFree"}:
            memory[key] = int(value.split()[0])
    disk = shutil.disk_usage(directory)
    entries = []
    for entry in swaps():
        entries.append({key: value for key, value in entry.items() if key != "path"}
                       | {"added_by_this_step": added_path is not None and entry["path"] == str(added_path)})
    return {"host_kib": memory, "disk_bytes": {"total": disk.total, "used": disk.used, "free": disk.free},
            "active_swap_entries": entries}


def utility(report, name, command, deadline, seconds, output=None):
    remaining = deadline - time.monotonic()
    if remaining <= 1:
        raise RuntimeError("Bounded swap-preparation deadline reached before " + name)
    started = time.monotonic()
    process = subprocess.Popen(command, stdin=subprocess.DEVNULL,
                               stdout=output if output is not None else subprocess.DEVNULL,
                               stderr=subprocess.PIPE, text=True, start_new_session=True,
                               env={"PATH": os.defpath, "LANG": "C", "LC_ALL": "C"})
    timed_out = False
    try:
        _, error = process.communicate(timeout=min(seconds, remaining))
    except subprocess.TimeoutExpired:
        timed_out = True
        try:
            os.killpg(process.pid, signal.SIGTERM)
        except ProcessLookupError:
            pass
        try:
            _, error = process.communicate(timeout=3)
        except subprocess.TimeoutExpired:
            try:
                os.killpg(process.pid, signal.SIGKILL)
            except ProcessLookupError:
                pass
            _, error = process.communicate(timeout=3)
    result = {"operation": name, "exit_code": process.returncode, "timed_out": timed_out,
              "elapsed_seconds": round(time.monotonic() - started, 3)}
    if error:
        result["stderr"] = error[:2048]
    report["operations"].append(result)
    atomic_report(report)
    if timed_out or process.returncode:
        raise RuntimeError("Existing utility failed during " + name + "; see its recorded result")


def main():
    # No directory creation or privileged operation precedes these guards.
    runner_temp = hosted_guard()
    started = time.monotonic()
    deadline = started + MAX_SECONDS
    clock = ROOT / ".ci-verification-start"
    if not clock.is_file():
        raise RuntimeError("The existing production job clock is required")
    remaining_job = 2520 - (time.time() - float(clock.read_text().strip()))
    deadline = min(deadline, started + max(0, remaining_job))
    if REPORT.exists() or REPORT.is_symlink():
        raise RuntimeError("Swap evidence must be fresh; do not allocate a second file or overwrite the first report")
    report = {"schema": 1, "status": "running", "run_id": os.environ.get("GITHUB_RUN_ID"),
              "tested_commit": os.environ.get("GITHUB_SHA"), "headless": True, "screenshot": None,
              "scope": "Additional swap for the disposable standard free GitHub-hosted production-verification VM; not game/runtime success or Anya hardware performance",
              "extra_swap_bytes": EXTRA_BYTES, "minimum_remaining_disk_bytes": DISK_RESERVE_BYTES,
              "time_budget_seconds": MAX_SECONDS, "job_evidence_reserve_seconds": 180,
              "unchanged": ["Existing swap entries", "10GiB client and 3GiB server heap ceilings",
                            "Runtime time/memory guards", "Exact packaged Dex JAR and baseline pack inputs",
                            "Runner class", "System sysctl and fstab settings"],
              "lifecycle": "Owned0600 file in a new0700 RUNNER_TEMP directory outside checkout/artifacts; enabled swap is retained until this disposable VM is destroyed",
              "privacy": "Only numeric resource observations and utility outcomes; no swapfile contents, process memory, credentials or existing swap filenames are collected",
              "operations": [], "errors": []}
    swap_file = None
    private_directory = None
    active = False
    before_entries = []
    try:
        report["before"] = snapshot(runner_temp)
        before_entries = swaps()
        atomic_report(report)
        if deadline - time.monotonic() < 30:
            raise RuntimeError("Insufficient remaining job time for bounded swap preparation")
        if report["before"]["disk_bytes"]["free"] < EXTRA_BYTES + DISK_RESERVE_BYTES:
            raise RuntimeError("Insufficient free disk: require8GiB before adding4GiB swap and retaining4GiB")
        utilities = {}
        for name in ("sudo", "dd", "mkswap", "swapon"):
            path = shutil.which(name)
            if path is None:
                raise RuntimeError("Required existing utility unavailable: " + name + "; no package installation attempted")
            utilities[name] = path
        report["utilities"] = utilities
        utility(report, "noninteractive_sudo_available", [utilities["sudo"], "-n", "-v"], deadline, 5)
        private_directory = Path(tempfile.mkdtemp(prefix="unyieldingdex-swap-", dir=runner_temp))
        private_directory.chmod(0o700)
        swap_file = private_directory / "production.swap"
        descriptor = os.open(swap_file, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW, 0o600)
        with os.fdopen(descriptor, "wb") as outgoing:
            # util-linux documents zero-filling as the portable alternative to
            # sparse/preallocated swap files. No shell, truncate or package tool.
            utility(report, "zero_fill_fixed4GiB", [utilities["dd"], "if=/dev/zero", "bs=1M", "count=4096",
                    "conv=fsync", "status=none"], deadline, 90, outgoing)
        info = swap_file.lstat()
        if not stat.S_ISREG(info.st_mode) or info.st_nlink != 1 or stat.S_IMODE(info.st_mode) != 0o600 or info.st_size != EXTRA_BYTES:
            raise RuntimeError("Owned swap file does not match the fixed size/type/permissions")
        report["allocated_file"] = {"bytes": info.st_size, "allocated_bytes": info.st_blocks * 512,
                                    "mode": "0600", "directory_mode": "0700", "outside_evidence": True}
        if shutil.disk_usage(runner_temp).free < DISK_RESERVE_BYTES:
            raise RuntimeError("Post-allocation free disk fell below the4GiB reserve")
        utility(report, "initialize_owned_swap", [utilities["sudo"], "-n", "--", utilities["mkswap"],
                "--label", "unyieldingdex-ci", str(swap_file)], deadline, 10)
        utility(report, "enable_owned_swap", [utilities["sudo"], "-n", "--", utilities["swapon"], str(swap_file)],
                deadline, 10)
        after_entries = swaps()
        added = [entry for entry in after_entries if entry["path"] == str(swap_file)]
        active = bool(added)
        page_kib = os.sysconf("SC_PAGE_SIZE") // 1024
        expected_kib = EXTRA_BYTES // 1024 - page_kib
        if len(added) != 1 or added[0]["size_kib"] != expected_kib:
            raise RuntimeError("Kernel did not expose the expected fixed4GiB swap area minus its header page")
        current = {entry["path"]: entry for entry in after_entries}
        if any(entry["path"] not in current or any(current[entry["path"]][key] != entry[key]
               for key in ("type", "size_kib", "priority")) for entry in before_entries):
            raise RuntimeError("An existing swap entry changed during preparation")
        report["after"] = snapshot(runner_temp, swap_file)
        observed_increase = report["after"]["host_kib"]["SwapTotal"] - report["before"]["host_kib"]["SwapTotal"]
        if observed_increase != expected_kib:
            raise RuntimeError("Host SwapTotal increase does not match the new active swap area")
        report["observed_added_swap_kib"] = expected_kib
        report["existing_swap_preserved"] = True
        report["status"] = "ready"
    except Exception as failure:
        report["status"] = "incomplete"
        report["errors"].append(type(failure).__name__ + ": " + str(failure))
    finally:
        # Never swap off an active file under memory pressure. An inactive partial
        # allocation is safe to delete; an active one belongs to this ephemeral VM.
        if swap_file is not None:
            try:
                active = any(entry["path"] == str(swap_file) for entry in swaps())
            except (OSError, ValueError):
                # Unknown activation state is not permission to unlink a swapfile.
                active = True
            report["added_swap_active_at_exit"] = active
            if not active:
                swap_file.unlink(missing_ok=True)
                if private_directory is not None:
                    private_directory.rmdir()
                report["inactive_partial_allocation_removed"] = True
        report["final_observation"] = snapshot(runner_temp, swap_file)
        report["elapsed_seconds"] = round(time.monotonic() - started, 3)
        atomic_report(report)
    print("UNYIELDING_HOSTED_SWAP " + report["status"], flush=True)
    return 0 if report["status"] == "ready" else 1


if __name__ == "__main__":
    raise SystemExit(main())
