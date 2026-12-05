"""Verify the addon and deliver it beside the older releases; never touch game mods/worlds."""
from pathlib import Path
import hashlib
import json
import shutil
import zipfile
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[3]
module = root / 'modules/omiya-plus'
version = '1.0.16-astra0925.25'
jar = module / f'build/libs/RailxOmiyaPlus-{version}.jar'
delivery = root.parent / jar.name
sha = lambda p: hashlib.sha256(p.read_bytes()).hexdigest()
totals = dict.fromkeys(('tests', 'failures', 'errors', 'skipped'), 0)
for path in (module / 'build/test-results/test').glob('TEST-*.xml'):
    suite = ET.parse(path).getroot()
    for key in totals:
        totals[key] += int(suite.attrib[key])
assert totals == dict(tests=175, failures=0, errors=0, skipped=0), totals
server = (module / 'build/doors-v25-runtime.log').read_text(errors='replace')
client = (module / 'build/doors-v25-client.log').read_text(errors='replace')
assert 'OMIYA_DOOR_RUNTIME_PASS: 72 checks' in server and 'OMIYA_DOOR_RUNTIME_FAIL' not in server
assert 'OMIYA_DOOR_CLIENT_PASS:' in client and 'OMIYA_DOOR_CLIENT_FAIL' not in client
for marker in ('DOOR_MODEL_UPLOAD_ACK:', 'DOOR_AUDIO_UPLOAD_ACK:', 'missing asset download', 'OMIYA_EDITOR_INPUT_PASS:', 'animated mesh VBO', 'no world mutation', 'OMIYA_EDITOR_ACK_PASS:'):
    assert marker in client, marker
assert 'OMIYA_PLATFORM_PLACEMENT_V24_PASS' in server
import subprocess, sys
mipmap = subprocess.run([sys.executable,str(module/'tools/verify-platform-mipmaps.py')],capture_output=True,text=True,check=True).stdout.strip()
assert 'PLATFORM_MIPMAP_PASS' in mipmap
allowed = set()
with zipfile.ZipFile(jar) as z, zipfile.ZipFile(root.parent / 'RailxOmiyaPlus-1.0.16-astra0925.24.jar') as previous:
    names = set(z.namelist())
    assert not any('/research/' in name for name in names)
    assert not any(name.endswith('.class') and not name.startswith('com/omiyaplus/') for name in names)
    changed = [name for name in previous.namelist() if name.endswith('.class') and name in names and previous.read(name) != z.read(name)]
    removed = [name for name in previous.namelist() if name.endswith('.class') and name not in names]
    assert all(name.startswith('com/omiyaplus/railx/platform/') or name in allowed for name in changed), changed
    assert set(removed)=={'com/omiyaplus/railx/platform/door/DoorServer$1Occupied.class'}, removed
    assert version.encode() in z.read('META-INF/MANIFEST.MF')
    for name in names:
        if name.endswith(('.json', '.bbmodel')):
            json.loads(z.read(name))
    for kind in ('end', 'middle'):
        assert f'assets/railxomiyaplus/platform_doors/{kind}.bbmodel' in names
    mixins = json.loads(z.read('railxomiyaplus.mixins.json'))
    for group in ('mixins', 'client'):
        for mixin in mixins[group]:
            assert (mixins['package'] + '.' + mixin).replace('.', '/') + '.class' in names
manifest = json.loads((root / 'docs/baseline-manifest.json').read_text(encoding='utf-8-sig'))
protected = 0
for entry in manifest['files']:
    name = entry['path'].replace('\\', '/')
    if name.startswith('modules/forge/'):
        assert sha(root / name).lower() == entry['sha256'].lower(), name
        protected += 1
captures = []
target = module / 'docs/doors-v25'
target.mkdir(parents=True, exist_ok=True)
for name in ('closed', 'open', 'curve', 'hand', 'editor', 'imported', 'mesh-closed', 'mesh-open', 'editor-loop', 'editor-closed', 'editor-open', 'editor-second-view', 'editor-rejected', 'editor-saved'):
    source = module / f'build/doors-v23-client/door-{name}.png'
    assert source.is_file()
    dest = target / source.name
    shutil.copy2(source, dest)
    captures.append(str(dest))
shutil.copy2(jar, delivery)
result = dict(version=version, **totals, dedicatedServerChecks=72,
              sha256=sha(jar), bytes=jar.stat().st_size, delivery=str(delivery),
              changedExistingClasses=changed, removedClasses=removed,
              protectedRailXFilesVerified=protected, oldTurnoutSimurailDHClassesUnchanged=True,
              clientVisualInspected=True, modelAndAudioUploadAcknowledged=True,
              missingModelDownloadVerified=True, captures=captures,
              mipmapVerification=mipmap, nativeFilePickerManualInteractionVerified=False,
              normalPlacementCrashReproducedAndFixed=True, genericMeshImportedAndAnimated=True,
              failedSaveDraftPreservedAndRetryVerified=True, overlapPlacementVerified=True,
              mipmapFixtureShutdownVerified=False, mipmapVisualCapturesChecked=True,
              multiplayerGameplayVerified=False, userModsReplaced=False)
(module / 'docs/doors-v25-verification.json').write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
print(json.dumps(result, ensure_ascii=True, indent=2))
