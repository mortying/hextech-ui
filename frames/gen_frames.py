# -*- coding: utf-8 -*-
"""
海克斯速通 卡面边框贴图生成器 v2（26.3 Mod 接入版）

产出 4 张透明底 PNG（380x452 = 游戏卡位 190x226 的 2 倍）：
  card_common.png    普通·石头
  card_rare.png      稀有·钻石
  card_legendary.png 传说·熔岩
  card_ultimate.png  夯级·彩虹流光

版式依据用户认可的「五档成品」：
  厚材质边框 → 顶部稀有度横幅 → 卡名区 → 插画区 → 类别行 → 圆角描述框
  无消耗条 / 无装饰挂件 / 无横幅圆珠 / 无左侧彩色竖线
卡面内部留空，文字与插画由 Mod 代码绘制。
"""
import os
import random
import colorsys
from PIL import Image, ImageDraw, ImageFilter

W, H = 380, 452
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'out')
os.makedirs(OUT, exist_ok=True)

# ---- 版式（2x 像素）----
BORDER = 22                    # 材质边框厚度（加厚，贴合成品质感）
RADIUS = 12
BANNER_X = BORDER + 10
BANNER_Y = BORDER + 8
BANNER_W = W - (BORDER + 10) * 2
BANNER_H = 28
NAME_Y = BANNER_Y + BANNER_H + 6      # 卡名区（代码画卡名）
NAME_H = 40
ART_X = BORDER + 14
ART_Y = NAME_Y + NAME_H + 4
ART_W = W - (BORDER + 14) * 2
ART_H = 150
CAT_Y = ART_Y + ART_H + 8              # 类别行（代码画图标+黄字）
CAT_H = 26
DESC_X = BORDER + 10
DESC_Y = CAT_Y + CAT_H + 4
DESC_W = W - (BORDER + 10) * 2
DESC_H = H - DESC_Y - BORDER - 8
DESC_R = 8

random.seed(20261219)


def new_layer():
    return Image.new('RGBA', (W, H), (0, 0, 0, 0))


def rmask(w, h, r):
    m = Image.new('L', (w, h), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, w - 1, h - 1], radius=r, fill=255)
    return m


def tex_common(w, h):
    """石头：石砖块 + 缝隙 + 噪点"""
    img = Image.new('RGB', (w, h)); px = img.load()
    bw, bh = 26, 18
    for y in range(h):
        for x in range(w):
            row = y // bh
            off = (bw // 2) if row % 2 else 0
            bx = (x + off) % bw
            by = y % bh
            base = 104 + random.randint(-16, 16)
            if bx < 2 or by < 2:
                base -= 46                      # 砖缝
            elif bx < 4 or by < 4:
                base += 18                      # 高光边
            px[x, y] = (base, base, base + 3)
    return img


def tex_rare(w, h):
    """钻石：青蓝晶面 + 斜向高光"""
    img = Image.new('RGB', (w, h)); px = img.load()
    for y in range(h):
        for x in range(w):
            t = ((x - y) % 30) / 30.0
            r = int(34 + 60 * t); g = int(158 + 78 * t); b = int(200 + 50 * t)
            if (x - y) % 30 < 3:
                r, g, b = 226, 250, 255        # 高光棱线
            elif random.random() < 0.07:
                r, g, b = 190, 240, 252
            px[x, y] = (min(r, 255), min(g, 255), min(b, 255))
    return img


def tex_legendary(w, h):
    """熔岩：暗红岩石 + 橙黄发光裂纹"""
    img = Image.new('RGB', (w, h)); px = img.load()
    for y in range(h):
        for x in range(w):
            n = random.random()
            vein = ((x * 3 + y * 5) % 37) < 4 or ((x * 7 - y * 2) % 53) < 3
            if vein:
                px[x, y] = (255, random.randint(150, 226), random.randint(24, 86))
            elif n < 0.22:
                px[x, y] = (212, random.randint(58, 96), 18)
            else:
                v = random.randint(26, 58)
                px[x, y] = (v + 30, v + 4, v)
    return img


def tex_ultimate(w, h):
    """彩虹流光：色相沿边框周长流动（不是斜条纹）"""
    img = Image.new('RGB', (w, h)); px = img.load()
    cx, cy = w / 2.0, h / 2.0
    for y in range(h):
        for x in range(w):
            ang = (x - cx) / w * 2.0 + (y - cy) / h * 1.2
            hue = (ang * 0.9) % 1.0
            r, g, b = colorsys.hsv_to_rgb(hue, 0.66, 1.0)
            # 叠加流光高光带
            band = ((x + y) % 64) / 64.0
            if 0.42 < band < 0.58:
                r = min(r + 0.28, 1.0); g = min(g + 0.28, 1.0); b = min(b + 0.28, 1.0)
            px[x, y] = (int(r * 255), int(g * 255), int(b * 255))
    return img


TEX = {'common': tex_common, 'rare': tex_rare,
       'legendary': tex_legendary, 'ultimate': tex_ultimate}

THEMES = {
    'common': dict(banner=(54, 56, 62), banner_edge=(132, 134, 142),
                   inner=(19, 20, 25), art=(12, 13, 17), desc=(25, 26, 32), desc_edge=(96, 98, 108)),
    'rare': dict(banner=(14, 70, 92), banner_edge=(126, 232, 252),
                 inner=(15, 23, 31), art=(9, 15, 21), desc=(19, 29, 39), desc_edge=(74, 174, 204)),
    'legendary': dict(banner=(70, 20, 10), banner_edge=(255, 152, 62),
                      inner=(27, 13, 11), art=(17, 8, 7), desc=(35, 17, 13), desc_edge=(210, 94, 38)),
    'ultimate': dict(banner=(54, 18, 88), banner_edge=(240, 154, 255),
                     inner=(19, 13, 29), art=(12, 8, 19), desc=(25, 17, 39), desc_edge=(178, 98, 232)),
}


def build(kind):
    th = THEMES[kind]
    canvas = new_layer()

    # 1) 厚材质边框
    tex = TEX[kind](W, H).convert('RGBA')
    canvas.paste(tex, (0, 0), rmask(W, H, RADIUS))

    # 边框立体感：外缘压暗 + 内缘高光 + 整体内阴影
    shade = new_layer(); d = ImageDraw.Draw(shade)
    d.rounded_rectangle([0, 0, W - 1, H - 1], radius=RADIUS, outline=(0, 0, 0, 190), width=4)
    d.rounded_rectangle([5, 5, W - 6, H - 6], radius=RADIUS - 3, outline=(255, 255, 255, 60), width=2)
    d.rounded_rectangle([BORDER - 3, BORDER - 3, W - BORDER + 2, H - BORDER + 2],
                        radius=max(RADIUS - 6, 3), outline=(0, 0, 0, 170), width=3)
    canvas = Image.alpha_composite(canvas, shade)

    # 2) 卡面内部底
    inner = new_layer()
    iw, ih = W - BORDER * 2, H - BORDER * 2
    inner.paste(Image.new('RGBA', (iw, ih), th['inner'] + (240,)),
                (BORDER, BORDER), rmask(iw, ih, max(RADIUS - 6, 3)))
    canvas = Image.alpha_composite(canvas, inner)

    # 3) 稀有度横幅（留空）
    layer = new_layer(); d = ImageDraw.Draw(layer)
    d.rounded_rectangle([BANNER_X, BANNER_Y, BANNER_X + BANNER_W, BANNER_Y + BANNER_H],
                        radius=6, fill=th['banner'] + (248,),
                        outline=th['banner_edge'] + (255,), width=2)
    canvas = Image.alpha_composite(canvas, layer)

    # 4) 卡名区（留空，代码画卡名；仅底部一条细分隔线）
    layer = new_layer(); d = ImageDraw.Draw(layer)
    d.line([ART_X, NAME_Y + NAME_H, ART_X + ART_W, NAME_Y + NAME_H],
           fill=th['desc_edge'] + (120,), width=1)
    canvas = Image.alpha_composite(canvas, layer)

    # 5) 插画区（留空）
    layer = new_layer(); d = ImageDraw.Draw(layer)
    d.rounded_rectangle([ART_X, ART_Y, ART_X + ART_W, ART_Y + ART_H], radius=6,
                        fill=th['art'] + (252,), outline=th['desc_edge'] + (210,), width=2)
    canvas = Image.alpha_composite(canvas, layer)

    # 6) 圆角描述框（留空）
    layer = new_layer(); d = ImageDraw.Draw(layer)
    d.rounded_rectangle([DESC_X, DESC_Y, DESC_X + DESC_W, DESC_Y + DESC_H], radius=DESC_R,
                        fill=th['desc'] + (246,), outline=th['desc_edge'] + (235,), width=2)
    canvas = Image.alpha_composite(canvas, layer)

    return canvas


def add_glow(img, color, radius=7, strength=0.5):
    """外发光：只包住卡本体外缘，四角与远处保持完全透明"""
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


GLOW = {'legendary': ((255, 96, 24), 7, 0.50),
        'ultimate': ((198, 112, 255), 7, 0.50),
        'rare': ((70, 200, 240), 5, 0.34)}

for kind in ['common', 'rare', 'legendary', 'ultimate']:
    img = build(kind)
    if kind in GLOW:
        c, r, s = GLOW[kind]
        img = add_glow(img, c, r, s)
    path = os.path.join(OUT, 'card_%s.png' % kind)
    img.save(path)
    px = img.load()
    print('%s  %dx%d  四角alpha=%s' % (os.path.basename(path), W, H,
                                    [px[0, 0][3], px[W - 1, 0][3], px[0, H - 1][3], px[W - 1, H - 1][3]]))

# 版式常量导出给 Mod 代码使用
print('LAYOUT BORDER=%d BANNER=(%d,%d,%d,%d) NAME_Y=%d NAME_H=%d ART=(%d,%d,%d,%d) CAT_Y=%d CAT_H=%d DESC=(%d,%d,%d,%d)'
      % (BORDER, BANNER_X, BANNER_Y, BANNER_W, BANNER_H, NAME_Y, NAME_H,
         ART_X, ART_Y, ART_W, ART_H, CAT_Y, CAT_H, DESC_X, DESC_Y, DESC_W, DESC_H))
