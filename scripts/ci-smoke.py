"""Run the disposable verification runtime only in authorized GitHub Actions.

No user instance, world, account, credentials or personal pack assets are used.
"""
import json
import hashlib
import os
import pathlib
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
        "requested_heap_mib": {"client": 8192, "server": 3072, "each_concurrent_gradle_daemon": 512},
        "effective_heap_evidence": "Runtime.maxMemory values in each client/server JSON; requested ceilings are not assumed to be actual allocations.",
        "sample_interval_seconds": 5, "maximum_samples": 400, "samples": resource_samples,
        "suite_cap_seconds": 1560, "client_process_cap_seconds": 900,
        "overall_cap_seconds_since_verification_start": 1800,
        "privacy": "No process arguments, environment values, heap dumps or player data collected.",
    }
    (out / "fullpack-resource-budget.json").write_text(json.dumps(document, indent=2) + "\n")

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

def stop(process):
    if process is None or process.poll() is not None:
        return
    os.killpg(process.pid, signal.SIGTERM)
    try:
        process.wait(timeout=15)
    except subprocess.TimeoutExpired:
        os.killpg(process.pid, signal.SIGKILL)
        process.wait(timeout=10)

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
        phases = ["fullpack-cold", "fullpack-warm"] if fullpack else ["cold", "warm", "coexistence"]
        for phase in phases:
            if phase == "coexistence":
                coexistence_inputs()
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
                    stop(client)
                    raise RuntimeError(f"Client {phase} timed out; see CI client log")
                if not destination.exists():
                    raise RuntimeError(f"Client {phase} exited {code} without a verification report")
                report(destination)
                if code:
                    raise RuntimeError(f"Client {phase} did not exit cleanly: {code}")
                client = None
                sample_resources(phase + "_complete", force=True)
finally:
    stop(client)
    stop(server)
    sample_resources("after_cleanup", force=True)
