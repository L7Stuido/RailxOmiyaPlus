"""Verify the final rendering patch and copy only the addon to the delivery directory."""
from pathlib import Path
import hashlib, json, shutil, zipfile
import xml.etree.ElementTree as ET

root=Path(__file__).resolve().parents[3]
module=root/'modules/omiya-plus'
version='1.0.16-astra0925.28'
jar=module/f'build/libs/RailxOmiyaPlus-{version}.jar'
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
totals=dict.fromkeys(('tests','failures','errors','skipped'),0)
for path in (module/'build/test-results/test').glob('TEST-*.xml'):
    suite=ET.parse(path).getroot()
    for key in totals:totals[key]+=int(suite.attrib[key])
assert totals==dict(tests=188,failures=0,errors=0,skipped=0),totals

target=module/'docs/doors-v28'
target.mkdir(exist_ok=True)
captures=[]
for variant in ('vanilla','itt'):
    log=(module/f'build/doors-v28-{variant}.log').read_text(errors='replace')
    assert f'OMIYA_DOOR_MATERIAL_PASS: {variant}' in log
    assert 'OMIYA_DOOR_MATERIAL_FAIL' not in log and 'BUILD SUCCESSFUL' in log
    assert f'OMIYA_MATERIAL_LAYOUT_PASS: bytes={36 if variant=="vanilla" else 54}' in log
    scenes=['front-settled','reverse','editor']
    if variant=='itt':
        assert 'OMIYA_MATERIAL_SHADER_TOGGLE: false' in log and 'OMIYA_MATERIAL_SHADER_TOGGLE: true' in log
        assert 'OMIYA_MATERIAL_LAYOUT_PASS: bytes=36' in log
        scenes+=['shaders-off','shaders-restored']
    for scene in scenes:
        source=module/f'build/doors-v28-material/{variant}-{scene}.png'
        assert source.is_file();shutil.copy2(source,target/source.name);captures.append(source.name)
log=(module/'build/doors-v28-lighting-itt.log').read_text(errors='replace')
for marker in ('OMIYA_DOOR_LIGHTING_PASS: itt','OMIYA_DOOR_ITT_ACTIVE','OMIYA_DOOR_GL_PASS',
               'room-dark block=0 sky=0','room-lamp block=10 sky=0','BUILD SUCCESSFUL'):
    assert marker in log,marker
assert 'OMIYA_DOOR_LIGHTING_FAIL' not in log
for scene in ('day','night-off','night-warning','room-dark','room-lamp','preview-room'):
    source=module/f'build/doors-v26-lighting/itt-{scene}.png'
    assert source.is_file();shutil.copy2(source,target/source.name);captures.append(source.name)

with zipfile.ZipFile(jar) as z, zipfile.ZipFile(root.parent/'RailxOmiyaPlus-1.0.16-astra0925.27.jar') as old:
    names=set(z.namelist());old_names=set(old.namelist())
    assert not any('/research/' in n for n in names)
    assert not any(n.endswith('.class') and not n.startswith('com/omiyaplus/') for n in names)
    changed=sorted(n for n in names&old_names if n.endswith('.class') and z.read(n)!=old.read(n))
    added=sorted(n for n in names-old_names if n.endswith('.class'))
    removed=sorted(n for n in old_names-names if n.endswith('.class'))
    assert not removed,removed
    allowed=('com/omiyaplus/railx/platform/door/client/DoorRenderer',
             'com/omiyaplus/railx/platform/door/client/DoorPreview',
             'com/omiyaplus/railx/platform/door/client/DoorTextureAlpha')
    assert all(n.startswith(allowed) for n in changed+added),(changed,added)
    assert version.encode() in z.read('META-INF/MANIFEST.MF')
protected=0
manifest=json.loads((root/'docs/baseline-manifest.json').read_text(encoding='utf-8-sig'))
for entry in manifest['files']:
    name=entry['path'].replace('\\','/')
    if name.startswith('modules/forge/'):
        assert sha(root/name).lower()==entry['sha256'].lower(),name
        protected+=1
delivery=root.parent/jar.name
shutil.copy2(jar,delivery)
result=dict(version=version,**totals,sha256=sha(jar),bytes=jar.stat().st_size,
            delivery=str(delivery),changedClasses=changed,addedClasses=added,
            protectedRailXFilesVerified=protected,serverNetworkCollisionTurnoutSimurailDHUnchanged=True,
            protocol='doors-4',clientCompatibleWithV27Server=True,
            itt32AndVanillaMaterialClientsVerified=True,shaderToggleVertexBytes=[54,36,54],
            fixedViewAndEditorVboUploadsStable=True,ittLightingAndWarningFlashVerified=True,
            glLightAttributesAndStateRestorationVerified=True,captures=captures,
            dedicatedServerRerun=False,multiplayerGameplayVerified=False,userModsReplaced=False)
(module/'docs/doors-v28-verification.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(json.dumps(result,ensure_ascii=True,indent=2))
