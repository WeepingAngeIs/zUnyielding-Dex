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
PRODUCTION_ATTEMPTS = (
    {"run": ATTEMPT_RUN, "commit": ATTEMPT_COMMIT, "artifact_id": ATTEMPT_ARTIFACT,
     "zip_sha256": ATTEMPT_ZIP_SHA256, "metadata": ATTEMPT_METADATA,
     "current_files": 17, "current_captures": 4, "total_files": 108,
     "inherited_directories": [],
     "scope": "Failed first installed-release attempt, with four original early-window PNGs and actual preparation/runtime/error logs. Minecraft module resolution failed before the client probe, settled title, Dex, or dedicated-server join. No completed cache work was rerun.",
     "capture_scope": "Original Run18 early game-window capture before the duplicate-Minecraft-module launch failure. No settled title, later-loader probe, Dex header/controls/model, or joined-server success was reached.",
     "provider_scope": "Run18 did not reach the Java probe's provider-instance/code-origin check. Its loader logs and original early captures have their own limited startup scope; no later instance verification is inferred."},
    {"run": f"https://github.com/{REPOSITORY}/actions/runs/46811191590",
     "commit": "c4b2ecca734adb1330f4a71cbabefded8897cb02", "artifact_id": 15570819578,
     "zip_sha256": "a3103ca52345a6bf4dd98988d43b9f621728863f800667abeb4dc02256911ff6",
     "metadata": {
         "EVIDENCE.json": (176623, "f40a79fd28b89e6f052faacd5bce047f13e4ac017a27533431e1b525aae16910"),
         "README.md": (6241, "13b772a905eed1b5a4980c5806cd303278c292fdda487fd5cd7cc65791be77e5"),
     },
     "current_files": 13, "current_captures": 0, "total_files": 123,
     "inherited_directories": ["attempts/run-46810199229"],
     "scope": "Failed second installed-release attempt. The loader could not find drippy_early_window and used its dummy-provider path; window creation then failed with GLXBadFBConfig. No new screenshot exists. The client probe, settled title, Dex and dedicated-server join were not reached. The retained Run18 images remain Run18 evidence only.",
     "capture_scope": "No current original capture was produced by Run19.",
     "provider_scope": "Run19 loader logs explicitly report a missing Drippy provider; the crash stack identifies ImmediateWindowHandler$DummyProvider. No successful Drippy initialization is claimed."},
    {"run": f"https://github.com/{REPOSITORY}/actions/runs/46812604678",
     "commit": "32620bcdf5f3725e667ddf974cadeb3be61bae83", "artifact_id": 15571239426,
     "zip_sha256": "8c6bad7d912ffd76e9b190e8c60c8a703c6a8938ad5f093e83de4edba7b0d4e1",
     "metadata": {
         "EVIDENCE.json": (256517, "04aa0fe19d8df75cfb7b198ca902990da43b9f35ae13d5edff9f535e04c631f0"),
         "README.md": (15902, "e523f403e3c8196ff1901426bb12dab5cb0b22fc066a62a005bdab1490e40729"),
     },
     "current_files": 41, "current_captures": 27, "total_files": 166,
     "inherited_directories": ["attempts/run-46810199229", "attempts/run-46811191590"],
     "scope": "Incomplete third installed-release attempt. Actual production flags, eight product class origins and the exact Drippy provider instance/JAR were verified; 23 startup checks passed. Twenty-four original native-window captures, two later Drippy overlay framebuffers and the actual Xaero GuiUpdateAll stop screen with a visible FancyMenu welcome modal are retained. The cold-title deadline expired with those prompts present; no settled-title capture gate, Dex entry/header/controls/model or dedicated-server join passed.",
     "capture_classification": "historical incomplete production startup: original early/later loading and blocking Xaero/FancyMenu prompts; not a passing Dex or joined-server result",
     "capture_scope": "Original Run20 game-window/framebuffer evidence with its exact scenario and dimensions. Runtime product identity and Drippy provider origin were verified, but the attempt stopped with Xaero's update screen and FancyMenu's welcome modal present before a passing settled-title milestone, Dex or joined server.",
     "provider_scope": "Run20 read the actual drippy_early_window provider instance, exact DrippyEarlyWindowProvider class and physical early-module JAR: 133978 bytes, SHA-256 7ea6fd30ccb87a6532c66af5472e7d8dccd1d66da944081fda8050701e232870. This verified startup identity does not imply later title/Dex/join completion."},
    {"run": f"https://github.com/{REPOSITORY}/actions/runs/46816056820",
     "commit": "f19fb5c0ff71ff22ddbe9b8edfabb465ebdafc04", "artifact_id": 15573417690,
     "zip_sha256": "f8a39aff13562800d61d8f84f15a11b19b1363672c6f72421de54cc1fe1b8b91",
     "metadata": {
         "EVIDENCE.json": (367745, "14d90da0896b5a33069bb4a5e2fc1f43303e75aee75ef92f747f5a32061e076f"),
         "README.md": (19614, "ec46f5ddfdb7c297da2bbf6a5367480710f72310be49acfcd68d9c5eb5fa1e4c"),
     },
     "current_files": 50, "current_captures": 31, "total_files": 218,
     "inherited_directories": ["attempts/run-46810199229", "attempts/run-46811191590", "attempts/run-46812604678"],
     "scope": "Incomplete fourth installed-release attempt. Actual production identity/provider, native prompt continuation and the settled cold title passed, with 31 original captures. The dedicated server separately passed 15 headless checks and observed an actual TCP login plus the optional Dex reply channel. The host memory guard stopped native_remote_join; the latest client report remained connecting, with no client-world/native-progress completion, Ctrl+J Dex entry, header/control/model result. Server login is not promoted to a complete client join.",
     "capture_classification": "historical incomplete production attempt: original early/later loading, native prompt continuation and settled title; no client-world or Dex image",
     "capture_scope": "Original Run21 client-owned window/framebuffer evidence for its recorded startup, FancyMenu/Xaero prompt or settled-title scenario. Its welcome-before image catches a partial transition, not a clear full-modal/close-X view; native handler metadata records the dismissal and Run20 retains a clear full modal. The actual server TCP-login result is separate headless evidence with no screenshot. The client still lacked a completed joined-world/Dex observation when the memory guard ended the attempt.",
     "provider_scope": "Run21 retained the verified actual drippy_early_window provider and exact staged product JAR identity. The settled-title milestone passed; this does not imply that the later client-world join or Dex entry completed."},
    {"run": f"https://github.com/{REPOSITORY}/actions/runs/46818320133",
     "commit": "5357fe459b8dc683c11cfbddb9fbfaffad8a1d71", "artifact_id": 15575151499,
     "zip_sha256": "b9991ba4671bfd327bba3419a779f28202c8345f711cae9261f4fbc36e6f581c",
     "metadata": {
         "EVIDENCE.json": (497924, "1b2b7ce12d19a0e19e2c202dd6106f1572eb5283727571c21730bb6de056f862"),
         "README.md": (23468, "dfd9bed10d0c33cc3a0f390c5a7bff69d80d6426f3378b32476ec39a76fa0c09"),
     },
     "current_files": 55, "current_captures": 35, "total_files": 275,
     "inherited_directories": ["attempts/run-46810199229", "attempts/run-46811191590", "attempts/run-46812604678", "attempts/run-46816056820"],
     "scope": "Failed fifth installed-release attempt with 35 original captures. Settled title and the client's actual TCP world join passed; the dedicated server separately passed 15 headless checks. Human/Nitwit native choices were server-confirmed, but PauseScreen blocked the onboarding helper's final screen-clear completion gate. Final client native-progress/channel assertions and Ctrl+J Dex entry/header/controls/model were not reached. The additional hosted swap step was ready; that is separate headless preparation, not a passing game flow.",
     "capture_classification": "historical failed production attempt: original startup/title, actual joined-world Origins choices and blocking PauseScreen; no Dex image",
     "capture_scope": "Original Run22 game-window/framebuffer evidence with actual scenarios and dimensions. The client truly joined the TCP world and native Origins choices were confirmed. The file named production-native-origin-complete.png actually records PauseScreen; it is not proof of the helper's completed screen-clear gate. Dex entry and its final native readiness assertions remain unperformed.",
     "provider_scope": "Run22 verified the actual Drippy provider and exact packaged product under installed-release entrypoints. This startup identity and actual TCP join do not imply successful onboarding completion or Dex entry."},
    {"run": f"https://github.com/{REPOSITORY}/actions/runs/46820798124",
     "commit": "7e0ee9abe0bc81351f002711159a19c4d4e6231e", "artifact_id": 15576001856,
     "zip_sha256": "5df918e2ed06b8eda1efa2d37fd42529242bdd7971275b0a3be78bfdf82c3242",
     "metadata": {
         "EVIDENCE.json": (644301, "be197957bccdc2166cbe28b809f48f73fd7984bdc782fe7d72f059ad3a4ed9ec"),
         "README.md": (27359, "2e5251c176e69aa7a5c4af7899c52200d242b9c4d66cc4c3dfb4ab3013f3844c"),
     },
     "current_files": 67, "current_captures": 41, "total_files": 344,
     "inherited_directories": ["attempts/run-46810199229", "attempts/run-46811191590", "attempts/run-46812604678", "attempts/run-46816056820", "attempts/run-46818320133"],
     "runtime_outcome": "success",
     "scope": "Passing frozen test.1 installed-release cold start, actual Drippy provider, settled FancyMenu title, real dedicated TCP join, native Ctrl+J Dex entry and rendered Bulbasaur. 82 client records (51 distinct names) and 15 headless server checks passed. Original GUI2 pixels show the confirmed toolbar/header collision; callback coverage did not establish mouse hits or scrolling. This original evidence is preserved and does not prove the new test.2 UI fix.",
     "classification": "historical passing production flow with confirmed GUI2 header defect",
     "capture_classification": "historical test.1 production originals: functional pass, GUI2 header occlusion observed",
     "capture_scope": "All41 original Run23 captures retain exact test.1 JAR/run/commit attribution. GUI2 header occlusion is real; GUI3 title was readable. Headless server checks have no screenshot. No native mouse-hit or detail-scrolling claim is added retroactively.",
     "provider_scope": "Run23 verified actual drippy_early_window provider instance and exact JAR, both Drippy artifacts/FancyMenu retained, genuine production client/server entrypoints and exact test.1 packaged origins."},
    {"run": f"https://github.com/{REPOSITORY}/actions/runs/46833114149",
     "commit": "48c61f18a7f3334f3cb774e4a4ec78b3e308e218", "artifact_id": 15580173469,
     "zip_sha256": "dea38a7c3d9d80d0318e5c67c91cc69a2536980bafded54e0346827c46e980e5",
     "metadata": {
         "EVIDENCE.json": (687947, "7519bfb1b2fd254a1cd9db209931ca2f02b7db8f5231a4ec4858efb77307deaa"),
         "README.md": (16779, "b9a115e635f569957a74c8d7c5b81eb16786a321c0c4a8495eb13142b28c8617"),
     },
     "current_files": 19, "current_captures": 2, "total_files": 365,
     "inherited_directories": ["attempts/run-46810199229", "attempts/run-46811191590", "attempts/run-46812604678", "attempts/run-46816056820", "attempts/run-46818320133", "attempts/run-46820798124"],
     "scope": "Failed first test.2 UI attempt before the client probe. The separate probe descriptor still required test.1, so NeoForge rejected its dependency on the actual test.2 product. The ensuing Drippy missing-overlay exception followed that mod-loading rejection; no title, Dex, native mouse/scrolling or joined-server result was reached. Candidate bytes were unchanged; the probe-only pin is corrected in the continuation.",
     "capture_classification": "historical incomplete test.2 startup: two original early-window frames only",
     "capture_scope": "Two actual game-window originals from Run25; no corrected-header or mouse/scrolling proof. Passing Run23 and Run17 history remains separately attributed.",
     "provider_scope": "Run25 did not reach the independent Java provider-instance check; do not infer its successful later initialization from early pixels or the passing prior run."},
    {"run": f"https://github.com/{REPOSITORY}/actions/runs/46833848650",
     "commit": "c6ef027a2e17480c287f656e9780110e47bba3fd", "artifact_id": 15581658432,
     "zip_sha256": "e9c286f047e89514ee992999370a5ff2bb09f54d17359942b29dbb52608455ed",
     "metadata": {
         "EVIDENCE.json": (803873, "4b1ddb0bef244ea2a84383499467bedff2f22686ca51d17c09d6dda834f935f0"),
         "README.md": (30232, "f7d0e957211b11ad80b3e12eb52bb351263a5c760a307083d8e1d218eff26c1c"),
     },
     "current_files": 70, "current_captures": 38, "total_files": 437,
     "inherited_directories": ["attempts/run-46810199229", "attempts/run-46811191590", "attempts/run-46812604678", "attempts/run-46816056820", "attempts/run-46818320133", "attempts/run-46820798124", "attempts/run-46833114149"],
     "scope": "Partial test.2 UI run: installed production startup/provider and actual dedicated join passed. GUI2 original pixels show the corrected header below FancyMenu. Native pointer clicks selected Ivysaur and changed Next/Previous pages. The first native list-wheel attempt did not change the page; the helper had parked the pointer after sending it, and no in-client scroll-event trace existed. The cause was not established. Compact scale, remaining controls and positive scrolling coverage were not reached.",
     "capture_classification": "historical partial test.2 UI: corrected GUI2 header and native click results; wheel check failed",
     "capture_scope": "All38 original Run26 captures retain exact candidate/run attribution. The GUI2 header is readable; the stopped frame is not a scrolling pass. No compact-scale claim is made.",
     "provider_scope": "Run26 verified the actual Drippy provider, both baseline Drippy artifacts/FancyMenu, exact test.2 class origins, real production launch and actual client/server TCP join."},
    {"run": f"https://github.com/{REPOSITORY}/actions/runs/46835880181",
     "commit": "5d36e6c254a8d44de749c42284815a585706b021", "artifact_id": 15583510431,
     "zip_sha256": "0b38a5ff94bb90548552f6c47a417972e91d818e838bb254039048bcc6117031",
     "metadata": {
         "EVIDENCE.json": (952135, "96750d0ec1173fe90e5bbc48ce562ed056296fd90a9fcbd04be4bd600b8b3c90"),
         "README.md": (33651, "aacc19dd2ee8b4b45ccecd2f15484ba147d8bd1925a169d88349cca91355639a"),
     },
     "current_files": 75, "current_captures": 43, "total_files": 514,
     "inherited_directories": ["attempts/run-46810199229", "attempts/run-46811191590", "attempts/run-46812604678", "attempts/run-46816056820", "attempts/run-46818320133", "attempts/run-46820798124", "attempts/run-46833114149", "attempts/run-46833848650"],
     "runtime_outcome": "success",
     "classification": "historical passing test.2 production UI and native-input verification",
     "scope": "Passing frozen test.2 installed-release run: actual cold startup, Drippy provider, dedicated TCP join and native Ctrl+J. GUI2 at1024x768 and in-session resized GUI3 at960x720 passed25 native mouse/text actions, with6 observed real wheel events and expected state changes. Original pixels confirm the reserved header inset and compact detail scrolling. This evidence did not start cold with GUI3 already saved in the profile.",
     "capture_classification": "historical passing test.2 GUI2 and resized-compact UI originals",
     "capture_scope": "All43 original Run27 captures remain unaltered at their original commit and candidate hash. Header, model, native Next and compact detail scroll scenarios are actual rendered evidence. The15 headless server checks and build/archive comparisons have no screenshots. The current run must separately establish a saved-GUI3 cold first-open result.",
     "provider_scope": "Run27 independently verified the actual drippy_early_window provider and exact JAR, retained both Drippy artifacts and FancyMenu, exact test.2 class origins and real production client/server entrypoints."},
    {"run": f"https://github.com/{REPOSITORY}/actions/runs/46848288227",
     "commit": "e902aa06279b0a71897a537e2288616f9c7197c1", "artifact_id": 15588555809,
     "zip_sha256": "834fbca6f2e8462cfff8bf12ab5d38991dca9e0646568c38c7808b27ef3bc79d",
     "metadata": {
         "EVIDENCE.json": (1097856, "556561059c5b98f5191aa55cdda85aef1f265a6fd4fee55116823354d62f3444"),
         "README.md": (33591, "3089253e96a626c4cc272c23cc6266112108ab08c6fa76ff061de04a66fde91f"),
     },
     "current_files": 69, "current_captures": 37, "total_files": 585,
     "inherited_directories": ["attempts/run-46810199229", "attempts/run-46811191590", "attempts/run-46812604678", "attempts/run-46816056820", "attempts/run-46818320133", "attempts/run-46820798124", "attempts/run-46833114149", "attempts/run-46833848650", "attempts/run-46835880181"],
     "runtime_outcome": "success",
     "classification": "historical passing test.2 saved-GUI3 cold profile and first native Dex opening",
     "scope": "Passing frozen test.2 installed-release cold startup with GUI3 saved before the JVM, zero probe resizes/scale changes, actual Drippy provider and dedicated TCP join. First native Ctrl+J opened the inset Dex at1024x768/GUI3; a native search hit/typing produced Bulbasaur and mouse Close returned to the same world.94 client records and15 headless server checks passed. No wheel or cache matrix was repeated.",
     "capture_classification": "historical passing test.2 saved-GUI3 first-open originals",
     "capture_scope": "All37 original Run28 captures retain their exact candidate/run/commit. First-open and native model pixels show the header at physicalY48 below FancyMenu. Startup timing includes full-pack initialization on a shared hosted runner; entry timing includes external helper scheduling. Headless server checks have no screenshot. This run did not inject a cache fault or prove changed-asset invalidation.",
     "provider_scope": "Run28 independently verified actual drippy_early_window, its exact133978-byte early JAR, both Drippy3.1.5 artifacts/FancyMenu3.9.12, exact packaged test.2 class origins and production client/server entrypoints."},
    {"run": f"https://github.com/{REPOSITORY}/actions/runs/46935269105",
     "commit": "e7050365c0ab18f36dcd439b0a2b456c79689e72", "artifact_id": 15634849724,
     "zip_sha256": "5ac2e54fe467522263345e41ac56a7114013847e1951798dfecf85e9b4f790d1",
     "metadata": {
         "EVIDENCE.json": (1237238, "e5bdebe3d3189531862c5c8f44d3361f64ae5a5a5cb241350907d4833f43d7a7"),
         "README.md": (34962, "69681847a8ecc4cfb6bfc883b15686f93393c071c901f1bcec0d7e15d407c35f"),
     },
     "current_files": 65, "current_captures": 36, "total_files": 652,
     "inherited_directories": ["attempts/run-46810199229", "attempts/run-46811191590", "attempts/run-46812604678", "attempts/run-46816056820", "attempts/run-46818320133", "attempts/run-46820798124", "attempts/run-46833114149", "attempts/run-46833848650", "attempts/run-46835880181", "attempts/run-46848288227"],
     "classification": "historical incomplete recovery attempt: native Dex entry timed out before fault injection",
     "scope": "Run29 passed actual production startup/provider and dedicated TCP join, then stopped in WAIT_ENTRY after45s. The external helper recorded focus-verified Ctrl+J delivery but no Dex screen was observed; no in-client key trace existed, so the cause is not established. No cache checksum fault was injected and no recovery or reload result is claimed. The unchanged candidate and all36 original frames are retained.",
     "capture_classification": "historical Run29 startup/join and actual world at native-entry timeout; no recovery image",
     "capture_scope": "Original Run29 early/later loading, native prompts, settled title, onboarding and joined-world frames. production-stopped-current-screen.png shows the actual world at the WAIT_ENTRY timeout, not a Dex/reload/recovery pass. Its15 passing dedicated-server checks are headless with no screenshot.",
     "provider_scope": "Run29 verified actual drippy_early_window and its exact original JAR, both Drippy artifacts and FancyMenu, exact packaged test.2 origins and real production TCP join. These passing prerequisites do not imply successful Dex input or cache recovery."},
    {'run': 'https://github.com/WeepingAngeIs/zUnyielding-Dex/actions/runs/46939213391',
     'commit': '8f160cd26af0cf750e0490950a64bf7fb9a53d72',
     'artifact_id': 15639607556,
     'zip_sha256': '5f84e18c3cdfc8d5be02f437e2f78c0074bac0451545863ebe3a34811103f3a2',
     'metadata': {'EVIDENCE.json': (1381690, 'bb656c1ee555205a44ea0ec5fc998a284afcfe81fd2313b9f6b8b0d25dec89c0'),
                  'README.md': (37569, '7be17dadb09bcbfdd78cb4f650d9f4fe85e606a0065408c3fa05df108caa07a5')},
     'current_files': 72,
     'current_captures': 38,
     'total_files': 726,
     'inherited_directories': ['attempts/run-46810199229',
                               'attempts/run-46811191590',
                               'attempts/run-46812604678',
                               'attempts/run-46816056820',
                               'attempts/run-46818320133',
                               'attempts/run-46820798124',
                               'attempts/run-46833114149',
                               'attempts/run-46833848650',
                               'attempts/run-46835880181',
                               'attempts/run-46848288227',
                               'attempts/run-46935269105'],
     'runtime_outcome': 'success',
     'classification': 'historical passing test.2 single-entry cache recovery through native F3+T',
     'scope': 'Passing Run30 exact test.2 installed-release client and TCP server. One clearly simulated owned checksum-byte '
              'fault was detected by the actual cache after native Close, F3+T and Ctrl+J: exactly one regeneration/write, two '
              'disk hits, two untouched cache files unchanged. All78 client records and15 headless server checks passed. No '
              'full-roster or changed-asset/restart/map matrix repeated. This remains test.2 evidence; test.3 retains '
              'byte-identical non-UI entries under a separate hosted archive comparison.',
     'capture_classification': 'historical passing Run30 actual before/after recovery originals, separate from the simulated '
                               'disk fault',
     'capture_scope': 'All38 original Run30 frames retain the exact test.2/run/commit. Before/restored show actual native '
                      'models and the preserved FancyMenu header inset. The loading capture is a first transition with the '
                      'world still visible, not a fully painted resource overlay; native key/overlay-generation records '
                      'establish reload. The full-screen dark Dex backing in these originals is the reason for the subsequent '
                      'world-visibility UI-only change. Headless server checks have no screenshot.',
     'provider_scope': 'Run30 independently verified actual drippy_early_window and exact early JAR, both Drippy '
                       'artifacts/FancyMenu, exact packaged test.2 origins, production entrypoints and actual TCP join.'},
    {"run": f"https://github.com/{REPOSITORY}/actions/runs/46952518379",
     "commit": "db3d8ee63ae0714bc9e531057e436d10f478fb1a", "artifact_id": 15645911594,
     "zip_sha256": "fc9950d8967f147aa2ef59142fa16159286d439b775a2f1f08b7d3131fb9c674",
     "metadata": {
         "EVIDENCE.json": (1529513, "e92389c5effdc557921bbb1ca2e6fefd9b24496d0daff918584e037c23416dbf"),
         "README.md": (39114, "3c45a71b4baccd14c8c6b0b7e142abf9097590ce72a2fa2deb37f16ae9f019b1"),
     },
     "current_files": 70, "current_captures": 37, "total_files": 798,
     "inherited_directories": ["attempts/run-46810199229", "attempts/run-46811191590", "attempts/run-46812604678", "attempts/run-46816056820", "attempts/run-46818320133", "attempts/run-46820798124", "attempts/run-46833114149", "attempts/run-46833848650", "attempts/run-46835880181", "attempts/run-46848288227", "attempts/run-46935269105", "attempts/run-46939213391"],
     "classification": "historical incomplete test.3 world-visibility attempt; four GUI2 native controls passed before probe acknowledgment timeout",
     "scope": "Run34 used the exact Run31/test.3 JAR. Production startup/provider, TCP join, native Ctrl+J, GUI2 layout and native Search clear, second-row selection, Next and list-wheel return passed. The probe stopped before accepting search-bulbasaur acknowledgment: its deadline was checked before reading a completed matching acknowledgment. The helper recorded delivery and the original stop frame shows typed Bulbasaur and a model, but the model gate, compact phase and Close were not reached. No cache matrix repeated.",
     "capture_classification": "historical test.3 GUI2 roster and stop originals with actual world visibility; compact scope incomplete",
     "capture_scope": "All37 original Run34 frames retain their exact candidate/run/commit. The GUI2 roster visibly preserves the world around and through local panels with the header below FancyMenu. The stop image visibly contains Bulbasaur search/model but remains a timeout capture, not an automated model/compact pass. Four GUI2 native controls have separate passing state assertions. The15 passing dedicated-server checks are headless with no screenshot.",
     "provider_scope": "Run34 independently verified actual drippy_early_window and exact early JAR, both Drippy artifacts/FancyMenu, frozen test.3 class origins, production entrypoints and actual dedicated TCP join."},
    {"run": f"https://github.com/{REPOSITORY}/actions/runs/46956642067",
     "commit": "629139b4cca26bbc0d60f5fadbb4ca2454a679c2", "artifact_id": 15645494384,
     "zip_sha256": "654b91060a9392dfabfad5f559725a733483ea537ca0b7224d94273ef9c23054",
     "metadata": {
         "EVIDENCE.json": (1687555, "e67dc012dd4b49205c229316f661a9fc4b67750321d19efd5ca4604805d893bf"),
         "README.md": (42223, "9d2b37cc54ced14350b24352c9dfeffd6773970d7803f0a4a3fba2521f91b934"),
     },
     "current_files": 73, "current_captures": 40, "total_files": 873,
     "inherited_directories": ["attempts/run-46810199229", "attempts/run-46811191590", "attempts/run-46812604678", "attempts/run-46816056820", "attempts/run-46818320133", "attempts/run-46820798124", "attempts/run-46833114149", "attempts/run-46833848650", "attempts/run-46835880181", "attempts/run-46848288227", "attempts/run-46935269105", "attempts/run-46939213391", "attempts/run-46952518379"],
     "runtime_outcome": "success",
     "classification": "historical passing exact test.3 native world visibility and preserved header",
     "scope": "Run35 reused Run34's four passed GUI2 actions and finished nine native inputs on the same Run31/test.3 JAR. Normal and compact models, compact roster/detail scrolling and native Close to the same ticking TCP world passed.196 client assertion records cover72 distinct checks;15 server checks passed. No client restart or direct warm disk reuse was tested here.",
     "capture_classification": "historical passing test.3 original normal/compact world visibility",
     "capture_scope": "All40 original Run35 captures retain their exact JAR, run and commit. World pixels are visible around and through local panels, the header stays below FancyMenu, and native compact detail scrolling/Close have independent state observations. Compact is a synthetic in-session resize; underlying HUD/chat can show through panels. Headless server/archive checks have no screenshot. This is not cache-restart or full-pack parity evidence.",
     "provider_scope": "Run35 independently verified actual drippy_early_window and its exact early JAR, both Drippy artifacts/FancyMenu, frozen test.3 class origins, production entrypoints and actual TCP join."},
    {"run": f"https://github.com/{REPOSITORY}/actions/runs/47011241489",
     "commit": "a194f8d2d6c4c315d2577dcdd34e34c2f49a862b", "artifact_id": 15676076112,
     "zip_sha256": "2091e95b3c21ca7f5cc0c97bf7dfbdc2d480600601da4b2657b24bb44737072a",
     "metadata": {
         "EVIDENCE.json": (1801956, "e3a44f5df96981e439bc42888c3f3094bbda59dac4c24b27a978ffd0ed249908"),
         "README.md": (38731, "50465fbf28e42a75528457f3dbd815b863e24ed546983dbfbaf9815889400acb"),
     },
     "current_files": 75, "current_captures": 20, "total_files": 950,
     "inherited_directories": ["attempts/run-46810199229", "attempts/run-46811191590", "attempts/run-46812604678", "attempts/run-46816056820", "attempts/run-46818320133", "attempts/run-46820798124", "attempts/run-46833114149", "attempts/run-46833848650", "attempts/run-46835880181", "attempts/run-46848288227", "attempts/run-46935269105", "attempts/run-46939213391", "attempts/run-46952518379", "attempts/run-46956642067"],
     "runtime_outcome": "success",
     "classification": "historical passing exact test.3 direct warm-cache reuse across a clean client restart",
     "scope": "Run36 used the frozen Run31/test.3 JAR in two actual installed client JVMs and the same client directory/server. Native Bulbasaur populated the cache; after externally observed exit0, the new JVM read the same retained entry with diskHit true,3 disk hits,0 rerenders and0 writes. All3 normal visible-page cache files stayed byte-identical and both client exits were normal. No search/type sequence or corrupt-cache matrix was repeated.",
     "capture_classification": "historical passing test.3 original seed/warm client frames",
     "capture_scope": "All20 Run36 originals retain their exact candidate/run/commit and phase. Two target frames show native Bulbasaur before shutdown and after restart; per-handle/cache counters and process receipts establish disk reuse, not screenshots alone. Headless exit/integrity/server checks have no screenshot. Run35 visibility/header and Run30/test.2 recovery remain separately attributed.",
     "provider_scope": "Run36 retained both exact Drippy artifacts/FancyMenu and verified actual provider identity and production class origins. No new early-window capture matrix was required for its single restart path."},
    {"run": f"https://github.com/{REPOSITORY}/actions/runs/47015714507",
     "commit": "1f1eb933731d2002be137f32a6bb6ae2c95e686f", "artifact_id": 15676452011,
     "zip_sha256": "5f8bfb4cf676ef2ca2861a9b2ebcb8d13f592009fd2dd227c477507104fb9da7",
     "metadata": {
         "EVIDENCE.json": (1884733, "a0eb96c4b15619743b3434c42b1717652a7b4b5ba8ee2858843e593bf0360504"),
         "README.md": (38710, "767de187a999bc6e68665d49cbdc739eeb71e6614849cd18732cc244b9873d72"),
     },
     "current_files": 47, "current_captures": 15, "total_files": 999,
     "inherited_directories": ["attempts/run-46810199229", "attempts/run-46811191590", "attempts/run-46812604678", "attempts/run-46816056820", "attempts/run-46818320133", "attempts/run-46820798124", "attempts/run-46833114149", "attempts/run-46833848650", "attempts/run-46835880181", "attempts/run-46848288227", "attempts/run-46935269105", "attempts/run-46939213391", "attempts/run-46952518379", "attempts/run-46956642067", "attempts/run-47011241489"],
     "runtime_outcome": "success",
     "classification": "historical passing exact test.3 compact native search/type interaction",
     "scope": "Run37 used the frozen Run31/test.3 JAR at1024x768 GUI3. Five native inputs produced1109->7 char matches->1 Charjabug with bug->99 bug matches after clearing Search->1109 baseline IDs/order after Type reset, then Close. Raw native progress and unrelated controls unchanged.113 client assertion records/69 distinct names and15 server checks passed; ordinary post-check client cleanup exited143, so Run36 remains the clean-restart proof.",
     "capture_classification": "historical passing test.3 original compact search/type frames",
     "capture_scope": "All15 Run37 originals retain their exact candidate/run/commit. Four filter frames show search, combined type, type-only and restored baseline; full IDs/order and native input outcomes are independent telemetry. No Seen-to-Caught native input was performed. Run35 header/visibility and Run36 warm-cache proofs remain unchanged.",
     "provider_scope": "Run37 retained both exact Drippy artifacts/FancyMenu and verified production/provider origins. No new external early-window capture matrix was required for its one filter sequence."},
)
JAR = {"file": "unyielding-dex-0.1.0-test.3.jar", "bytes": 134401,
       "sha256": "00da2c3e83ea5e8c1fc58afb062a2b8310a52a9748eb5f254c965096ab75b9c6"}
SOURCE_COMMIT = "390529eae6c8ff709577ae66232eef4343faead2"
MAX_FILE_BYTES = 32 * 1024 * 1024
# Run37 contains327.9MB of audited history, leaving insufficient space under320MiB
# for the new original run. Preserve it all within a fixed352MiB batch bound.
# The32MiB per-file limit and strict payload/privacy allowlists stay unchanged.
MAX_TOTAL_BYTES = 352 * 1024 * 1024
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
                        help="Exact pinned cumulative production artifact; carry attempts forward once and omit duplicated Run17 history")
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

    # One pinned cumulative production artifact carries earlier attempts forward.
    # Its Run17 history is verified against the copy above without duplication;
    # old attempts keep their paths and scopes, and only its current payloads move
    # into a new attempt directory. Source metadata remains byte-identical.
    if args.previous_production is not None:
        attempt_directory = (root / args.previous_production).resolve()
        try:
            manifest_payload = read_payload(attempt_directory / "EVIDENCE.json", attempt_directory)
            manifest_identity = (len(manifest_payload), hashlib.sha256(manifest_payload).hexdigest())
            definitions = [definition for definition in PRODUCTION_ATTEMPTS
                           if definition["metadata"]["EVIDENCE.json"] == manifest_identity]
            if len(definitions) != 1:
                raise ValueError("Previous production manifest is not an independently pinned artifact")
            definition = definitions[0]
            metadata_payloads = {"EVIDENCE.json": manifest_payload}
            for name, expected in definition["metadata"].items():
                payload = read_payload(attempt_directory / name, attempt_directory)
                if (len(payload), hashlib.sha256(payload).hexdigest()) != expected:
                    raise ValueError("Previous production metadata differs from its independently audited bytes")
                metadata_payloads[name] = payload
            attempt = json.loads(metadata_payloads["EVIDENCE.json"])
            originals = [item for item in attempt.get("files", []) if not item.get("reused")]
            original_captures = [item for item in attempt.get("captures", []) if not item.get("reused")]
            inherited = attempt.get("retained_attempts", [])
            if (attempt.get("run") != definition["run"] or attempt.get("commit") != definition["commit"]
                    or attempt.get("runtime_outcome") != definition.get("runtime_outcome", "failure")
                    or attempt.get("current_original_capture_count") != definition["current_captures"]
                    or len(originals) != definition["current_files"]
                    or len(original_captures) != definition["current_captures"]
                    or len(attempt.get("files", [])) != definition["total_files"]
                    or [item["directory"] for item in inherited] != definition["inherited_directories"]):
                raise ValueError("Previous production identity, original outcome or reviewed payload count changed")
            run_id = definition["run"].rsplit("/", 1)[-1]
            prefix = Path("attempts") / ("run-" + run_id)
            copied = {}
            inherited_counts = {name: 0 for name in definition["inherited_directories"]}
            for original in attempt["files"]:
                relative = safe_relative(original["file"])
                if relative.parts[0] == "historical":
                    existing = indexed.get(relative.as_posix(), {})
                    if any(existing.get(key) != original[key] for key in ("bytes", "sha256")):
                        raise ValueError("Cumulative production history differs from the independently retained Run17 copy")
                    continue
                inherited_prefix = next((name for name in inherited_counts
                    if relative.as_posix().startswith(name + "/")), None)
                if relative.parts[0] == "attempts":
                    if inherited_prefix is None or not original.get("reused"):
                        raise ValueError("Unexpected inherited production-attempt path")
                    target_relative = relative
                    attributes = {key: value for key, value in original.items()
                                  if key not in ("file", "bytes", "sha256")}
                    inherited_counts[inherited_prefix] += 1
                elif relative.parts[0] in ("current", "runtime", "early") and not original.get("reused"):
                    target_relative = prefix / relative
                    attributes = {"reused": True, "origin_file": original["file"],
                        "origin_run": definition["run"], "origin_commit": definition["commit"],
                        "source_artifact_id": definition["artifact_id"],
                        "classification": definition.get("classification", "historical failed installed-release attempt")}
                else:
                    raise ValueError("Previous production payload is outside its reviewed subset")
                payload = read_payload(attempt_directory / relative, attempt_directory)
                if (len(payload), hashlib.sha256(payload).hexdigest()) != (original["bytes"], original["sha256"]):
                    raise ValueError("Previous production payload differs from its pinned source manifest")
                copied[original["file"]] = save(payload, target_relative, **attributes)
            for retained in inherited:
                if inherited_counts[retained["directory"]] != retained["files"]:
                    raise ValueError("Inherited attempt payload count differs from its original record")
            for name, payload in metadata_payloads.items():
                save(payload, prefix / ("source-" + name), reused=True,
                     origin_file=name, origin_run=definition["run"],
                     origin_commit=definition["commit"], source_artifact_id=definition["artifact_id"])
            inherited_capture_counts = {name: 0 for name in inherited_counts}
            for original in attempt["captures"]:
                relative = safe_relative(original["file"])
                if relative.parts[0] == "historical":
                    continue
                copied_file = copied[original["file"]]
                if any(copied_file[key] != original[key] for key in ("bytes", "sha256")):
                    raise ValueError("Previous production capture conflicts with its source file record")
                if relative.parts[0] == "attempts":
                    inherited_prefix = next(name for name in inherited_capture_counts
                        if relative.as_posix().startswith(name + "/"))
                    inherited_capture_counts[inherited_prefix] += 1
                    captures.append({**copied_file, **original})
                    continue
                captures.append({**original, **copied_file, "reused": True,
                    "run": definition["run"], "commit": definition["commit"],
                    "report": (prefix / safe_relative(original["report"])).as_posix(),
                    "classification": definition.get("capture_classification", "historical failed production attempt: early native window only; not a passing Dex/client/server result"),
                    "provider_identity": definition["provider_scope"],
                    "scope": definition["capture_scope"]})
            for retained in inherited:
                if inherited_capture_counts[retained["directory"]] != retained["captures"]:
                    raise ValueError("Inherited attempt capture count differs from its original record")
            retained_attempts.extend(inherited)
            retained_attempts.append({
                "run": definition["run"], "commit": definition["commit"], "artifact_id": definition["artifact_id"],
                "artifact_name": "unyielding-dex-production-evidence-" + definition["commit"],
                "audited_original_zip_sha256": definition["zip_sha256"],
                "directory": prefix.as_posix(), "files": definition["current_files"] + 2,
                "captures": definition["current_captures"],
                "runtime_outcome": definition.get("runtime_outcome", "failure"),
                "verification": "Independently pinned complete source EVIDENCE.json and README.md bytes, followed by every copied payload size/SHA-256 value. The current-attempt payloads and both source metadata files are retained unchanged. Inherited attempts retain their original paths, records and scopes; the 91-file Run17 history is checked against the separate retained copy without duplication. The ZIP digest records the independent archive audit, not a new ZIP hash of an extracted download.",
                "source_metadata_scope": "source-EVIDENCE.json and source-README.md are unchanged complete source metadata. They also reference inherited history outside this attempt directory; that history is retained once at the consolidated artifact's root historical/ and attempts/ paths.",
                "scope": definition["scope"]})
        except Exception as error:
            errors.append("Cumulative previous-production consolidation incomplete: " + str(error))

    # Copy only named output types from the current launcher/probe. Build a clean
    # final directory rather than uploading any extra files that happen to exist
    # beside the probe output. The raw staging directory remains outside upload.
    patterns = ["build/production/*.json", "build/production/*.log",
                "build/verified-dex/JAR_CHANGE_REPORT.json", "build/verified-dex/COMMIT.txt", "build/verified-dex/SHA256SUMS.txt",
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
    for phase in ("", "restart-seed"):
        phase_root = runtime / phase
        for source in sorted(phase_root.glob("production-*.json")):
            try:
                payload = read_payload(source, phase_root)
                report = json.loads(payload)
                relative = Path("runtime") / phase / source.name
                save(payload, relative, origin_run=run_url, origin_commit=commit)
                observations[relative.as_posix()] = report
                for entry in report.get("captures", []):
                    name = entry.get("filename", entry.get("file"))
                    image_relative = safe_relative(name)
                    if len(image_relative.parts) != 1 or not re.fullmatch(r"production-[A-Za-z0-9._-]+\.png", name):
                        raise ValueError("Probe capture path is outside its strict allowlist")
                    image_payload = read_payload(phase_root / image_relative, phase_root)
                    png = check_png(image_payload)
                    record = save(image_payload, Path("runtime") / phase / image_relative,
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
                "provider_identity": "Requires separate actual provider-instance/code-origin evidence and loader logs. Inspect the reports for whether that observation was reached; it is never inferred from this filename or the pixels alone.",
                "report": "current/build/production/early-captures.json", "exact_test_jar": JAR,
                "scope": "Actual mapped window owned by the client Java PID on the fresh hosted display; no desktop, resizing or generated artwork"})
        except Exception as error:
            errors.append("Current early-window capture incomplete: " + str(error))

    current = [capture for capture in captures if not capture.get("reused")]
    report_scopes = {}
    for name in ("runtime/production-client.json", "runtime/production-server.json",
                 "runtime/restart-seed/production-client.json", "runtime/restart-seed/production-server.json"):
        report = observations.get(name)
        if isinstance(report, dict):
            checks = report.get("checks", [])
            report_scopes[name] = {"reported_passed": report.get("passed"), "status": report.get("status"),
                "checks": len(checks), "passed_checks": sum(item.get("passed") is True for item in checks),
                "failed_checks": sum(item.get("passed") is False for item in checks),
                "coverage": report.get("coverage", report.get("scope")), "no_screenshot_for_headless_checks": "server" in name}
    memory_report = observations.get("build/production/hosted-swap.json", {})
    memory_preparation = {
        "step_outcome": os.environ.get("PRODUCTION_MEMORY_OUTCOME", "not reported"),
        "report_present": bool(memory_report),
        "report": "current/build/production/hosted-swap.json" if memory_report else None,
        "reported_status": memory_report.get("status", "not reported"),
        "reported_scope": memory_report.get("scope", "No hosted-memory report is present; no enabled swap capacity is inferred."),
        "headless": True, "screenshot": "none: hosted memory preparation is headless",
        "runtime_scope": "Memory preparation does not establish client title, joined-world, Dex or cache success; those outcomes remain separate.",
    }
    manifest = {
        "schema": 1, "project": "Unyielding Dex", "run": run_url, "commit": commit,
        "run_attempt": os.environ.get("GITHUB_RUN_ATTEMPT", "1"),
        "artifact_name": "unyielding-dex-production-evidence-" + commit,
        "exact_test_jar": {**JAR, "original_build_commit": SOURCE_COMMIT,
            "source_artifact_id": 15642741517,
            "original_build_run": f"https://github.com/{REPOSITORY}/actions/runs/46947955318",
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
        "memory_prepare_outcome": memory_preparation["step_outcome"],
        "hosted_memory_preparation": memory_preparation,
        "runtime_outcome": os.environ.get("PRODUCTION_RUNTIME_OUTCOME", "not reported"),
        "current_report_scopes": report_scopes,
        "current_original_capture_count": len(current),
        "historical": reused, "retained_attempts": retained_attempts, "collection_errors": errors,
        "headless_evidence": "Dedicated server/bootstrap checks and build checks have logs/results and no screenshot. Client/early-window images are visual evidence only for their own run, time and reached scenario; they do not prove headless checks.",
        "joined_server_scope": "A passed real remote connection to the disposable matched server must be reported separately. Title-only, loading-only, integrated-world, API simulation or socket readiness are not joined-server proof. Exact original-pack parity remains unavailable where the pinned companion/EMIAccelerator inputs are missing.",
        "reused_work": "Earlier cache/reload/coexistence, world-visibility/header and exact test.3 warm-restart proofs remain unchanged with original candidate/run/scope. Only the explicitly selected current profile is new evidence; do not relabel historical images or treat prerequisite startup as another acceptance matrix.",
        "current_profile_scope": observations.get("build/production/runtime.json", {}).get("scope", "See current reports"),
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
        f"Probe compilation: **{manifest['probe_compile_outcome']}**. Public pack preparation: **{manifest['pack_prepare_outcome']}**. Installed runtime preparation: **{manifest['prepare_outcome']}**. Hosted memory preparation: **{manifest['memory_prepare_outcome']}**. Runtime step: **{manifest['runtime_outcome']}**.", "",
        "For a restart profile, `runtime/restart-seed/` retains the first JVM originals and `runtime/production-cache-restart-clean-exit.json` records its independently observed normal exit. Read the original `runtime/production-client.json`, `runtime/production-server.json` and `current/build/production/` reports for actual observations and failed/incomplete checks. Artifact collection by itself is not a passing test.", "",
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
        lines += ["## Earlier installed-release results retained unchanged", ""]
        for attempt in retained_attempts:
            prefix = attempt["directory"]
            original_run_id = attempt["run"].rsplit("/", 1)[-1]
            lines += [f"[Run {original_run_id}]({attempt['run']}) at `{attempt['commit']}` retains runtime outcome **{attempt['runtime_outcome']}**. Its {attempt['files'] - 2} current-attempt payloads ({attempt['captures']} original captures) and two unchanged source metadata files are retained under `{prefix}/`.", "",
                attempt["scope"], "", attempt["verification"], "", attempt["source_metadata_scope"], "",
                f"- [Original runtime report]({prefix}/current/build/production/runtime.json)",
                f"- [Original client log]({prefix}/current/build/production/client.log)",
                f"- [Original early capture index]({prefix}/current/build/production/early-captures.json)",
                f"- [Unchanged original source manifest]({prefix}/source-EVIDENCE.json)", ""]
            if attempt["captures"] == 0:
                lines += ["**No screenshot was produced by this attempt.** Its logs/results describe the failure; images retained from other runs do not cover it.", ""]
    lines += ["## Hosted memory preparation", "",
              f"Step outcome: **{memory_preparation['step_outcome']}**. Original report status: **{memory_preparation['reported_status']}**.", "",
              str(memory_preparation["reported_scope"]), "", memory_preparation["screenshot"], "",
              memory_preparation["runtime_scope"], ""]
    if memory_preparation["report"]:
        lines += [f"[Original hosted-memory preparation report]({memory_preparation['report']})", ""]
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
