from pathlib import Path
from PIL import Image,ImageDraw
import numpy as np,csv
R=Path(__file__).parent
VS=['1.20.1','1.20.5','1.20.6','1.21','1.21.1','1.21.3','1.21.4','1.21.5','1.21.6','1.21.7','1.21.8','1.21.9','1.21.10','1.21.11','26.1.1','26.1.2','26.2','26.3','26.4','26.4.1']
def mask(p,box):
 a=np.array(Image.open(p).convert('RGB')).astype('int16');x1,y1,x2,y2=box;a=a[y1:y2,x1:x2]
 return (a.max(2)-a.min(2)<=8)&(a.mean(2)>=85)&(a.mean(2)<=200)
def iou(a,b):return float((a&b).sum()/max(1,(a|b).sum()))
rows=[]
for phase,box in [('02-snowman',(420,145,531,381)),('03-carry',(437,190,525,266))]:
 ref=mask(R/'visual/1.21.1/screenshots'/f'{phase}.png',box)
 for v in VS:
  p=R/'visual'/v/'screenshots'/f'{phase}.png'
  if not p.exists():continue
  rows.append((v,phase,round(iou(mask(p,box),ref),6)))
with (R/'visual-comparison.csv').open('w',newline='') as f:
 w=csv.writer(f);w.writerow(['Minecraft','scene','shaded_snow_mask_IoU_to_1.21.1']);w.writerows(rows)
for phase in ('01-ground','02-snowman','03-carry','04-normal','05-flight'):
 vals=[(v,R/'visual'/v/'screenshots'/f'{phase}.png') for v in VS if (R/'visual'/v/'screenshots'/f'{phase}.png').exists()]
 if not vals:continue
 out=Image.new('RGB',(480*4,290*((len(vals)+3)//4)),(24,24,24));d=ImageDraw.Draw(out)
 for i,(v,p) in enumerate(vals):
  im=Image.open(p).convert('RGB');im.thumbnail((480,270));x=i%4*480;y=i//4*290;out.paste(im,(x,y+20));d.text((x+10,y+3),v,fill='white')
 out.save(R/f'inspect-{phase}.jpg',quality=90)
 print(phase,len(vals))
for phase in ('02-snowman','03-carry'):
 a=[r[2] for r in rows if r[1]==phase];print(phase,'mask min IoU',min(a),len(a))
