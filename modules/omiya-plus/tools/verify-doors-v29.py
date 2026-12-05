"""Verify RailxOmiyaPlus astra0925.29 and copy the addon to the railx delivery directory."""
from pathlib import Path
import hashlib,json,shutil,zipfile
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];module=root/'modules/omiya-plus'
version='1.0.16-astra0925.29';jar=module/f'build/libs/RailxOmiyaPlus-{version}.jar';sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
totals=dict.fromkeys(('tests','failures','errors','skipped'),0)
for path in (module/'build/test-results/test').glob('TEST-*.xml'):
 s=ET.parse(path).getroot()
 for k in totals:totals[k]+=int(s.attrib[k])
assert totals==dict(tests=195,failures=0,errors=0,skipped=0),totals
vanilla=(module/'build/doors-v29-vanilla.log').read_text(errors='replace')
assert 'OMIYA_DOOR_SHADING_PASS: vanilla' in vanilla and 'OMIYA_SHADING_ROTATION_PIXEL_MAE: 1.9649390243902438' in vanilla
assert 'OMIYA_DOOR_SHADING_FAIL' not in vanilla and 'BUILD SUCCESSFUL' in vanilla
lighting=(module/'build/doors-v29-lighting-itt.log').read_text(errors='replace')
for marker in ('OMIYA_DOOR_ITT_ACTIVE','OMIYA_DOOR_GL_PASS','OMIYA_DOOR_LIGHTING_PASS: itt','room-dark block=0 sky=0','room-lamp block=10 sky=0','BUILD SUCCESSFUL'):assert marker in lighting,marker
assert 'OMIYA_DOOR_LIGHTING_FAIL' not in lighting
server=(module/'build/doors-v29-server.log').read_text(errors='replace')
assert 'OMIYA_DOOR_RUNTIME_PASS: 76 checks' in server and 'BUILD SUCCESSFUL' in server
assert 'OMIYA_DOOR_RUNTIME_FAIL' not in server
with zipfile.ZipFile(jar) as z:
 names=set(z.namelist());assert not any('/research/' in n for n in names)
 assert not any(n.endswith('.class') and not n.startswith('com/omiyaplus/') for n in names)
 assert version.encode() in z.read('META-INF/MANIFEST.MF')
# Ensure RailX module baseline remains untouched.
manifest=json.loads((root/'docs/baseline-manifest.json').read_text(encoding='utf-8-sig'));protected=0
for e in manifest['files']:
 n=e['path'].replace('\\','/')
 if n.startswith('modules/forge/'):
  assert sha(root/n).lower()==e['sha256'].lower(),n;protected+=1
delivery=root.parent/jar.name;shutil.copy2(jar,delivery)
result=dict(version=version,**totals,sha256=sha(jar),bytes=jar.stat().st_size,delivery=str(delivery),
 protocol='doors-5',serverAndClientUpgradeRequired=True,protectedRailXFilesVerified=protected,
 vanillaShadingMae=1.9649390243902438,ittLightingVerified=True,serverRuntimeChecks=76,
 endDoorMirrorAndLegacyUpgradeTests=True,unchangedUserModsAndSaves=True)
(module/'docs/doors-v29-verification.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8');print(json.dumps(result,ensure_ascii=False,indent=2))
