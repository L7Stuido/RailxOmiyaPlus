"""Verify and copy the v22 addon, without modifying game mods or user worlds."""
from pathlib import Path
import hashlib
import json
import shutil
import zipfile
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[3]
module = root / 'modules/omiya-plus'
version = '1.0.16-astra0925.22'
jar = module / f'build/libs/RailxOmiyaPlus-{version}.jar'
delivery = root.parent / jar.name
sha = lambda p: hashlib.sha256(p.read_bytes()).hexdigest()
totals = dict.fromkeys(('tests', 'failures', 'errors', 'skipped'), 0)
for path in (module / 'build/test-results/test').glob('TEST-*.xml'):
    suite = ET.parse(path).getroot()
    for key in totals:
        totals[key] += int(suite.attrib[key])
assert totals == dict(tests=156, failures=0, errors=0, skipped=0), totals
runtime = (module / 'build/platform-v22-runtime-release.log').read_text(errors='replace')
assert 'OMIYA_PLATFORM_V22_RUNTIME_CHECKS_PASS: 577 checks' in runtime
assert 'OMIYA_PLATFORM_V22_RUNTIME_CHECKS_FAIL' not in runtime
client = (module / 'build/platform-v22-client-final.log').read_text(errors='replace')
assert 'OMIYA_PLATFORM_CLIENT_PASS: models, VBO, two camera views, native preview' in client
assert 'OMIYA_PLATFORM_PREVIEW_PASS: native overlay and grid' in client
assert 'OMIYA_PLATFORM_CLIENT_FAIL' not in client
allowed = {'com/omiyaplus/railx/RailxOmiyaPlus.class',
           'com/omiyaplus/railx/network/PlatformsPayload.class',
           'com/omiyaplus/railx/mixin/placement/FineTrackEndMixin.class',
           'com/omiyaplus/railx/switches/TurnoutTopology.class'}
with zipfile.ZipFile(jar) as z, zipfile.ZipFile(root.parent / 'RailxOmiyaPlus-1.0.16-astra0925.21.jar') as previous:
    names = set(z.namelist())
    assert not any('/research/' in name for name in names)
    assert not any(name.endswith('.class') and not name.startswith('com/omiyaplus/') for name in names)
    changed = [name for name in previous.namelist() if name.endswith('.class') and name in names and previous.read(name) != z.read(name)]
    removed = [name for name in previous.namelist() if name.endswith('.class') and name not in names]
    assert all(name.startswith('com/omiyaplus/railx/platform/') or name in allowed for name in changed), changed
    assert all(name.startswith('com/omiyaplus/railx/platform/') for name in removed), removed
    mixins = json.loads(z.read('railxomiyaplus.mixins.json'))
    for group in ('mixins', 'client'):
        for mixin in mixins[group]:
            assert (mixins['package'] + '.' + mixin).replace('.', '/') + '.class' in names
    for name in names:
        if name.endswith('.json'): json.loads(z.read(name))
    for registry in ('block', 'item'):
        assert 'railxomiyaplus:platform_edge' in json.loads(z.read(f'data/create/tags/{registry}/tracks.json'))['values']
manifest = json.loads((root / 'docs/baseline-manifest.json').read_text(encoding='utf-8-sig'))
for entry in manifest['files']:
    name = entry['path'].replace('\\', '/')
    if name.startswith('modules/forge/'):
        assert sha(root / name).lower() == entry['sha256'].lower(), name
captures = []
for i in range(3):
    source = module / f'build/platform-v22-client/platform-view-{i}.png'
    assert source.is_file()
    target = root / f'docs/research/platform-v22-view-{i}.png'
    shutil.copy2(source, target)
    captures.append(str(target))
shutil.copy2(jar, delivery)
result = dict(version=version, **totals, runtimeAssertions=577,
              sha256=sha(jar), bytes=jar.stat().st_size, delivery=str(delivery),
              changedExistingClasses=changed, removedClasses=removed,
              officialRailXSourceUnchanged=True, existingSimurailAndDHClassesUnchanged=True,
              clientVisualVerified=True, nativeClientPreviewVerified=True, captures=captures,
              multiplayerGameplayVerified=False, userModsReplaced=False)
(root / 'docs/research/platform-v22-verification.json').write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n', encoding='utf8')
print(json.dumps(result, ensure_ascii=True, indent=2))
