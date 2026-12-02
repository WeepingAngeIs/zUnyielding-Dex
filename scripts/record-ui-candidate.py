"""Record the hosted UI-only candidate without repeating runtime/cache tests."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import zipfile

root = Path(__file__).resolve().parents[1]
if (os.environ.get("GITHUB_ACTIONS") != "true"
        or os.environ.get("RUNNER_ENVIRONMENT") != "github-hosted"
        or os.environ.get("GITHUB_REPOSITORY") != "WeepingAngeIs/zUnyielding-Dex"
        or os.environ.get("GITHUB_REF") != "refs/heads/work/unyielding-dex-0.1.0"
        or Path(os.environ.get("GITHUB_WORKSPACE", "")).resolve() != root):
    raise SystemExit("Only the authorized isolated hosted branch may package the candidate")
baseline = root / "build/original-dex/unyielding-dex-0.1.0-test.2.jar"
candidate = root / "build/libs/unyielding-dex-0.1.0-test.3.jar"
original_sha = "c81115a98003e2ac7b29468e9bc61d3de57500bb56d440f7fb3a50aefb509c7f"
if baseline.stat().st_size != 134172 or hashlib.sha256(baseline.read_bytes()).hexdigest() != original_sha:
    raise SystemExit("Original artifact identity differs")
changed, unchanged = [], []
with zipfile.ZipFile(baseline) as old, zipfile.ZipFile(candidate) as new:
    for name in sorted(set(old.namelist()) | set(new.namelist())):
        before = old.read(name) if name in old.namelist() else None
        after = new.read(name) if name in new.namelist() else None
        if before == after:
            unchanged.append(name)
            continue
        if not (name.startswith("dev/anya/unyieldingdex/client/DexScreen") and name.endswith(".class")
                or name == "META-INF/neoforge.mods.toml"):
            raise SystemExit("Unexpected non-UI binary change: " + name)
        changed.append({"entry": name,
                        "before_sha256": hashlib.sha256(before).hexdigest() if before is not None else None,
                        "after_sha256": hashlib.sha256(after).hexdigest() if after is not None else None})
    if not changed or b'0.1.0-test.3' not in new.read("META-INF/neoforge.mods.toml"):
        raise SystemExit("Expected UI candidate/version change is absent")
digest = hashlib.sha256(candidate.read_bytes()).hexdigest()
report = {"schema": 1, "status": "packaged", "filename": candidate.name,
          "bytes": candidate.stat().st_size, "sha256": digest,
          "commit": os.environ["GITHUB_SHA"], "run_id": os.environ["GITHUB_RUN_ID"],
          "original_sha256": original_sha, "changed_entries": changed,
          "unchanged_entries": unchanged,
          "scope": "Hosted compilation and archive comparison only. No screenshot or runtime pass is claimed here; exact packaged candidate requires the focused rendered mouse/scroll run."}
delivery = root / "build/delivery"
delivery.mkdir(parents=True, exist_ok=False)
shutil.copyfile(candidate, delivery / candidate.name)
(delivery / "SHA256SUMS.txt").write_text(digest + "  " + candidate.name + "\n")
(delivery / "COMMIT.txt").write_text(os.environ["GITHUB_SHA"] + "\n")
(delivery / "JAR_CHANGE_REPORT.json").write_text(json.dumps(report, indent=2) + "\n")
print(json.dumps({key: report[key] for key in ("filename", "bytes", "sha256", "changed_entries")}))
