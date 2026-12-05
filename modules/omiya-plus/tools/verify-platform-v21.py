"""Verify the first platform delivery without changing game mods or user worlds."""
from pathlib import Path
import hashlib
import json
import shutil
import zipfile
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[3]
module = root / 'modules/omiya-plus'
version = '1.0.16-astra0925.21'
jar = module / f'build/libs/RailxOmiyaPlus-{version}.jar'
delivery = root.parent / jar.name
sha = lambda p: hashlib.sha256(p.read_bytes()).hexdigest()
totals = dict.fromkeys(('tests','failures','errors','skipped'),0)
for file in (module/'build/test-results/test').glob('TEST-*.xml'):
    suite = ET.parse(file).getroot()
    for key in totals: totals[key] += int(suite.attrib[key])
assert totals == dict(tests=151,failures=0,errors=0,skipped=0), totals
runtime = (module/'build/platform-v21-runtime.log').read_text(errors='replace')
assert 'OMIYA_PLATFORM_RUNTIME_CHECKS_PASS: 19 checks' in runtime
assert 'OMIYA_PLATFORM_RUNTIME_CHECKS_FAIL' not in runtime
assert 'All dimensions are saved' in runtime
with zipfile.ZipFile(jar) as z, zipfile.ZipFile(root.parent/'RailxOmiyaPlus-1.0.16-astra0925.20.jar') as old:
    names = set(z.namelist())
    assert not any('/research/' in n for n in names)
    assert not any(n.endswith('.class') and not n.startswith('com/omiyaplus/') for n in names)
    changed = [n for n in old.namelist() if n.endswith('.class') and n in names and old.read(n)!=z.read(n)]
    removed = [n for n in old.namelist() if n.endswith('.class') and n not in names]
    assert changed == ['com/omiyaplus/railx/RailxOmiyaPlus.class'], changed
    assert not removed, removed
    assert 'com/omiyaplus/railx/platform/PlatformContent.class' in names
    assert 'assets/railxomiyaplus/textures/block/platform1.png' in names
    mixins=json.loads(z.read('railxomiyaplus.mixins.json'))
    for group in ('mixins','client'):
        for mixin in mixins[group]: assert (mixins['package']+'.'+mixin).replace('.','/')+'.class' in names
    for name in names:
        if name.endswith('.json'): json.loads(z.read(name))
manifest=json.loads((root/'docs/baseline-manifest.json').read_text(encoding='utf-8-sig'))
for entry in manifest['files']:
    name=entry['path'].replace('\\','/')
    if name.startswith('modules/forge/'): assert sha(root/name).lower()==entry['sha256'].lower(), name
shutil.copy2(jar,delivery)
result=dict(version=version,**totals,runtimeAssertions=19,sha256=sha(jar),bytes=jar.stat().st_size,
            delivery=str(delivery),changedExistingClasses=changed,removedClasses=removed,
            officialRailXSourceUnchanged=True,existingSimurailAndDHClassesUnchanged=True,
            clientVisualVerified=False,multiplayerGameplayVerified=False,userModsReplaced=False)
(root/'docs/research/platform-v21-verification.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf8')
print(json.dumps(result,ensure_ascii=True,indent=2))
