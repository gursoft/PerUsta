import random, math, sys, os
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

FONTS = {
 'poppins': '/usr/share/fonts/truetype/google-fonts/Poppins-Bold.ttf',
 'inter':   '/usr/share/fonts/opentype/inter/Inter-ExtraBold.otf',
 'freeserif': '/usr/share/fonts/truetype/freefont/FreeSerifBold.ttf',
 'freesans': '/usr/share/fonts/truetype/freefont/FreeSansBold.ttf',
}
INK = {0:(196,32,38), 1:(226,142,22), 2:(24,62,160), 3:(34,34,38)}   # kırmızı, sarı(turuncu), mavi, siyah
OUT = sys.argv[1] if len(sys.argv) > 1 else 'synth'

def tile_img(color, number, fake, font, S, face, rng):
    """Ön yüz: S px yüksekliğinde (genişlik 0.74*S) yuvarlak köşeli fildişi taş."""
    W = int(S*0.74); H = S
    im = Image.new('RGBA', (W, H), (0,0,0,0))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([0,0,W-1,H-1], radius=int(S*0.09), fill=face+(255,))
    # hafif yüzey gradyanı
    arr = np.array(im).astype(np.float32)
    yy = np.linspace(1.0, 0.94, H)[:,None,None]
    arr[...,:3] *= yy
    im = Image.fromarray(np.clip(arr,0,255).astype(np.uint8), 'RGBA')
    d = ImageDraw.Draw(im)
    ink = INK[color] if color >= 0 else (30,110,60)
    if fake:
        cx, cy = W/2, H*0.46
        r = W*0.30
        pts = []
        for i in range(10):
            ang = -math.pi/2 + i*math.pi/5
            rr = r if i%2==0 else r*0.45
            pts.append((cx+rr*math.cos(ang), cy+rr*math.sin(ang)))
        d.polygon(pts, fill=ink)
        d.ellipse([cx-W*0.34, cy-W*0.34, cx+W*0.34, cy+W*0.34], outline=ink, width=max(2,int(S*0.035)))
    else:
        txt = str(number)
        size = int(S*0.46)
        f = ImageFont.truetype(font, size)
        bb = d.textbbox((0,0), txt, font=f)
        tw, th = bb[2]-bb[0], bb[3]-bb[1]
        # iki haneli sayılarda genişlik sınırı
        if tw > W*0.80:
            size = int(size * W*0.80/tw); f = ImageFont.truetype(font, size); bb = d.textbbox((0,0), txt, font=f)
            tw, th = bb[2]-bb[0], bb[3]-bb[1]
        d.text(((W-tw)/2 - bb[0], H*0.40 - th/2 - bb[1]), txt, font=f, fill=ink)
    if not fake:
        r = S*0.055
        cx, cy = W/2, H*0.76
        d.ellipse([cx-r,cy-r,cx+r,cy+r], outline=ink, width=max(2,int(S*0.022)))
    return im

def make(idx, seed, rack, fontname, gap, tilt, persp, light, noise, tiles_per_row=(11,11), shadow=0.0, rows_gap=1.0):
    rng = random.Random(seed)
    Wc, Hc = 1800, 1400
    S = 120                                  # taş yüksekliği (düz kanvas)
    TW = int(S*0.74)
    # arka plan ve ıstaka
    bg = {'dark':(40,70,55), 'wood':(120,80,50), 'cream':(214,200,170), 'blue':(35,60,100)}[rack[0]]
    canvas = Image.new('RGB', (Wc, Hc), bg)
    d = ImageDraw.Draw(canvas)
    # masa dokusu
    arr = np.array(canvas).astype(np.float32)
    arr += np.random.RandomState(seed).normal(0, 4, arr.shape)
    canvas = Image.fromarray(np.clip(arr,0,255).astype(np.uint8))
    d = ImageDraw.Draw(canvas)
    rack_col = rack[1]
    n1, n2 = tiles_per_row
    rowW = max(n1, n2)*(TW+gap) + 80
    x0 = (Wc - rowW)//2
    ytop = 300
    rowH = S + 70
    # ıstaka gövdesi: iki sıra
    for r in range(2):
        y = ytop + r*(S + int(60*rows_gap) + 10)
        d.rectangle([x0, y+S-22, x0+rowW, y+S+40], fill=rack_col)     # taş oturma çıtası
        d.rectangle([x0-30, y-20, x0, y+S+40], fill=rack_col)
        d.rectangle([x0+rowW, y-20, x0+rowW+30, y+S+40], fill=rack_col)
    # arkalık
    d.rectangle([x0-30, ytop-30, x0+rowW+30, ytop+2*S+int(60*rows_gap)+80], outline=rack_col, width=6)
    face = (rng.randint(228,240), rng.randint(220,232), rng.randint(196,212))
    truth = []
    cols = list(range(4))
    allt = []
    for r, n in enumerate((n1, n2)):
        y = ytop + r*(S + int(60*rows_gap) + 10)
        xs = x0 + 40
        for c in range(n):
            if rng.random() < 0.06:
                color, number, fake = -1, 0, True
            else:
                color, number, fake = rng.randint(0,3), rng.randint(1,13), False
            ti = tile_img(color, number, fake, FONTS[fontname], S, face, rng)
            # gölge
            if shadow > 0:
                sh = Image.new('RGBA', ti.size, (0,0,0,0))
                ImageDraw.Draw(sh).rounded_rectangle([0,0,ti.size[0]-1,ti.size[1]-1], radius=10, fill=(0,0,0,int(120*shadow)))
                canvas.paste(sh, (int(xs+4), y+6), sh)
            canvas.paste(ti, (int(xs), y), ti)
            truth.append((r, c, color, number, fake))
            xs += TW + gap
    # ışık gradyanı
    arr = np.array(canvas).astype(np.float32)
    h, w = arr.shape[:2]
    gx = np.linspace(1.0 - light, 1.0 + light*0.3, w)[None,:,None]
    gy = np.linspace(1.0 + light*0.2, 1.0 - light*0.5, h)[:,None,None]
    arr *= gx*gy
    # renk sapması (sıcak ışık)
    cast = {'warm':(1.06,1.0,0.88), 'none':(1,1,1), 'cool':(0.92,1.0,1.08)}[rack[2]]
    for k in range(3): arr[...,k] *= cast[k]
    canvas = Image.fromarray(np.clip(arr,0,255).astype(np.uint8))
    # perspektif + döndürme
    if persp > 0:
        a = persp
        src = [(0,0),(Wc,0),(Wc,Hc),(0,Hc)]
        dst = [(Wc*a*0.8, Hc*a*0.3),(Wc*(1-a*0.5), Hc*a*0.0),(Wc*(1-a*0.2), Hc),(Wc*a*0.3, Hc*(1-a*0.1))]
        # PIL: çıktı->girdi katsayıları
        def coeffs(pa, pb):
            M=[]
            for p1,p2 in zip(pa,pb):
                M.append([p1[0],p1[1],1,0,0,0,-p2[0]*p1[0],-p2[0]*p1[1]])
                M.append([0,0,0,p1[0],p1[1],1,-p2[1]*p1[0],-p2[1]*p1[1]])
            A=np.array(M,dtype=np.float64); B=np.array(pb).reshape(8)
            return np.linalg.solve(A,B)
        canvas = canvas.transform((Wc,Hc), Image.PERSPECTIVE, coeffs(dst, src), Image.BICUBIC, fillcolor=bg)
    if tilt:
        canvas = canvas.rotate(tilt, resample=Image.BICUBIC, fillcolor=bg)
    canvas = canvas.filter(ImageFilter.GaussianBlur(0.9))
    arr = np.array(canvas).astype(np.float32)
    arr += np.random.RandomState(seed+1).normal(0, noise, arr.shape)
    canvas = Image.fromarray(np.clip(arr,0,255).astype(np.uint8))
    canvas = canvas.resize((1400, int(1400*Hc/Wc)), Image.LANCZOS)
    name = f'{OUT}/s{idx:02d}'
    canvas.save(name + '.png')
    with open(name + '.txt', 'w') as fh:
        for r,c,color,number,fake in truth:
            fh.write(f'{r} {c} {"F" if fake else "RYBK"[color]+str(number)}\n')

os.makedirs(OUT, exist_ok=True)
cfgs = [
 # rack(bg, rack_col, cast), font, gap, tilt, persp, light, noise, rows
 (('dark',(105,70,45),'none'), 'poppins', 2, 0, 0.0, 0.10, 3.0),
 (('wood',(150,100,60),'warm'), 'inter', 2, 3, 0.0, 0.18, 4.0),
 (('cream',(200,170,125),'none'), 'freeserif', 2, -4, 0.0, 0.15, 3.0),
 (('dark',(180,150,110),'cool'), 'freesans', 3, 0, 0.04, 0.20, 4.0),
 (('blue',(120,85,55),'warm'), 'poppins', 1, 5, 0.03, 0.25, 5.0),
 (('wood',(90,60,40),'none'), 'inter', 2, -2, 0.05, 0.12, 3.0),
 (('cream',(215,200,170),'none'), 'poppins', 2, 2, 0.0, 0.10, 3.0),   # krem ıstaka (zor)
 (('dark',(60,45,35),'warm'), 'freeserif', 2, 7, 0.04, 0.30, 5.0),
]
for i, (rack, font, gap, tilt, persp, light, noise) in enumerate(cfgs):
    make(i, 100+i+int(os.environ.get('SEEDOFF','0')), rack, font, gap, tilt, persp, light, noise, tiles_per_row=(11,10) if i%2==0 else (11,11), shadow=0.6)
print('done')
