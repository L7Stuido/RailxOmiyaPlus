from pathlib import Path
import json,copy
root=Path(__file__).resolve().parents[1]
src=root.parents[1]/'docs/research/platform-door-prototype/platform-screen-door-demo.bbmodel'
base=json.loads(src.read_text(encoding='utf-8'))
dst=root/'src/main/resources/assets/railxomiyaplus/platform_doors'
dst.mkdir(parents=True,exist_ok=True)
for kind in ['end','middle']:
    m=copy.deepcopy(base)
    m['name']='Omiya platform '+kind+' door'
    m['omiya_anchor']=[0,0,0]
    for e in m['elements']:
        if 'indicator' in e['name']:
            e['name']='warning_light_emissive';e['emissive']=True;e['collision']=False
        if any(s in e['name'] for s in ['warning','service_panel','cap']):e['collision']=False
    if kind=='middle':
        # Identical 6 m pitch, continuous upper rail; change end posts to the neutral steel panel.
        for e in m['elements']:
            if e['name'] in ['fixed_A_post','fixed_C_post']:
                for f in e['faces'].values():f['uv']=[2,2,14,14]
    (dst/(kind+'.bbmodel')).write_text(json.dumps(m,ensure_ascii=False,indent=2),encoding='utf-8')
res=root/'src/main/resources'
for language in ['zh_cn','en_us']:
    p=res/f'assets/railxomiyaplus/lang/{language}.json'
    d=json.loads(p.read_text(encoding='utf-8-sig'))
    d.update({'item.railxomiyaplus.platform_screen_door':'屏蔽门布置工具' if language=='zh_cn' else 'Platform Screen Door Tool',
              'railxomiyaplus.doors.help':'右键站台节点：布置门组、导入模型/音频；红石高开低关。' if language=='zh_cn' else 'Use on a platform node to configure doors and import assets. Redstone high opens.'})
    p.write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
p=res/'assets/railxomiyaplus/models/item/platform_screen_door.json'
p.write_text(json.dumps({'parent':'minecraft:item/generated','textures':{'layer0':'railxomiyaplus:item/platform_screen_door'}}),encoding='utf-8')
try:
    from PIL import Image,ImageDraw
    p=res/'assets/railxomiyaplus/textures/item/platform_screen_door.png';p.parent.mkdir(parents=True,exist_ok=True)
    im=Image.new('RGBA',(32,32));d=ImageDraw.Draw(im)
    d.rectangle((2,7,29,27),fill=(45,65,76,255));d.rectangle((4,9,27,25),fill=(72,175,198,210))
    d.rectangle((13,8,18,26),fill=(183,196,204,255));d.rectangle((2,5,29,8),fill=(200,208,214,255))
    d.rectangle((10,5,21,7),fill=(248,191,53,255));d.line((3,17,28,17),fill=(255,218,84,255),width=2);im.save(p)
except ImportError:raise
recipe={'type':'minecraft:crafting_shaped','pattern':['IGI',' R ',' I '],
    'key':{'I':{'item':'minecraft:iron_ingot'},'G':{'item':'minecraft:glass'},'R':{'item':'minecraft:redstone'}},
    'result':{'id':'railxomiyaplus:platform_screen_door','count':1}}
(res/'data/railxomiyaplus/recipe/platform_screen_door.json').write_text(json.dumps(recipe,indent=2),encoding='utf-8')

