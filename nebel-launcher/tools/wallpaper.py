"""Erzeugt das Hintergrundbild (Nebelwald) komplett rechnerisch, ohne fremde Fotos."""
import sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

W, H = 1440, 3120
rng = np.random.default_rng(11)


def noise2(cx, cy):
    g = (rng.random((cy, cx)) * 255).astype(np.uint8)
    return np.asarray(Image.fromarray(g).resize((W, H), Image.BICUBIC), float) / 255


def fbm(cx, cy, octaves=5):
    out, amp, tot = 0, 1.0, 0
    for o in range(octaves):
        out = out + amp * noise2(cx * 2**o, cy * 2**o)
        tot += amp
        amp *= .5
    return out / tot


def noise1(x, cells):
    p = rng.random(cells + 2)
    t = x / W * cells
    i = t.astype(int)
    f = t - i
    f = f * f * (3 - 2 * f)
    return p[i] * (1 - f) + p[i + 1] * f


def mix(a, b, t):
    return a * (1 - t[..., None]) + np.asarray(b, float) * t[..., None]


def ss(a, b, v):
    t = np.clip((v - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


yy, xx = np.mgrid[0:H, 0:W].astype(float)
v, u = yy / H, xx / W

# Himmel: oben kuehles Blaugrau, unten rosiger Dunst
stops = [(0, (146, 166, 174)), (.22, (170, 188, 194)), (.42, (188, 201, 206)),
         (.65, (178, 186, 193)), (1, (150, 150, 160))]
img = np.stack([np.interp(v, [s[0] for s in stops], [s[1][c] for s in stops]) for c in range(3)], -1)
clouds = fbm(3, 9)
img = mix(img, (214, 224, 227), ss(.48, .75, clouds) * .75 * ss(.75, .2, v))
img = mix(img, (116, 138, 148), ss(.52, .3, clouds) * .5 * ss(.5, .05, v))


def conifer(d, x, base, h, r):
    """Tanne: gezackte Umrisslinie, jede Seite leicht zufaellig."""
    tiers = max(7, int(h / 9))
    left, right = [], []
    for i in range(tiers):
        t = (i + 1) / tiers
        y = base - h + h * t
        w = h * .2 * t**.85
        for side, s in ((left, -1), (right, 1)):
            reach = w * r.uniform(.65, 1.15)
            side.append((x + s * reach, y + h * .012))
            side.append((x + s * reach * .45, y - h * .004))
    d.polygon([(x, base - h * 1.04)] + right + left[::-1], fill=255)


def layer(img, base, amp, slope, color, alpha, depth, trees, blur, seed):
    """Bergruecken, der nach unten im Nebel verschwindet. slope hebt ihn nach rechts an."""
    r = np.random.default_rng(seed)
    x = np.arange(W, dtype=float)
    ridge = base - slope * (x / W) ** 1.6 - amp * (
        noise1(x, 3) + .5 * noise1(x, 7) + .22 * noise1(x, 19) + .08 * noise1(x, 60) - .9)
    ridge *= H
    m = Image.new('L', (W, H), 0)
    d = ImageDraw.Draw(m)
    d.polygon([(0, H)] + [(int(a), float(b)) for a, b in zip(x, ridge)] + [(W, H)], fill=255)
    if trees:
        size, step = trees
        px = 0.0
        while px < W:
            i = int(px)
            h = size * r.uniform(.45, 1.2)
            conifer(d, px, ridge[i] + size * .22, h, r)
            px += step * r.uniform(.4, 1.5)
    if blur:
        m = m.filter(ImageFilter.GaussianBlur(blur))
    a = np.asarray(m, float) / 255
    fade = np.clip(1 - (yy - ridge[None, :]) / (depth * H), 0, 1) ** 1.3
    wisps = .6 + .4 * ss(.35, .6, fbm(4, 14, 4))
    left = .10 + .90 * ss(.22, .85, u)          # links dichter Nebel, dort steht der Text
    return mix(img, color, a * fade * alpha * wisps * left)


img = layer(img, .475, .055, .055, (120, 134, 144), .75, .09, None, 2.5, 1)
img = layer(img, .545, .05, .05, (108, 118, 129), .80, .10, (26, 9), 1.5, 2)
img = layer(img, .640, .06, .075, (92, 97, 109), .88, .13, (58, 17), .9, 3)
img = mix(img, (206, 208, 214), ss(.45, .75, fbm(3, 8)) * .6 * ss(.60, .70, v) * ss(.86, .74, v))
img = layer(img, .815, .05, .06, (98, 98, 111), .85, .14, (165, 52), .8, 4)
img = mix(img, (190, 186, 195), ss(.42, .72, fbm(3, 7)) * .5 * ss(.80, .88, v))
img = layer(img, .985, .04, .05, (74, 72, 84), .92, .30, (270, 84), .6, 5)

# Haengende Zweige oben rechts
S = 2
br = Image.new('L', (W * S, 900 * S), 0)
bd = ImageDraw.Draw(br)
r = np.random.default_rng(8)


def needles(x, y, ang, length, width):
    n = int(length / 5)
    for i in range(n):
        t = i / n
        px, py = x + np.cos(ang) * length * t, y + np.sin(ang) * length * t
        reach = width * (1 - t) ** .6 * r.uniform(.6, 1.1)
        for s in (-1, 1):
            a = ang + s * r.uniform(.55, .95)
            bd.line([(px * S, py * S), ((px + np.cos(a) * reach) * S, (py + np.sin(a) * reach) * S)],
                    fill=255, width=int(5 * S))
    bd.line([(x * S, y * S), ((x + np.cos(ang) * length) * S, (y + np.sin(ang) * length) * S)],
            fill=255, width=4 * S)


def bough(x, y, ang, length, twig):
    pts = 9
    for i in range(pts):
        t = i / pts
        px, py = x + np.cos(ang) * length * t, y + np.sin(ang) * length * t
        for s in (-1, 1):
            needles(px, py, ang + s * r.uniform(.5, .8), twig * (1 - t * .75) * r.uniform(.7, 1.1), 26)
    needles(x, y, ang, length * 1.08, 24)


bough(955, -60, 1.62, 330, 120)
bough(1215, -70, 1.50, 260, 95)
bough(1500, 40, 2.45, 420, 170)
bough(1475, 220, 2.15, 400, 150)
br = br.resize((W, 900), Image.LANCZOS).filter(ImageFilter.GaussianBlur(1.6))
a = np.zeros((H, W))
a[:900] = np.asarray(br, float) / 255
img = mix(img, (82, 78, 86), a * .9)

img += rng.normal(0, 1.6, (H, W, 1))            # leichtes Korn gegen Farbstreifen
out = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
out.save(sys.argv[1], quality=88)
