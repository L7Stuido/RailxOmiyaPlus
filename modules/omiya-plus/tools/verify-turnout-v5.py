"""Validate tests, protected baselines and addon packaging, then copy only the new development jar."""
from pathlib import Path
import hashlib
import json
import shutil
import zipfile
import xml.etree.ElementTree as ET

module = Path(__file__).resolve().parents[1]
root = module.parents[1]
version = "1.0.16-astra0925.5"
manifest = json.loads((root / "docs/baseline-manifest.json").read_text(encoding="utf-8-sig"))
original = Path(manifest["source"])
digest = lambda p: hashlib.sha256(p.read_bytes()).hexdigest().upper()
original_changes = []
outside_changes = []
for item in manifest["files"]:
    path = item["path"].replace("\\", "/")
    if digest(original / path) != item["sha256"]:
        original_changes.append(path)
    if not path.startswith("modules/omiya-plus/") and digest(root / path) != item["sha256"]:
        outside_changes.append(path)
reports = [ET.parse(p).getroot() for p in (module / "build/test-results/test").glob("TEST-*.xml")]
totals = {k: sum(int(s.get(k, "0")) for s in reports) for k in ("tests", "failures", "errors", "skipped")}
assert totals == dict(tests=63, failures=0, errors=0, skipped=0), totals
assert not original_changes and not outside_changes, (original_changes, outside_changes)
jar = module / "build/libs" / ("RailxOmiyaPlus-" + version + ".jar")
with zipfile.ZipFile(jar) as package:
    foreign = [n for n in package.namelist() if n.endswith(".class") and not n.startswith("com/omiyaplus/")]
    nested = [n for n in package.namelist() if n.endswith(".jar")]
    assert "Implementation-Version: " + version in package.read("META-INF/MANIFEST.MF").decode()
    for name in ["SleeperGeometry$Template", "SleeperLayout$Seat", "SleeperLayout$Plan", "GuardNetwork$Line"]:
        assert "com/omiyaplus/railx/switches/client/" + name + ".class" in package.namelist()
assert not foreign and not nested, (foreign, nested)
destination = root.parent / jar.name
if destination.exists():
    assert digest(destination) == digest(jar), "Existing different development artifact: " + str(destination)
else:
    shutil.copy2(jar, destination)
assert digest(destination) == digest(jar)
layouts = {}
for name in ["double-slip", "diagonal-slip"]:
    network = json.loads((module / "build/geometry-v4" / ("v5-" + name + ".json")).read_text())
    layouts[name] = dict(guardLines=len(network["guards"]), diamonds=sum(g["closed"] for g in network["guards"]),
        attachments=sum(g["attached"] + g["attachedEnd"] for g in network["guards"]),
        sleepers=len(json.loads((module / "build/geometry-v5" / (name + "-sleepers.json")).read_text())))
result = dict(version=version, originalFilesChecked=len(manifest["files"]), originalChanges=original_changes,
    outsideAddonBaselineChanges=outside_changes, **totals, jarBytes=jar.stat().st_size, jarSha256=digest(jar),
    foreignClasses=foreign, nestedJars=nested, forkRehearsalCases=30, compoundLayouts=layouts,
    denseLayout=json.loads((module / "build/geometry-v4/dense-benchmark.json").read_text()),
    survey=json.loads((module / "build/geometry-v4/survey-benchmark.json").read_text()),
    clientGameplayVerified=False, runtimeMixinApplicationVerified=False, frameTimeBenchmarkVerified=False,
    manualGeometryPreviewInspected=True, notes="Inspected the static production-layout/PH-model preview; no game textures, lighting, dynamic blade poses or train frame-time acceptance.")
(root / "docs/research/turnout-v5-build-verification.json").write_text(json.dumps(result, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
print(json.dumps(result, indent=2, ensure_ascii=True))
