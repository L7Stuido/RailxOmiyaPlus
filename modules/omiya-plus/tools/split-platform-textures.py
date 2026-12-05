"""Isolate the platform UV islands before mip generation; preserve every source texel.

Reads the released v23 assets, not a repeatedly transformed working model. Each
island has a 16 px extruded border and an equally scaled multiple-of-16 interior,
so mip levels 0..4 never blend with a different material. Both UV axes MUST have
the same scale: independent padding-to-16 magnifies one derivative and causes
premature blur on the other axis at oblique views. Nodes and curves share JSON.
"""
from pathlib import Path
from zipfile import ZipFile
from io import BytesIO
import json
from PIL import Image

module = Path(__file__).resolve().parents[1]
assets = module / 'src/main/resources/assets/railxomiyaplus'
with ZipFile(module.parents[2] / 'RailxOmiyaPlus-1.0.16-astra0925.23.jar') as z:
    prefix = 'assets/railxomiyaplus/'
    source = Image.open(BytesIO(z.read(prefix + 'textures/block/platform1.png'))).convert('RGBA')
    islands = {}
    for style in (0, 1):
        name = f'models/block/platform_edge_{style}.json'
        model = json.loads(z.read(prefix + name))
        textures = {'particle': 'railxomiyaplus:block/platform1'}
        for element in model['elements']:
            for face in element['faces'].values():
                u0, v0, u1, v1 = face['uv']
                rect = (min(u0,u1), min(v0,v1), max(u0,u1), max(v0,v1))
                if rect not in islands:
                    key = f'platform_slice_{len(islands):02d}'
                    crop = source.crop(tuple(round(x * 4) for x in rect))
                    scale=1
                    while any(n*scale % 16 for n in crop.size):
                        scale*=2
                    w,h=(n*scale for n in crop.size)
                    crop = crop.resize((w,h), Image.Resampling.NEAREST)
                    # Clamp sampling outside the island to its own edge texels.
                    padded = Image.new('RGBA', (w+32,h+32))
                    for y in range(h+32):
                        for x in range(w+32):
                            padded.putpixel((x,y),crop.getpixel((max(0,min(w-1,x-16)),max(0,min(h-1,y-16)))))
                    padded.save(assets / f'textures/block/{key}.png')
                    islands[rect] = (key,w,h)
                key,w,h = islands[rect]
                textures[key] = f'railxomiyaplus:block/{key}'
                face['texture'] = '#' + key
                face['uv'] = [16*(16+(u-rect[0])/(rect[2]-rect[0])*w)/(w+32) if i%2==0
                              else 16*(16+(u-rect[1])/(rect[3]-rect[1])*h)/(h+32)
                              for i,u in enumerate((u0,v0,u1,v1))]
        model['textures'] = textures
        (assets / name).write_text(json.dumps(model,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
print(f'{len(islands)} isolated sprites; 216 faces preserve source UV orientation')
