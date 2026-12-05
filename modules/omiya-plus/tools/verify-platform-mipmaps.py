"""Compare all v23 face texels and the new isolated mip chains (levels 0..4)."""
from pathlib import Path
from zipfile import ZipFile
from io import BytesIO
import json
from PIL import Image

module=Path(__file__).resolve().parents[1]
assets=module/'src/main/resources/assets/railxomiyaplus'
faces=0
sprites=set()
with ZipFile(module.parents[2]/'RailxOmiyaPlus-1.0.16-astra0925.23.jar') as z:
    prefix='assets/railxomiyaplus/'
    source=Image.open(BytesIO(z.read(prefix+'textures/block/platform1.png'))).convert('RGBA')
    for style in (0,1):
        name=f'models/block/platform_edge_{style}.json'
        old=json.loads(z.read(prefix+name));new=json.loads((assets/name).read_text())
        for a,b in zip(old['elements'],new['elements'],strict=True):
            assert {k:v for k,v in a.items() if k!='faces'}=={k:v for k,v in b.items() if k!='faces'}
            for side,face in a['faces'].items():
                f=b['faces'][side];u0,v0,u1,v1=face['uv'];nu0,nv0,nu1,nv1=f['uv']
                name=new['textures'][f['texture'][1:]].split(':')[1]
                im=Image.open(assets/f'textures/{name}.png').convert('RGBA');sprites.add(name)
                # Equal U/V scaling preserves the source texture's directional texel density.
                sx=(im.width-32)/(abs(u1-u0)*4);sy=(im.height-32)/(abs(v1-v0)*4)
                assert sx==sy,(style,side,name,'anisotropic rescale causes early blur',sx,sy)
                # Pixel centres across both axes, including reversed UVs.
                for x in range(round(abs(u1-u0)*4)):
                    for y in range(round(abs(v1-v0)*4)):
                        tx=(x+.5)/(abs(u1-u0)*4);ty=(y+.5)/(abs(v1-v0)*4)
                        expected=source.getpixel((int((u0+(u1-u0)*tx)*4),int((v0+(v1-v0)*ty)*4)))
                        actual=im.getpixel((int((nu0+(nu1-nu0)*tx)*im.width/16),int((nv0+(nv1-nv0)*ty)*im.height/16)))
                        assert expected==actual,(style,side,name,x,y,expected,actual)
                faces+=1
    for name in sprites:
        im=Image.open(assets/f'textures/{name}.png').convert('RGBA');interior=im.crop((16,16,im.width-16,im.height-16))
        assert interior.width%16==interior.height%16==0
        for level in range(5):
            step=2**level
            mip=im.resize((im.width//step,im.height//step),Image.Resampling.BOX)
            target=interior.resize((interior.width//step,interior.height//step),Image.Resampling.BOX)
            pad=16//step
            assert mip.crop((pad,pad,mip.width-pad,mip.height-pad)).tobytes()==target.tobytes(),(name,level)
            # The outer texel beside each UV edge contains that island's own colour.
            edge0=interior.crop((0,0,1,interior.height)).resize((1,target.height),Image.Resampling.BOX)
            edge1=interior.crop((interior.width-1,0,interior.width,interior.height)).resize((1,target.height),Image.Resampling.BOX)
            for y in range(target.height):
                assert mip.getpixel((pad-1,y+pad))==edge0.getpixel((0,y))
                assert mip.getpixel((mip.width-pad,y+pad))==edge1.getpixel((0,y))
print(f'PLATFORM_MIPMAP_PASS: {faces} faces preserve source texels and U/V density ratio; {len(sprites)} isolated sprites; levels 0..4 and gutters verified')
