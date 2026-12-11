"""Compile the reviewed Blockbench faces and artwork into game resources. Run from the module."""
import base64
import io
import json
import math
from pathlib import Path
from PIL import Image

def station_face(texdir, sid, fields):
    """Store both faces' editable fields by track end. Reverse only the rear layout."""
    artwork = Image.open(texdir / (sid + '.png')).convert('RGB')
    blank = Image.open(texdir / (sid + '_blank.png')).convert('RGB')
    w, h = artwork.size
    # Badge outline and band use the same line colour, also on unedited baked faces.
    for y in range(h):
        for x in range(w):
            if blank.getpixel((x, y)) == (21, 114, 170):
                artwork.putpixel((x, y), (33, 116, 72))
                blank.putpixel((x, y), (33, 116, 72))
    if sid.endswith('_south'):
        from PIL import ImageChops
        top = round(h * .46)
        region = (0, top, w, h)
        result = artwork.copy()
        blank.paste(blank.crop(region).transpose(Image.Transpose.FLIP_LEFT_RIGHT), region)
        result.paste(blank.crop(region), region)
        # Move the ink for each label to the opposite end without flipping its glyphs.
        original = Image.open(texdir / (sid + '_blank.png')).convert('RGB')
        diff = ImageChops.difference(artwork, original)
        for i in (4, 5, 6, 7, 8):
            f = fields[i]
            x, y = int(w*f['x']), int(h*f['y'])
            box = (x, y, x+math.ceil(w*f['w']), y+math.ceil(h*f['h']))
            ink = diff.crop(box).getbbox()
            if ink:
                a, b, c, d = ink
                rect = (x+a, y+b, x+c, y+d)
                dest = rect[:2] if i == 7 else (w-rect[2], rect[1])
                mask = diff.crop(rect).convert('L').point(lambda p: 255 if p else 0)
                result.paste(artwork.crop(rect), dest, mask)
            if i != 7:
                fields[i] = {**f, 'x': round(1-f['x']-f['w'], 9),
                             'align': 'right' if f['align']=='left' else 'left'}
        artwork = result
    artwork.save(texdir / (sid + '.png'))
    blank.save(texdir / (sid + '_blank.png'))

root = Path(__file__).resolve().parents[1]
study = root / 'docs/jr-station-study'
assets = root / 'src/main/resources/assets/railxomiyaplus'
data = root / 'src/main/resources/data/railxomiyaplus'
catalog = json.loads((study / 'assets/catalog.js').read_text('utf8').split(';\nconst refs = ')[0].removeprefix('const catalog = '))
names = ['Station Name Sign','Freestanding Station Name Sign','Platform Direction Sign','Exit Sign','Transfer Sign','Ticket Gate Sign','Accessible Route Sign','Boarding Position Sign','Boarding Position Marking','Queue Arrows','4-Car Stop Marker','6-Car Stop Marker','8-Car Stop Marker','Tubular Platform Railing','Vertical Picket Railing','Stairwell Railing','Maintenance Gate','Platform Bench','Priority Seats','Leaning Rail','Waiting Room','Platform Departure Board','Concourse Departure Board','Platform Loudspeaker','Ticket Gate','Wide Ticket Gate','Staffed Gate Booth']
corners = {'north':[1,0,2,3],'east':[5,1,3,7],'south':[4,5,7,6],'west':[0,4,6,2],'up':[6,7,3,2],'down':[0,1,5,4]}
board_ids = {'departure':'platform_departure_board','concourse':'concourse_departure_board'}
def write(path, obj):
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(json.dumps(obj, ensure_ascii=False, separators=(',',':'))+'\n','utf8')
def rotated(v,origin,angles):
    x,y,z=[a-b for a,b in zip(v,origin)]
    rx,ry,rz=map(math.radians,angles)
    y,z=y*math.cos(rx)-z*math.sin(rx),y*math.sin(rx)+z*math.cos(rx)
    x,z=x*math.cos(ry)+z*math.sin(ry),-x*math.sin(ry)+z*math.cos(ry)
    x,y=x*math.cos(rz)-y*math.sin(rz),x*math.sin(rz)+y*math.cos(rz)
    return [round((p+o)/16,7) for p,o in zip((x,y,z),origin)]
langs={k:json.loads((assets/'lang'/(k+'.json')).read_text('utf8')) for k in ('en_us','zh_cn')}
assert len(names)==len(catalog)==27
for (key,m),name in zip(catalog.items(),names):
    if key in ('tube-rail','picket-rail'):continue
    id=board_ids.get(key,'jr_'+key.replace('-','_'))
    bb=json.loads((study/'models'/(key+'.bbmodel')).read_text('utf8'))
    atlas=Image.open(io.BytesIO(base64.b64decode(bb['textures'][0]['source'].split(',')[1]))).convert('RGBA')
    texdir=assets/'textures/fixture'/key
    texdir.mkdir(parents=True,exist_ok=True)
    # Compact fixed material atlas. Text is kept in separate sprites at native resolution.
    extra=[f['uv'] for c,e in zip(m['cubes'],bb['elements']) for face,f in e['faces'].items() if f['texture'] is not None and c['paint'].get(face,'')+'_'+face not in m['art']]
    W,H=[2**math.ceil(math.log2(max(2, max(uv[n] for uv in extra)+1))) for n in (2,3)]
    atlas.crop((0,0,W,H)).save(texdir/'body.png')
    slots={}
    for sid,slot in m['art'].items():
        atlas.crop(slot['uv']).save(texdir/(sid+'.png'))
        (texdir/(sid+'_blank.png')).write_bytes(base64.b64decode(slot['background'].split(',')[1]))
        slots[sid]=list(slot['fields'])
        if key in ('station','station-post'):
            station_face(texdir, sid, slots[sid])
    faces=[]; boxes=[]
    for c,e in zip(m['cubes'],bb['elements']):
        pts=[rotated([e['to' if j&(1<<ax) else 'from'][ax] for ax in range(3)], e['origin'],e.get('rotation',[0,0,0])) for j in range(8)]
        group=c['group']
        if group=='flap':group='flap_left' if pts[0][0]<0 else 'flap_right'
        boxes.append(dict(lo=[min(v[i] for v in pts) for i in range(3)],hi=[max(v[i] for v in pts) for i in range(3)],group=group))
        for side,f in e['faces'].items():
            if f['texture'] is None:continue
            slot=c['paint'].get(side,'')+'_'+side
            u,v,U,V=f['uv'];uv=[u/W,v/H,U/W,V/H]
            if slot in slots:uv=[0,0,1,1]
            else:slot='body'
            faces.append(dict(xyz=sum([pts[i] for i in corners[side]],[]),uv=uv,slot=slot,glass=c['mat']=='glass',group=group))
    if key in board_ids:
        # Matching metal hardware for the existing wall and freestanding mount options.
        for group,lo,hi in [('post_mount',[-.8,-6.72,-.8],[.8,0,.8]),('wall_mount',[-7,5,1.62],[7,6.4,2.72])]:
            pts=[[round((hi if j & (1<<ax) else lo)[ax]/16,6) for ax in range(3)] for j in range(8)]
            boxes.append(dict(lo=pts[0],hi=pts[7],group=group))
            for order in corners.values():
                faces.append(dict(xyz=sum([pts[i] for i in order],[]),uv=[2/W,2/H,3/W,3/H],slot='body',glass=False,group=group))
    # Combine fittings in model space, before transforming the installed device.
    # Keep passages, suspended signs and moving leaves separate.
    hulls={}
    for b in boxes:
        lo,hi=b['lo'],b['hi']
        x,y,z=[8*(a+c) for a,c in zip(lo,hi)]
        group=b['group']; part=group
        if group=='mount' or key in ('gate','wide-gate','service-gate') and group=='body':
            part=(group,x>0)
        elif key in ('bench','priority'):
            part='back' if z>2 and y>7 else 'seat'
        elif key=='station-post':
            part='panel' if hi[0]-lo[0]>.6 else ('post',x>0)
        elif key.startswith('stop') or key=='perch':
            part='panel' if hi[0]-lo[0]>.25 else ('post',x>0)
        elif key=='stair-rail':
            part='back' if hi[0]-lo[0]>.7 else ('side',x>0)
        elif key=='shelter':
            if lo[1]>=30.5/16:part='roof'
            elif hi[1]<=.71/16:part='floor'
            elif abs(x)>=19.8:part=('side',x>0)
            elif z<-10:
                part='rear-wall' if x<0 else 'entrance-sign'
                if part=='entrance-sign':group='entrance_sign'
            elif z>10:part='front'
            else:part='bench'
        elif key=='booth':
            part='counter' if y<16 else 'window'
        elif group in ('header','display'):
            part='body'
        elif group=='hinge':
            part=('body',False)
        elif group=='body' and key in ('station','platform-number','transfer','gate-sign','door-overhead','departure','concourse'):
            part='body'
        if part not in hulls:hulls[part]=dict(lo=lo.copy(),hi=hi.copy(),group=group)
        else:
            h=hulls[part];h['lo']=list(map(min,h['lo'],lo));h['hi']=list(map(max,h['hi'],hi))
    write(assets/'fixtures'/(key+'.json'),dict(slots=slots,faces=faces,boxes=boxes,collision=list(hulls.values())))
    textures={'particle':'railxomiyaplus:fixture/'+key+'/body',**{s:'railxomiyaplus:fixture/'+key+'/'+s for s in ['body',*slots]}}
    stem='jr_fixture/'+key
    model=dict(parent='minecraft:block/block',loader='railxomiyaplus:jr_fixture',fixture=key,textures=textures)
    write(assets/'models/block'/(stem+'.json'),model)
    write(assets/'blockstates'/(id+'.json'),{'variants':{'':{'model':'railxomiyaplus:block/'+stem}}})
    item=dict(model,item=True,display=dict(gui=dict(rotation=[18,150,0],scale=[1.08]*3)))
    if any(f['glass'] for f in faces):
        item=dict(parent='minecraft:block/block',loader='neoforge:composite',textures=textures,display=item['display'],
                  children={'body':dict(model,item=True,render_type='minecraft:cutout'),'glass':dict(model,item=True,glass=True,render_type='minecraft:translucent')},
                  item_render_order=['body','glass'])
    write(assets/'models/item'/(id+'.json'),item)
    if key not in board_ids:
        for lang,title in [('en_us',name),('zh_cn',m['title'].split(' · ')[0] if key!='station-post' else '双立柱站名牌')]:langs[lang]['block.railxomiyaplus.'+id]=title
        loot=(data/'loot_table/blocks/platform_departure_board.json').read_text('utf8').replace('platform_departure_board',id)
        (data/'loot_table/blocks'/(id+'.json')).write_text(loot,'utf8')
for lang,values in langs.items():
    (assets/'lang'/(lang+'.json')).write_text(json.dumps(values,indent=2,ensure_ascii=False)+'\n','utf8')
