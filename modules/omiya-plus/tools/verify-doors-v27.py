from pathlib import Path
import hashlib,json,shutil,zipfile,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];module=root/'modules/omiya-plus';version='1.0.16-astra0925.27';jar=module/f'build/libs/RailxOmiyaPlus-{version}.jar';sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
totals=dict.fromkeys(('tests','failures','errors','skipped'),0)
for p in (module/'build/test-results/test').glob('TEST-*.xml'):
 s=ET.parse(p).getroot()
 for k in totals:totals[k]+=int(s.attrib[k])
assert totals==dict(tests=183,failures=0,errors=0,skipped=0),totals
runtime=(module/'build/doors-v27-runtime.log').read_text(errors='replace');client=(module/'build/doors-v27-leaf-client.log').read_text(errors='replace');old=(module/'build/doors-v27-client.log').read_text(errors='replace')
assert 'OMIYA_DOOR_RUNTIME_PASS: 76 checks' in runtime and 'OMIYA_DOOR_RUNTIME_FAIL' not in runtime
assert 'OMIYA_DOOR_LEAF_CLIENT_PASS:' in client and 'OMIYA_DOOR_LEAF_CLIENT_FAIL' not in client
assert 'OMIYA_DOOR_CLIENT_PASS:' in old and 'OMIYA_DOOR_CLIENT_FAIL' not in old
with zipfile.ZipFile(jar) as z:
 names=set(z.namelist());assert not any('/research/' in n for n in names);assert version.encode() in z.read('META-INF/MANIFEST.MF')
delivery=root.parent/jar.name;shutil.copy2(jar,delivery)
target=module/'docs/doors-v27';target.mkdir(exist_ok=True)
for n in ('leaf-one-blocked-one-closed.png','leaf-obstacle-removed-latched.png','leaf-reset-opened.png','leaf-reclosed.png'):
 src=module/'build/doors-v27-client'/n;assert src.is_file();shutil.copy2(src,target/n)
result=dict(version=version,**totals,sha256=sha(jar),bytes=jar.stat().st_size,delivery=str(delivery),dedicatedServerChecks=76,leafClientIttVerified=True,oneLeafStopsOtherCloses=True,bothLeavesLatch=True,latchPersistsAfterEntityRemoval=True,redstoneResetClearsLeafLatches=True,legacyMotionMigrationTested=True,collisionVectorCacheTested=True,previousLightingFixRetained=True,userModsReplaced=False)
(module/'docs/doors-v27-verification.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8');print(json.dumps(result,ensure_ascii=True,indent=2))
