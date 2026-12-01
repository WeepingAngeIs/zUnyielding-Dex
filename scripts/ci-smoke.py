"""Run the disposable verification runtime only in authorized GitHub Actions.

No user instance, world, account, credentials or personal pack assets are used.
"""
import json
import hashlib
import os
import pathlib
import shutil
import fcntl
import signal
import subprocess
import sys
import time
import urllib.request

if os.environ.get("GITHUB_ACTIONS") != "true":
    raise SystemExit("This verification script runs in GitHub Actions only.")
root = pathlib.Path.cwd()
fullpack = "--fullpack" in sys.argv
suite_deadline = time.monotonic() + (1560 if fullpack else 900)
budget_start = root / ".ci-verification-start"
if budget_start.exists():
    remaining = 30 * 60 - (time.time() - float(budget_start.read_text().strip()))
    suite_deadline = min(suite_deadline, time.monotonic() + max(0, remaining))
out = root / "build/smoke"
out.mkdir(parents=True, exist_ok=True)
resource_started = time.monotonic()
resource_samples = []
last_resource_sample = 0.0
cleanup_records = []
runtime_topology = {
    "mode": "Sequential dedicated bootstrap, then real client/integrated-server cold and warm JVMs",
    "world_folder": "unyielding-dex-ci",
    "scope": "Integrated data serialization, UI and cache coverage; not broader remote-handshake parity. Baseline dedicated-network evidence remains separate.",
}

def sample_resources(phase, force=False):
    """Bounded numeric diagnostics only; never collect argv, env, heaps or saves."""
    global last_resource_sample
    now = time.monotonic()
    if not fullpack or (not force and now - last_resource_sample < 5):
        return
    last_resource_sample = now
    sample = {"phase": phase, "elapsed_seconds": round(now - resource_started, 3)}
    try:
        wanted = {"MemTotal", "MemAvailable", "SwapTotal", "SwapFree"}
        sample["host_kib"] = {key.rstrip(":"): int(value.split()[0])
            for line in pathlib.Path("/proc/meminfo").read_text().splitlines()
            for key, value in [line.split(":", 1)] if key in wanted}
        java_rss = []
        for status in pathlib.Path("/proc").glob("[0-9]*/status"):
            try:
                fields = dict(line.split(":", 1) for line in status.read_text().splitlines() if ":" in line)
                if fields.get("Name", "").strip() == "java":
                    java_rss.append(int(fields.get("VmRSS", "0 kB").split()[0]))
            except (OSError, ValueError):
                continue
        sample["java_process_count"] = len(java_rss)
        sample["java_rss_sum_kib"] = sum(java_rss)
        sample["java_rss_descending_kib"] = sorted(java_rss, reverse=True)
        cgroup = {}
        for name in ("memory.current", "memory.max", "memory.swap.current", "memory.swap.max"):
            path = pathlib.Path("/sys/fs/cgroup") / name
            if path.is_file():
                value = path.read_text().strip()
                cgroup[name] = int(value) if value.isdecimal() else "max" if value == "max" else "unknown"
        sample["cgroup_bytes"] = cgroup
    except (OSError, ValueError) as failure:
        sample["unavailable"] = type(failure).__name__
    if len(resource_samples) < 400:
        resource_samples.append(sample)
    document = {
        "scope": "Numeric resource samples from this disposable standard GitHub-hosted runner, not a user machine or isolated Dex allocation profile.",
        "requested_heap_mib": {"client_with_integrated_server": 10240, "earlier_dedicated_bootstrap": 3072, "one_gradle_daemon_at_a_time": 512},
        "topology": runtime_topology, "cleanup": cleanup_records,
        "effective_heap_evidence": "Runtime.maxMemory values in each client/server JSON; requested ceilings are not assumed to be actual allocations.",
        "sample_interval_seconds": 5, "maximum_samples": 400, "samples": resource_samples,
        "suite_cap_seconds": 1560, "client_process_cap_seconds": 900,
        "overall_cap_seconds_since_verification_start": 1800,
        "privacy": "No process arguments, environment values, heap dumps or player data collected.",
    }
    target = out / "fullpack-resource-budget.json"
    temporary = target.with_suffix(".tmp")
    try:
        temporary.write_text(json.dumps(document, indent=2) + "\n")
        temporary.replace(target)
    except OSError as failure:
        print("Numeric resource snapshot unavailable: " + type(failure).__name__, flush=True)

sample_resources("before_server", force=True)
server_dir = root / ("run-fullpack-server" if fullpack else "run-smoke-server")
client_dir = root / ("run-fullpack-client" if fullpack else "run-smoke-client")
server_dir.mkdir(exist_ok=True)
client_dir.mkdir(exist_ok=True)
(server_dir / "eula.txt").write_text("eula=true\n")
(server_dir / "server.properties").write_text("\n".join([
    "server-ip=127.0.0.1", "server-port=25565", "online-mode=false",
    "enforce-secure-profile=false", "max-players=2", "view-distance=2",
    "simulation-distance=2", "level-seed=424242", "difficulty=peaceful",
    "level-type=minecraft:flat", "spawn-protection=0", "max-tick-time=180000",
    'generator-settings={"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:dirt","height":2},{"block":"minecraft:grass_block","height":1}],"biome":"minecraft:plains"}',
    "motd=Disposable Unyielding Dex CI fixture", "enable-rcon=false",
]) + "\n")
(client_dir / "options.txt").write_text("\n".join([
    "version:3955", "guiScale:2", "renderDistance:2", "simulationDistance:5",
    "maxFps:60", "enableVsync:false", "graphicsMode:1", "narrator:0",
    "soundCategory_master:0.0", "onboardAccessibility:false", "lang:en_us",
    "tutorialStep:none", "joinedFirstServer:true", "hideBundleTutorial:true", "skipMultiplayerWarning:true",
]) + "\n")
if fullpack:
    provenance = json.loads((root / "build/fullpack-provenance.json").read_text())
    if not provenance.get("runtime_ready"):
        raise RuntimeError("Derived-pack preparation did not establish a complete runtime fixture")
    with (client_dir / "options.txt").open("a") as options:
        options.write("resourcePacks:" + json.dumps(provenance.get("resource_pack_order", ["vanilla", "mod_resources"])) + "\n")

def group_exists(group):
    try:
        os.killpg(group, 0)
        return True
    except ProcessLookupError:
        return False

def stop(process, label="fixture"):
    """Clean the owned process group even when its Gradle wrapper already exited."""
    if process is None:
        return True
    record = {"label": label, "process_group": process.pid}
    try:
        if group_exists(process.pid):
            try:
                os.killpg(process.pid, signal.SIGTERM)
            except ProcessLookupError:
                pass
            deadline = time.monotonic() + 15
            while group_exists(process.pid) and time.monotonic() < deadline:
                process.poll()
                time.sleep(.2)
            if group_exists(process.pid):
                try:
                    os.killpg(process.pid, signal.SIGKILL)
                    record["escalated_to_sigkill"] = True
                except ProcessLookupError:
                    pass
        try:
            record["wrapper_exit_code"] = process.wait(timeout=10)
        except subprocess.TimeoutExpired:
            record["wrapper_wait_timed_out"] = True
        deadline = time.monotonic() + 3
        while group_exists(process.pid) and time.monotonic() < deadline:
            time.sleep(.2)
        record["group_gone"] = not group_exists(process.pid)
    except OSError as failure:
        record["cleanup_error"] = type(failure).__name__
        record["group_gone"] = False
    cleanup_records.append(record)
    return record["group_gone"]

def prepare_integrated_world():
    source = server_dir / "world"
    destination = client_dir / "saves/unyielding-dex-ci"
    if not (source / "level.dat").is_file() or destination.exists():
        raise RuntimeError("Expected one newly saved disposable bootstrap world and a fresh destination")
    if any(path.is_symlink() for path in source.rglob("*")):
        raise RuntimeError("Refusing a symlink in the disposable world copy")
    # Java FileChannel's session lock and POSIX lockf use record locks. Keep the
    # closed source locked while copying; never copy its lock into the client.
    with (source / "session.lock").open("r+b") as lock:
        fcntl.lockf(lock.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
        shutil.copytree(source, destination, ignore=shutil.ignore_patterns("session.lock"))
    runtime_topology.update({"dedicated_bootstrap_terminated_before_client": True,
        "source_session_lock_acquired": True, "disposable_world_copied": True,
        "world_data_uploaded": False})
    sample_resources("integrated_world_prepared", force=True)

def report(path):
    data = json.loads(path.read_text())
    summary = {key: value for key, value in data.items() if key != "frame_intervals_by_stage"}
    print(json.dumps(summary, indent=2), flush=True)
    if not data.get("passed"):
        raise RuntimeError(f"Smoke verification failed: {path}")
    return data

def coexistence_inputs():
    destination = root / "build/coexistence-mods"
    destination.mkdir(parents=True, exist_ok=True)
    entries = [
        ("cobbledex-rei-emi-jei-1458447", "9773612", "14e2c8ad4ad6b4e27110cbf1300a4fefd782b923df02ca5ef81e7ffd67867a1b"),
        ("cobbledex-optimizer-1836826", "9863608", "ba716e12061cb1b061e559603c16586ddad7288a54a6c65244ae751170c4f670"),
        ("emi-580555", "8081408", "b68691f94f0727fc517cac2ab55bd6658d1179cc8cc715fe610b60c37469bc4c"),
    ]
    results = []
    for name, version, expected in entries:
        url = f"https://cursemaven.com/curse/maven/{name}/{version}/{name}-{version}.jar"
        with urllib.request.urlopen(url, timeout=90) as response:
            data = response.read(32 * 1024 * 1024)
        actual = hashlib.sha256(data).hexdigest()
        if actual != expected:
            raise RuntimeError(f"Public coexistence dependency hash mismatch: {name}")
        (destination / f"{name}-{version}.jar").write_bytes(data)
        results.append({"coordinate": f"curse.maven:{name}:{version}", "sha256": actual, "bytes": len(data), "source": url})
    (out / "coexistence-inputs.json").write_text(json.dumps({"scope": "Targeted optional client compatibility, not full Unyielding pack", "dependencies": results}, indent=2))

server = client = None
try:
    with (out / ("fullpack-server-process.log" if fullpack else "server-process.log")).open("w") as log:
        gradle_heap = "-Dorg.gradle.jvmargs=-Xmx512m" if fullpack else "-Dorg.gradle.jvmargs=-Xmx1G"
        gradle_bounds = ["--max-workers=1", "--no-parallel"] if fullpack else []
        server_args = ["./gradlew", "--no-daemon", gradle_heap, *gradle_bounds]
        if fullpack:
            server_args.append("-Psmoke_phase=fullpack-server")
        server = subprocess.Popen([*server_args, "runSmokeServer"], stdout=log, stderr=subprocess.STDOUT, start_new_session=True)
        ready = server_dir / "smoke-server.json"
        deadline = min(suite_deadline, time.monotonic() + (360 if fullpack else 300))
        while not ready.exists():
            sample_resources("server_startup")
            if server.poll() is not None or time.monotonic() > deadline:
                raise RuntimeError("Disposable server did not become ready; see server-process.log")
            time.sleep(1)
        report(ready)
        sample_resources("server_ready", force=True)
        if fullpack:
            # SmokeMod requests native server shutdown after the bootstrap checks.
            # Require its clean exit and a drained process group before any copy.
            shutdown_deadline = min(suite_deadline, time.monotonic() + 90)
            while server.poll() is None and time.monotonic() < shutdown_deadline:
                sample_resources("dedicated_bootstrap_shutdown")
                time.sleep(1)
            bootstrap_code = server.poll()
            gone = stop(server, "dedicated_bootstrap_before_client")
            if bootstrap_code != 0 or not gone:
                raise RuntimeError("Dedicated bootstrap did not exit cleanly with its process group drained")
            server = None
            prepare_integrated_world()
        phases = ["fullpack-cold", "fullpack-warm"] if fullpack else ["cold", "warm", "coexistence"]
        for phase in phases:
            if phase == "coexistence":
                coexistence_inputs()
            if fullpack and list(client_dir.glob(f"smoke-progress-seed-{phase}-*.json")):
                raise RuntimeError(f"Refusing stale seed evidence for {phase}")
            destination = client_dir / f"smoke-client-{phase}.json"
            with (out / f"client-{phase}-process.log").open("w") as client_log:
                client = subprocess.Popen(["./gradlew", "--no-daemon", gradle_heap, *gradle_bounds, f"-Psmoke_phase={phase}", "runSmokeClient"], stdout=client_log, stderr=subprocess.STDOUT, start_new_session=True)
                try:
                    client_deadline = min(suite_deadline, time.monotonic() + (900 if fullpack else 360))
                    while client.poll() is None:
                        sample_resources(phase)
                        if time.monotonic() >= client_deadline:
                            raise subprocess.TimeoutExpired("runSmokeClient", 900 if fullpack else 360)
                        time.sleep(1)
                    code = client.returncode
                except subprocess.TimeoutExpired:
                    stop(client, phase + "_timeout")
                    raise RuntimeError(f"Client {phase} timed out; see CI client log")
                if not destination.exists():
                    raise RuntimeError(f"Client {phase} exited {code} without a verification report")
                report(destination)
                if fullpack:
                    report(client_dir / f"smoke-integrated-server-{phase}.json")
                    seeds = sorted(client_dir.glob(f"smoke-progress-seed-{phase}-*.json"))
                    if not seeds:
                        raise RuntimeError(f"No current-phase native seed/connection evidence for {phase}")
                    for seed in seeds:
                        native = report(seed)
                        if native.get("phase") != phase or native.get("memory_connection") is not True or native.get("logical_server_is_dedicated") is not False:
                            raise RuntimeError(f"Native seed did not verify the actual integrated connection for {phase}")
                if code:
                    raise RuntimeError(f"Client {phase} did not exit cleanly: {code}")
                if fullpack and not stop(client, phase + "_completed"):
                    raise RuntimeError(f"Client {phase} left a surviving process group")
                client = None
                sample_resources(phase + "_complete", force=True)
finally:
    try:
        stop(client, "final_client_cleanup")
    finally:
        try:
            stop(server, "final_server_cleanup")
        finally:
            sample_resources("after_cleanup", force=True)
