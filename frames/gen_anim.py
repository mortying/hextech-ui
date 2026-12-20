# -*- coding: utf-8 -*-
"""
夯级卡面「末地传送门星空」动画帧生成器。
生成 8 帧 380x452 透明底卡面，边框星空粒子逐帧向上滚动 + 亮度闪烁，
代码按时间循环切帧即可实现流动效果。

版式/配色与 gen_frames3.py 的 ultimate 档完全一致，只把静态星空换成滚动帧。
"""
import os
import random
from PIL import Image, ImageDraw, ImageFilter

W, H = 380, 452
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, 'anim_out')
os.makedirs(OUT, exist_ok=True)

BORDER = 22
RADIUS = 12
BANNER_X, BANNER_Y, BANNER_W, BANNER_H = BORDER + 10, BORDER + 8, W - (BORDER + 10) * 2, 28
NAME_Y, NAME_H = BANNER_Y + BANNER_H + 6, 40
ART_X, ART_Y = BORDER + 14, NAME_Y + NAME_H + 4
ART_W, ART_H = W - (BORDER + 14) * 2, 150
CAT_Y, CAT_H = ART_Y + ART_H + 8, 26
DESC_X, DESC_Y = BORDER + 10, CAT_Y + CAT_H + 4
DESC_W, DESC_H = W - (BORDER + 10) * 2, H - DESC_Y - BORDER - 8
DESC_R = 8

# ultimate 配色（与 gen_frames3.py 一致）
BANNER_BG = (10, 20, 20)
BANNER_EDGE = (130, 235, 205)
INNER = (10, 18, 18)
ART_BG = (7, 13, 14)
DESC_BG = (14, 26, 26)
DESC_EDGE = (95, 200, 175)
GLOW = (90, 220, 190)
GLOW_R, GLOW_S = 7, 0.45

FRAMES = 8
STEP = 32  # 每帧向上滚动像素（2x坐标）；8帧×32=256 = 纹理周期，无缝循环


def new_layer():
    return Image.new('RGBA', (W, H), (0, 0, 0, 0))


def rmask(w, h, r):
    m = Image.new('L', (w, h), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, w - 1, h - 1], radius=r, fill=255)
    return m


def load_star():
    im = Image.open(os.path.join(HERE, 'realtex', 'end_portal_teal.png')).convert('RGBA')
    assert im.size == (256, 256), im.size
    return im


def make_star_bg(frame):
    """把 256 星空纹理平铺成大图，按帧向上偏移裁 380x452，并做亮度闪烁"""
    star = load_star()
    big = Image.new('RGBA', (512, 768), (0, 0, 0, 255))
    for y in range(0, 768, 256):
        for x in range(0, 512, 256):
            big.paste(star, (x, y))
    oy = frame * STEP
    crop = big.crop((66, oy + 50, 66 + W, oy + 50 + H))
    # 闪烁：每帧整体粒子亮度微幅波动
    rng = random.Random(frame * 977)
    flick = 0.78 + 0.22 * rng.random()
    px = crop.load()
    for y in range(H):
        for x in range(W):
            r, g, b, a = px[x, y]
            px[x, y] = (int(r * flick), int(g * flick), int(b * flick), a)
    return crop


def add_glow(img, color, radius, strength):
    alpha = img.split()[3]
    expanded = alpha.filter(ImageFilter.MaxFilter(radius * 2 + 1))
    blurred = expanded.filter(ImageFilter.GaussianBlur(radius))
    limit = Image.new('L', img.size, 0)
    ImageDraw.Draw(limit).rounded_rectangle([3, 3, W - 4, H - 4], radius=RADIUS + radius, fill=255)
    halo = Image.new('L', img.size, 0)
    halo.paste(blurred, (0, 0), limit)
    glow = Image.new('RGBA', img.size, color + (0,))
    glow.putalpha(halo.point(lambda v: int(v * strength)))
    return Image.alpha_composite(glow, img)


def build_frame(frame):
    canvas = new_layer()
    canvas.paste(make_star_bg(frame), (0, 0), rmask(W, H, RADIUS))

    # 边框立体感
    shade = new_layer(); d = ImageDraw.Draw(shade)
    d.rounded_rectangle([0, 0, W - 1, H - 1], radius=RADIUS, outline=(0, 0, 0, 190), width=4)
    d.rounded_rectangle([5, 5, W - 6, H - 6], radius=RADIUS - 3, outline=(255, 255, 255, 70), width=2)
    d.rounded_rectangle([BORDER - 3, BORDER - 3, W - BORDER + 2, H - BORDER + 2],
                        radius=max(RADIUS - 6, 3), outline=(0, 0, 0, 170), width=3)
    canvas = Image.alpha_composite(canvas, shade)

    # 内部底（盖住中央粒子，只边框露星空）
    inner = new_layer(); iw, ih = W - BORDER * 2, H - BORDER * 2
    inner.paste(Image.new('RGBA', (iw, ih), INNER + (240,)),
                (BORDER, BORDER), rmask(iw, ih, max(RADIUS - 6, 3)))
    canvas = Image.alpha_composite(canvas, inner)

    # 横幅
    layer = new_layer(); d = ImageDraw.Draw(layer)
    d.rounded_rectangle([BANNER_X, BANNER_Y, BANNER_X + BANNER_W, BANNER_Y + BANNER_H],
                        radius=6, fill=BANNER_BG + (248,), outline=BANNER_EDGE + (255,), width=2)
    canvas = Image.alpha_composite(canvas, layer)

    # 卡名分隔线
    layer = new_layer(); d = ImageDraw.Draw(layer)
    d.line([ART_X, NAME_Y + NAME_H, ART_X + ART_W, NAME_Y + NAME_H], fill=DESC_EDGE + (120,), width=1)
    canvas = Image.alpha_composite(canvas, layer)

    # 插画区
    layer = new_layer(); d = ImageDraw.Draw(layer)
    d.rounded_rectangle([ART_X, ART_Y, ART_X + ART_W, ART_Y + ART_H], radius=6,
                        fill=ART_BG + (252,), outline=DESC_EDGE + (210,), width=2)
    canvas = Image.alpha_composite(canvas, layer)

    # 描述框
    layer = new_layer(); d = ImageDraw.Draw(layer)
    d.rounded_rectangle([DESC_X, DESC_Y, DESC_X + DESC_W, DESC_Y + DESC_H], radius=DESC_R,
                        fill=DESC_BG + (246,), outline=DESC_EDGE + (235,), width=2)
    canvas = Image.alpha_composite(canvas, layer)

    # 外发光 + 四角强制透明
    canvas = add_glow(canvas, GLOW, GLOW_R, GLOW_S)
    corner = Image.new('L', (W, H), 0)
    ImageDraw.Draw(corner).rounded_rectangle([1, 1, W - 2, H - 2], radius=RADIUS + 2, fill=255)
    r, g, b, a = canvas.split()
    canvas = Image.merge('RGBA', (r, g, b, Image.composite(a, Image.new('L', (W, H), 0), corner)))
    return canvas


for f in range(FRAMES):
    img = build_frame(f)
    path = os.path.join(OUT, 'card_ultimate_%d.png' % f)
    img.save(path)
    px = img.load()
    corners = [px[0, 0][3], px[W - 1, 0][3], px[0, H - 1][3], px[W - 1, H - 1][3]]
    print('frame %d: %s 四角=%s' % (f, os.path.basename(path), corners))

# 预览：8帧横排（看粒子是否在动）
strip = Image.new('RGB', (W // 2 * FRAMES + 10, H // 2 + 8), (20, 20, 24))
for f in range(FRAMES):
    im = Image.open(os.path.join(OUT, 'card_ultimate_%d.png' % f)).convert('RGBA')
    strip.paste(im.resize((W // 2, H // 2), Image.NEAREST), (f * (W // 2) + 5, 4), im.resize((W // 2, H // 2), Image.NEAREST))
strip.save(os.path.join(HERE, 'anim_preview.png'))
print('预览 anim_preview.png 完成')
