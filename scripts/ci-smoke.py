"""Run the disposable verification runtime only in authorized GitHub Actions.

No user instance, world, account, credentials or personal pack assets are used.
"""
import json
import os
import pathlib
import signal
import subprocess
import time

if os.environ.get("GITHUB_ACTIONS") != "true":
    raise SystemExit("This verification script runs in GitHub Actions only.")
root = pathlib.Path.cwd()
out = root / "build/smoke"
out.mkdir(parents=True, exist_ok=True)
server_dir = root / "run-smoke-server"
client_dir = root / "run-smoke-client"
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
]) + "\n")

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

server = client = None
try:
    with (out / "server-process.log").open("w") as log:
        server = subprocess.Popen(["./gradlew", "--no-daemon", "runSmokeServer"], stdout=log, stderr=subprocess.STDOUT, start_new_session=True)
        ready = server_dir / "smoke-server.json"
        deadline = time.monotonic() + 300
        while not ready.exists():
            if server.poll() is not None or time.monotonic() > deadline:
                raise RuntimeError("Disposable server did not become ready; see server-process.log")
            time.sleep(1)
        report(ready)
        for phase in ["cold", "warm"]:
            destination = client_dir / f"smoke-client-{phase}.json"
            with (out / f"client-{phase}-process.log").open("w") as client_log:
                client = subprocess.Popen(["./gradlew", "--no-daemon", f"-Psmoke_phase={phase}", "runSmokeClient"], stdout=client_log, stderr=subprocess.STDOUT, start_new_session=True)
                try:
                    code = client.wait(timeout=360)
                except subprocess.TimeoutExpired:
                    stop(client)
                    raise RuntimeError(f"Client {phase} timed out; see CI client log")
                if not destination.exists():
                    raise RuntimeError(f"Client {phase} exited {code} without a verification report")
                report(destination)
                if code:
                    raise RuntimeError(f"Client {phase} did not exit cleanly: {code}")
                client = None
finally:
    stop(client)
    stop(server)
