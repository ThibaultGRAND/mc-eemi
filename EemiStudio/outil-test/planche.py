"""Planche de progression d'un studio : assemble les 4 rendus etape_0..3.png d'un dossier en une image 2 x 2.
usage : python -I planche.py <dossier> <sortie.png>"""
import os
import sys

from PIL import Image, ImageDraw, ImageFont

src, dst = sys.argv[1], sys.argv[2]
LABELS = ['1. Le garage (au départ)', '2. Les bureaux (achat 9)', '3. Mi-parcours (achat 20)', '4. Studio complet (achat 33)']
ims = [Image.open(os.path.join(src, f'etape_{k}.png')) for k in range(4)]
cw = max(i.width for i in ims)
ch = max(i.height for i in ims) + 30
out = Image.new('RGB', (cw * 2, ch * 2), (170, 200, 235))
d = ImageDraw.Draw(out)
try:
    font = ImageFont.truetype('arial.ttf', 18)
except OSError:
    font = ImageFont.load_default()
for k, im in enumerate(ims):
    x, y = (k % 2) * cw, (k // 2) * ch
    out.paste(im, (x + (cw - im.width) // 2, y + 30))
    d.text((x + 10, y + 6), LABELS[k], fill=(10, 10, 30), font=font)
out.save(dst)
print(dst, out.size)
