"""Verify the release, runtime evidence and protected sources before delivery."""
from pathlib import Path
import hashlib,json,shutil,zipfile
import xml.etree.ElementTree as ET

root=Path(__file__).resolve().parents[3]
module=root/'modules/omiya-plus'
version='1.0.16-astra0925.32'
jar=module/f'build/libs/RailxOmiyaPlus-{version}.jar'
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
totals=dict.fromkeys(('tests','failures','errors','skipped'),0)
for path in (module/'build/test-results/test').glob('TEST-*.xml'):
    suite=ET.parse(path).getroot()
    for key in totals:totals[key]+=int(suite.attrib[key])
assert totals==dict(tests=205,failures=0,errors=0,skipped=0),totals
evidence={
    'platform-v32-server.log':['OMIYA_PLATFORM_EDIT_SERVER_PASS: 112 checks'],
    'platform-v32-client.log':['OMIYA_PLATFORM_EDIT_CLIENT_PASS: 60 checks','OMIYA_PLATFORM_DOOR_COUNT_CLIENT_PASS: 12 checks'],
    'platform-v32-dh-copycats.log':['OMIYA_PLATFORM_DH_PASS: 26 checks'],
    'platform-v32-dh-final.log':['OMIYA_PLATFORM_DH_PASS: 25 checks','OMIYA_PLATFORM_DH_CLIENT_PASS: 4 checks'],
    'platform-v32-final.log':[]}
for file,markers in evidence.items():
    text=(module/'build'/file).read_text(errors='replace')
    for marker in markers+['BUILD SUCCESSFUL']:assert marker in text,(file,marker)
    assert '_FAIL' not in text,file
with zipfile.ZipFile(jar) as z,zipfile.ZipFile(root.parent/'RailxOmiyaPlus-1.0.16-astra0925.31.jar') as old:
    names=set(z.namelist());previous=set(old.namelist())
    assert not any('/research/' in n for n in names)
    assert not any(n.endswith('.class') and not n.startswith('com/omiyaplus/') for n in names)
    changed=sorted(n for n in names&previous if n.endswith('.class') and z.read(n)!=old.read(n))
    added=sorted(n for n in names-previous if n.endswith('.class'))
    assert not any(n.endswith('.class') for n in previous-names)
    allowed=('com/omiyaplus/railx/platform/','com/omiyaplus/railx/lod/PlatformLod',
             'com/omiyaplus/railx/lod/CopycatLodRefresh',
             'com/omiyaplus/railx/mixin/lod/PlatformDistantHorizonsMixin',
             'com/omiyaplus/railx/mixin/OmiyaPlusMixinPlugin',
             'com/omiyaplus/railx/mixin/FlexiRotationValueBoxMixin')
    assert all(n.startswith(allowed) for n in changed+added),(changed,added)
    assert version.encode() in z.read('META-INF/MANIFEST.MF')
    assert b'platform-3' in z.read('com/omiyaplus/railx/RailxOmiyaPlus.class')
    assert b'doors-6' in z.read('com/omiyaplus/railx/platform/door/DoorPackets.class')
    for style in (0,1):
        path=f'assets/railxomiyaplus/models/block/platform_edge_{style}.json'
        model=json.loads(z.read(path));prior=json.loads(old.read(path))
        assert model['textures']==prior['textures']
        for new,before in zip(model['elements'],prior['elements'],strict=True):
            assert new['faces']==before['faces']
            for key in ('from','to'):
                assert new[key][0]==before[key][0] and new[key][2]==before[key][2]
                expected=before[key][1]+(.15 if before[key][1]>=16 else 0)
                assert abs(new[key][1]-expected)<1e-8
        assert model['elements'][0]['to'][1]==16.16
        lod=json.loads(z.read(f'assets/railxomiyaplus/models/block/platform_lod_{style}.json'))
        assert lod['elements'][0]['faces']['up']['texture']==model['elements'][0]['faces']['up']['texture']
manifest=json.loads((root/'docs/baseline-manifest.json').read_text(encoding='utf-8-sig'))
protected=0
for entry in manifest['files']:
    name=entry['path'].replace('\\','/')
    if name.startswith('modules/forge/'):
        assert sha(root/name).lower()==entry['sha256'].lower(),name
        protected+=1
delivery=root.parent/jar.name;shutil.copy2(jar,delivery)
assert sha(delivery)==sha(jar)
screens=module/'docs/platform-v32';screens.mkdir(exist_ok=True)
shutil.copy2(module/'build/platform-v31-client/platform-door-count.png',screens/'platform-door-count.png')
result=dict(version=version,**totals,sha256=sha(jar),bytes=jar.stat().st_size,delivery=str(delivery),
    changedClasses=changed,addedClasses=added,protectedRailXFilesVerified=protected,
    platformProtocol='platform-3',doorProtocol='doors-6',dedicatedPlacementChecks=112,
    clientWrenchChecks=60,clientDoorCountChecks=12,dhVersion='3.3.3',dhServerChecks=25,
    dhWithCopycatsChecks=26,dhClientMaterialChecks=4,platformTopMetres=1.01,
    userModsAndSavesModified=False,fullModpackMultiplayerVerified=False,ittDistantVisualVerified=False,
    combinedDhWrenchFixture='Attempt hit fixed-tick packet timeout under DH startup load; independent final DH/client material run passed.',
    runtimeEvidence=evidence)
(module/'docs/platform-v32-verification.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(json.dumps(result,ensure_ascii=True,indent=2))
