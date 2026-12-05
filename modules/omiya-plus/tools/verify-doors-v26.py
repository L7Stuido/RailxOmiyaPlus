"""Verify the client lighting fix and deliver only the addon beside earlier releases."""
from pathlib import Path
import hashlib
import json
import shutil
import zipfile
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[3]
module = root / 'modules/omiya-plus'
version = '1.0.16-astra0925.26'
jar = module / f'build/libs/RailxOmiyaPlus-{version}.jar'
sha = lambda p: hashlib.sha256(p.read_bytes()).hexdigest()
totals = dict.fromkeys(('tests', 'failures', 'errors', 'skipped'), 0)
for path in (module / 'build/test-results/test').glob('TEST-*.xml'):
    suite = ET.parse(path).getroot()
    for key in totals:
        totals[key] += int(suite.attrib[key])
assert totals == dict(tests=175, failures=0, errors=0, skipped=0), totals
captures = []
target = module / 'docs/doors-v26'
target.mkdir(parents=True, exist_ok=True)
for variant in ('vanilla', 'itt'):
    log = (module / f'build/doors-v26-{variant}.log').read_text(errors='replace')
    assert f'OMIYA_DOOR_LIGHTING_PASS: {variant}' in log
    assert 'OMIYA_DOOR_LIGHTING_FAIL' not in log and 'BUILD SUCCESSFUL' in log
    assert 'OMIYA_DOOR_GL_PASS' in log
    assert 'room-dark block=0 sky=0' in log and 'room-lamp block=10 sky=0' in log
    if variant == 'itt':
        assert 'OMIYA_DOOR_ITT_ACTIVE' in log
    for scene in ('day','night-off','night-warning','room-dark','room-lamp','preview-room'):
        source = module / f'build/doors-v26-lighting/{variant}-{scene}.png'
        assert source.is_file()
        shutil.copy2(source, target / source.name)
        captures.append(str(target / source.name))
with zipfile.ZipFile(jar) as z, zipfile.ZipFile(root.parent / 'RailxOmiyaPlus-1.0.16-astra0925.25.jar') as previous:
    names = set(z.namelist())
    assert not any('/research/' in name for name in names)
    assert not any(name.endswith('.class') and not name.startswith('com/omiyaplus/') for name in names)
    changed = [n for n in previous.namelist() if n.endswith('.class') and n in names and previous.read(n) != z.read(n)]
    removed = [n for n in previous.namelist() if n.endswith('.class') and n not in names]
    added = [n for n in names if n.endswith('.class') and n not in previous.namelist()]
    assert not removed, removed
    assert all(n.startswith('com/omiyaplus/railx/platform/door/client/DoorRenderer') for n in changed), changed
    assert added == ['com/omiyaplus/railx/platform/door/client/DoorLightAttributes.class'], added
    assert version.encode() in z.read('META-INF/MANIFEST.MF')
manifest = json.loads((root / 'docs/baseline-manifest.json').read_text(encoding='utf-8-sig'))
protected = 0
for entry in manifest['files']:
    name = entry['path'].replace('\\','/')
    if name.startswith('modules/forge/'):
        assert sha(root / name).lower() == entry['sha256'].lower(), name
        protected += 1
delivery = root.parent / jar.name
shutil.copy2(jar,delivery)
result = dict(version=version, **totals, sha256=sha(jar), bytes=jar.stat().st_size,
              delivery=str(delivery), changedExistingClasses=changed, addedClasses=added,
              protectedRailXFilesVerified=protected, oldTurnoutSimurailDHClassesUnchanged=True,
              vanillaAndItt32ClientVerified=True, iris='1.8.14-beta.1', sodium='0.8.13-beta.2',
              irisFlywheelCompat='2.4.0', sharedVboUnchangedDuringLightingAndPreview=True,
              glLightCoordinatesAndStateRestorationVerified=True, captures=captures,
              dedicatedServerRerun=False, multiplayerGameplayVerified=False, userModsReplaced=False)
(module/'docs/doors-v26-verification.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(json.dumps(result,ensure_ascii=True,indent=2))
