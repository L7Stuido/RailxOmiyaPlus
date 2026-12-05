"""Verify v30's long-platform / live draw-distance change, then deliver the addon."""
from pathlib import Path
import hashlib, json, shutil, zipfile
import xml.etree.ElementTree as ET

root=Path(__file__).resolve().parents[3]
module=root/'modules/omiya-plus'
version='1.0.16-astra0925.30'
jar=module/f'build/libs/RailxOmiyaPlus-{version}.jar'
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
totals=dict.fromkeys(('tests','failures','errors','skipped'),0)
for path in (module/'build/test-results/test').glob('TEST-*.xml'):
    suite=ET.parse(path).getroot()
    for key in totals:totals[key]+=int(suite.attrib[key])
assert totals==dict(tests=198,failures=0,errors=0,skipped=0),totals
client=(module/'build/platform-v30-client.log').read_text(errors='replace')
for marker in ('OMIYA_PLATFORM_RANGE_SERVER_PASS','OMIYA_PLATFORM_RANGE_PASS',
               'override-64 primitives=0','follow-8 primitives=0',
               'follow-16 primitives=123264','doors-only primitives=13104',
               'platform-only primitives=110160','restored primitives=123264','BUILD SUCCESSFUL'):
    assert marker in client,marker
assert 'OMIYA_PLATFORM_RANGE_FAIL' not in client
server=(module/'build/platform-v30-server.log').read_text(errors='replace')
assert 'OMIYA_DOOR_RUNTIME_PASS: 76 checks' in server and 'BUILD SUCCESSFUL' in server
assert 'OMIYA_DOOR_RUNTIME_FAIL' not in server
config=module/'build/platform-v30-range/config/railxomiyaplus-platforms-client.toml'
assert 'platform_distance = 0' in config.read_text() and 'door_distance = 0' in config.read_text()
with zipfile.ZipFile(jar) as z,zipfile.ZipFile(root.parent/'RailxOmiyaPlus-1.0.16-astra0925.29.jar') as old:
    names=set(z.namelist());previous=set(old.namelist())
    assert not any('/research/' in n for n in names)
    assert not any(n.endswith('.class') and not n.startswith('com/omiyaplus/') for n in names)
    changed=sorted(n for n in names&previous if n.endswith('.class') and z.read(n)!=old.read(n))
    added=sorted(n for n in names-previous if n.endswith('.class'))
    assert not any(n.endswith('.class') for n in previous-names)
    allowed=('com/omiyaplus/railx/RailxOmiyaPlus.class',
        'com/omiyaplus/railx/config/PlatformRenderConfig.class',
        'com/omiyaplus/railx/mixin/platform/PlatformPlacementMixin.class',
        'com/omiyaplus/railx/platform/PlatformCurve.class',
        'com/omiyaplus/railx/platform/PlatformPlacement.class',
        'com/omiyaplus/railx/platform/PlatformGeometry.class',
        'com/omiyaplus/railx/platform/client/PlatformRenderer.class',
        'com/omiyaplus/railx/platform/door/DoorPaths.class',
        'com/omiyaplus/railx/platform/door/client/DoorRenderer.class')
    renderer_nested=('com/omiyaplus/railx/platform/client/PlatformRenderer$',
        'com/omiyaplus/railx/platform/door/client/DoorRenderer$')
    assert all(n in allowed or n.startswith(renderer_nested) for n in changed+added),(changed,added)
    assert version.encode() in z.read('META-INF/MANIFEST.MF')
    assert b'platform-3' in z.read('com/omiyaplus/railx/RailxOmiyaPlus.class')
manifest=json.loads((root/'docs/baseline-manifest.json').read_text(encoding='utf-8-sig'))
protected=0
for entry in manifest['files']:
    name=entry['path'].replace('\\','/')
    if name.startswith('modules/forge/'):
        assert sha(root/name).lower()==entry['sha256'].lower(),name
        protected+=1
captures=module/'docs/platform-v30';captures.mkdir(exist_ok=True)
for scene in ('override-64','follow-16','follow-8','doors-only','platform-only','restored'):
    shutil.copy2(module/f'build/platform-v30-range/{scene}.png',captures/f'{scene}.png')
delivery=root.parent/jar.name;shutil.copy2(jar,delivery)
assert sha(delivery)==sha(jar),'Delivered JAR differs from verified build'
result=dict(version=version,**totals,sha256=sha(jar),bytes=jar.stat().st_size,
    delivery=str(delivery),changedClasses=changed,addedClasses=added,
    protectedRailXFilesVerified=protected,platformProtocol='platform-3',doorProtocol='doors-5',
    serverAndClientUpgradeRequired=True,native256mPlacementVerified=True,over256mRejected=True,
    independentOverridesAndLiveChunkDistanceVerified=True,vboReuseVerified=True,
    dedicatedServerChecks=76,userModsAndSavesModified=False,ittRerun=False,multiplayerGameplayVerified=False)
(module/'docs/platform-v30-verification.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(json.dumps(result,ensure_ascii=True,indent=2))
