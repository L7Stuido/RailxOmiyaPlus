"""Verify the final platform overlap / six-mode build before copying the delivery JAR."""
from pathlib import Path
import hashlib, json, shutil, zipfile
import xml.etree.ElementTree as ET

root=Path(__file__).resolve().parents[3]
module=root/'modules/omiya-plus'
version='1.0.16-astra0925.31'
jar=module/f'build/libs/RailxOmiyaPlus-{version}.jar'
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
totals=dict.fromkeys(('tests','failures','errors','skipped'),0)
for path in (module/'build/test-results/test').glob('TEST-*.xml'):
    suite=ET.parse(path).getroot()
    for key in totals:totals[key]+=int(suite.attrib[key])
assert totals==dict(tests=198,failures=0,errors=0,skipped=0),totals
runtime=(module/'build/platform-v31-runtime.log').read_text(errors='replace')
for marker in ('OMIYA_PLATFORM_EDIT_SERVER_PASS: 108 checks',
               'OMIYA_PLATFORM_EDIT_CLIENT_PASS: 60 checks','BUILD SUCCESSFUL'):
    assert marker in runtime,marker
assert '_FAIL' not in runtime
assert 'BUILD SUCCESSFUL' in (module/'build/platform-v31-final.log').read_text(errors='replace')
with zipfile.ZipFile(jar) as z,zipfile.ZipFile(root.parent/'RailxOmiyaPlus-1.0.16-astra0925.30.jar') as old:
    names=set(z.namelist());previous=set(old.namelist())
    assert not any('/research/' in n for n in names)
    assert not any(n.endswith('.class') and not n.startswith('com/omiyaplus/') for n in names)
    changed=sorted(n for n in names&previous if n.endswith('.class') and z.read(n)!=old.read(n))
    added=sorted(n for n in names-previous if n.endswith('.class'))
    assert not any(n.endswith('.class') for n in previous-names)
    allowed={'com/omiyaplus/railx/platform/PlatformPlacement.class',
        'com/omiyaplus/railx/platform/PlatformRotation.class',
        'com/omiyaplus/railx/mixin/FlexiRotationValueBoxMixin.class',
        'com/omiyaplus/railx/mixin/FlexiTrackRotateScrollBehaviorsMixin.class',
        'com/omiyaplus/railx/mixin/FlexiTrackRotateScrollBehaviorsMixin$1.class',
        'com/omiyaplus/railx/mixin/placement/FineDirectionScrollMixin.class'}
    assert set(changed+added)<=allowed,(changed,added)
    assert version.encode() in z.read('META-INF/MANIFEST.MF')
    assert b'platform-3' in z.read('com/omiyaplus/railx/RailxOmiyaPlus.class')
    for lang in ('zh_cn','en_us'):
        text=json.loads(z.read(f'assets/railxomiyaplus/lang/{lang}.json'))
        assert 'Direction / Gradient / Cant / Height / Offset X / Offset Z' in text['railxomiyaplus.platform.help']
manifest=json.loads((root/'docs/baseline-manifest.json').read_text(encoding='utf-8-sig'))
protected=0
for entry in manifest['files']:
    name=entry['path'].replace('\\','/')
    if name.startswith('modules/forge/'):
        assert sha(root/name).lower()==entry['sha256'].lower(),name
        protected+=1
captures=module/'docs/platform-v31';captures.mkdir(exist_ok=True)
for scene in ('platform-wrench-height','platform-wrench-direction'):
    shutil.copy2(module/f'build/platform-v31-client/{scene}.png',captures/f'{scene}.png')
delivery=root.parent/jar.name;shutil.copy2(jar,delivery)
assert sha(delivery)==sha(jar)
result=dict(version=version,**totals,sha256=sha(jar),bytes=jar.stat().st_size,
    delivery=str(delivery),changedClasses=changed,addedClasses=added,
    protectedRailXFilesVerified=protected,platformProtocol='platform-3',doorProtocol='doors-5',
    terrainOverlapAndInventoryPreservationVerified=True,slopedPlacementVerified=True,
    nativeSixModeWrenchAndNetworkVerified=True,rotationAfterGradientCantVerified=True,
    dedicatedServerChecks=108,clientChecks=60,userModsAndSavesModified=False,
    ittRerun=False,fullModpackMultiplayerVerified=False)
(module/'docs/platform-v31-verification.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(json.dumps(result,ensure_ascii=True,indent=2))
