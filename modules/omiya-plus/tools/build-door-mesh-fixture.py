"""Create an editable Generic Model fixture with meshes, BB5 group metadata and the same open animation."""
from pathlib import Path
import json
root = Path(__file__).resolve().parents[1]
source = root / 'src/main/resources/assets/railxomiyaplus/platform_doors/middle.bbmodel'
model = json.loads(source.read_text(encoding='utf8'))
model['name'] = 'Omiya animated mesh door example'
model['meta'] = dict(format_version='5.0', model_format='free', box_uv=False)
sides = ['north', 'east', 'south', 'west', 'up', 'down']
corners = [[1,0,2,3],[5,1,3,7],[4,5,7,6],[0,4,6,2],[2,6,7,3],[0,1,5,4]]
for element in model['elements']:
    start, end = element.pop('from'), element.pop('to')
    origin = element.setdefault('origin', [0,0,0])
    element['type'] = 'mesh'
    element['vertices'] = {str(i): [(end[a] if i & (1 << a) else start[a]) - origin[a] for a in range(3)] for i in range(8)}
    faces = {}
    for side, order in zip(sides, corners):
        face = element['faces'].get(side)
        if not face: continue
        u0,v0,u1,v1 = face['uv']
        texcoords = [[u0,v1],[u1,v1],[u1,v0],[u0,v0]]
        rotation = face.get('rotation',0)//90
        faces[side] = dict(vertices=[str(i) for i in order], texture=face.get('texture'),
                           uv={str(v):texcoords[(i+rotation)%4] for i,v in enumerate(order)})
    element['faces'] = faces
groups=[]
def group(node):
    if isinstance(node,str): return node
    definition={k:v for k,v in node.items() if k!='children'}
    groups.append(definition)
    return dict(uuid=node['uuid'], children=[group(child) for child in node.get('children',[])])
model['outliner'] = [group(n) for n in model['outliner']]
model['groups'] = groups
dest = root / 'src/test/resources/door-mesh-generic.bbmodel'
dest.parent.mkdir(parents=True,exist_ok=True)
dest.write_text(json.dumps(model,ensure_ascii=False,separators=(',',':')),encoding='utf8')
print(dest)
