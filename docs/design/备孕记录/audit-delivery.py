"""Validate design delivery artifacts and refresh the local review index."""
from pathlib import Path
import ast
import hashlib
import html
import json
from PIL import Image, ImageDraw, ImageFont

base=Path(__file__).parent
result=json.loads((base/'ardot-result.json').read_text(encoding='utf-8-sig'))
spec=json.loads((base/'screens.json').read_text(encoding='utf-8'))
native=json.loads((base/'native-nodes.json').read_text(encoding='utf-8'))
assert len(result['screens'])==len(spec)==56
assert {x['id'] for x in result['screens']}=={x['id'] for x in spec}
assert len(native['nodes'])==59
assert not [x for x in result['prototype'] if x.get('error')]
assert not json.loads((base/'layout-checks.json').read_text())['issues']
ast.parse((base/'build-spec.py').read_text(encoding='utf-8'))
items=result['screens']+result['viewports']+[dict(id='FLOW',nodeId=result['flowNodeId'],title='交互流程索引')]
assert {x['id'] for x in items}=={p.stem for p in (base/'screens').glob('*.png')}
manifest=[]
for item in items:
    path=base/'screens'/(item['id']+'.png')
    with Image.open(path) as image: image.verify()
    with Image.open(path) as image: width,height=image.size
    if 'width' in item: assert (width,height)==(round(item['width']),round(item['height']))
    manifest.append(dict(file='screens/'+path.name,width=width,height=height,sha256=hashlib.sha256(path.read_bytes()).hexdigest()))
(base/'image-manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')

def flatten(node):
    yield node
    for child in node.get('children',[]): yield from flatten(child)
expected=[]
for root in native['nodes']:
    payload='\n'.join(n['id']+'\t'+n['type']+'\t'+n['name']+'\t'+n.get('characters','') for n in flatten(root))
    expected.append(dict(id=root['id'],width=root['width'],height=root['height'],hash=hashlib.sha256(payload.encode()).hexdigest()))
(base/'readback-expectations.json').write_text(json.dumps(expected,separators=(',',':')),encoding='utf-8')

cards=[]
for item in items:
    title=html.escape(item['id']+' · '+item.get('title','横屏视口'))
    url='https://ardot.tencent.com/file/737849992357132?node_id='+item['nodeId'].replace(':','%3A')
    cards.append(f'<article data-name="{title}"><h2>{title}</h2><a href="{url}">在Ardot查看</a><a href="screens/{item["id"]}.png"><img loading="lazy" src="screens/{item["id"]}.png" alt="{title}"></a></article>')
gallery=base/'review.html'
page=gallery.read_text(encoding='utf-8')
page=page.split('<main>')[0]+'<main>'+''.join(cards)+'</main>'+page.split('</main>')[1]
gallery.write_text(page,encoding='utf-8')
font=ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',16)
paths=[base/'screens'/(x['id']+'.png') for x in result['screens']]
for start in range(0,len(paths),7):
    batch=paths[start:start+7];sheet=Image.new('RGB',(224*len(batch),740),'#dce3db');draw=ImageDraw.Draw(sheet)
    for index,path in enumerate(batch):
        image=Image.open(path).convert('RGBA');background=Image.new('RGBA',image.size,'#f7f8f3');background.alpha_composite(image)
        image=background.convert('RGB');image.thumbnail((208,696));sheet.paste(image,(index*224+8,34));draw.text((index*224+8,7),path.stem,font=font,fill='#233d33')
    sheet.save(base/'review'/f'contact-{start//7+1:02}.png')
print(json.dumps(dict(screens=56,images=len(manifest),rootNodes=len(expected),mappedTargets=len(result['prototype'])),ensure_ascii=False))
