# -*- coding: utf-8 -*-
"""
卡面边框贴图生成器 v3 —— 连续材质边框（稀有/传说/专属已从方块平铺改为 256px 渐变材质）

五档材质：
  common     石头 stone.png
  rare       rare_smooth.png（青色连续渐变 + 细颗粒）
  legendary  legendary_smooth.png（深紫连续渐变 + 附魔光 + 粒子）
  ultimate   彩色下界之星配色流光（程序生成，色值取自下界之星参考图）
  exclusive  exclusive_smooth.png（金色连续渐变 + 抛光 + 金光）

档位递进（越高级越炫酷）：普通=无光效 → 稀有=弱外光+少量星点 → 传说=附魔光+粒子
→ 夯级=彩色流光+密星芒+四角星 → 专属=强金光+抛光反光+密金芒+大四角星
版式沿用 v2：厚材质边框 → 顶部横幅 → 卡名区 → 插画区 → 类别行 → 圆角描述框
输出 380x452 透明底 PNG 到 out/，四角 alpha=0。
用法：python gen_frames3.py [输出子目录]   （缺省 out；样图用 samples）
"""
import os
import random
import sys
from PIL import Image, ImageDraw, ImageFilter

W, H = 380, 452
HERE = os.path.dirname(os.path.abspath(__file__))
OUT_NAME = sys.argv[1] if len(sys.argv) > 1 else 'out'
OUT = os.path.join(HERE, OUT_NAME)
TEXDIR = os.path.join(HERE, 'realtex')
os.makedirs(OUT, exist_ok=True)

# ---- 版式（2x 像素，与 v2/CardRenderer 完全一致）----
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

# 档位 -> (纹理文件, 横幅底色, 横幅描边, 内部底色, 插画底, 描述框底, 描述框描边, 外发光色/强度)
THEMES = {
    'common':    ('stone.png',       (52, 52, 56),   (150, 150, 156), (18, 18, 22), (11, 11, 14), (24, 24, 29), (110, 110, 118), None),
    'rare':      ('rare_smooth.png',      (10, 74, 82),   (110, 240, 230), (13, 26, 30), (8, 16, 19), (17, 34, 38), (70, 200, 192),  ((80, 235, 220), 6, 0.40)),
    'legendary': ('legendary_smooth.png', (48, 30, 66),   (200, 130, 255), (24, 16, 30), (14, 9, 18), (34, 23, 40), (170, 120, 210), ((185, 100, 255), 10, 0.68)),
    'ultimate':  ('__starflow__',    (34, 28, 76),   (226, 216, 255), (14, 13, 32), (8, 8, 20), (20, 19, 42), (150, 142, 232), ((205, 175, 255), 10, 0.75)),
    'exclusive': ('exclusive_smooth.png', (86, 62, 6),    (255, 224, 90),  (26, 20, 8),  (16, 12, 5), (34, 27, 10), (220, 180, 50),  ((255, 214, 90), 11, 0.90)),
}

# 档位越高，边框内缘高光越亮（越"贵"）
HIGHLIGHT = {
    'common':    (255, 255, 255, 40),
    'rare':      (190, 255, 248, 75),
    'legendary': (225, 180, 255, 100),
    'ultimate':  (255, 250, 235, 135),
    'exclusive': (255, 247, 210, 185),
}

# 夯级「彩色下界之星」流光配色：蓝灰/钢蓝/淡蓝/淡紫/奶黄取自附件下界之星，
# 首尾的紫/粉为彩色流光过渡（对齐参考图里夯级的彩虹流光观感）。
STAR_FLOW = [
    (124, 107, 255),  # 紫
    (75, 95, 176),    # 深蓝
    (96, 109, 137),   # 蓝灰（下界之星外圈）
    (114, 147, 179),  # 钢蓝
    (147, 166, 200),  # 浅蓝
    (176, 186, 221),  # 淡蓝
    (216, 214, 252),  # 淡紫（下界之星高光）
    (255, 255, 213),  # 奶黄（下界之星十字）
    (255, 233, 138),  # 浅金
    (255, 200, 63),   # 金
    (255, 154, 214),  # 粉
    (190, 120, 255),  # 亮紫
]
STAR_SPARKS = [(255, 255, 255), (255, 255, 213), (224, 217, 255), (255, 233, 138)]


def new_layer():
    return Image.new('RGBA', (W, H), (0, 0, 0, 0))


def rmask(w, h, r):
    m = Image.new('L', (w, h), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, w - 1, h - 1], radius=r, fill=255)
    return m


def load_tile(name):
    """读取原版纹理，放大 2x 保持像素锐利；星空大图(256)原样返回"""
    im = Image.open(os.path.join(TEXDIR, name)).convert('RGBA')
    if im.size == (256, 256):
        return im
    if im.size != (16, 16):
        im = im.resize((16, 16), Image.NEAREST)
    return im.resize((32, 32), Image.NEAREST)


def tile_fill(tile, w, h, base):
    """把 32x32 纹理平铺到 w x h，透明处填 base 色（用于下界之星）"""
    out = Image.new('RGB', (w, h), base)
    tw, th = tile.size
    for y in range(0, h, th):
        for x in range(0, w, tw):
            out.paste(tile, (x, y), tile)
    return out.convert('RGBA')


def color_fill(top, bottom):
    """纯色竖向渐变填充（下界之星档：只用参考配色，不铺星星图案）"""
    grad = Image.new('RGB', (1, H))
    gp = grad.load()
    for y in range(H):
        t = y / max(H - 1, 1)
        gp[0, y] = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
    return grad.resize((W, H)).convert('RGBA')


def make_star_flow(w=W, h=H, phase=0.0):
    """夯级边框底：2px 像素风的斜向彩色流光 + 下界之星闪烁点（phase 供动画滚动用）"""
    vw, vh = w // 2, h // 2
    img = Image.new('RGB', (vw, vh))
    px = img.load()
    n = len(STAR_FLOW)
    for y in range(vh):
        for x in range(vw):
            t = ((x + y) / 256.0 + phase) % 1.0
            f = t * n
            i = int(f) % n
            frac = f - int(f)
            a, b = STAR_FLOW[i], STAR_FLOW[(i + 1) % n]
            px[x, y] = tuple(int(a[k] + (b[k] - a[k]) * frac) for k in range(3))
    d = ImageDraw.Draw(img)
    rng = random.Random(263)
    for _ in range(30):
        cx, cy = rng.randrange(vw), rng.randrange(vh)
        arm = rng.choice([1, 1, 2, 2, 3])
        col = rng.choice(STAR_SPARKS)
        for off in range(-arm, arm + 1):
            d.point(((cx + off) % vw, cy), fill=col)
            d.point((cx, (cy + off) % vh), fill=col)
        d.point((cx, cy), fill=(255, 255, 255))
    return img.resize((w, h), Image.NEAREST).convert('RGBA')


def build(kind, phase=0.0):
    th = THEMES[kind]
    canvas = new_layer()

    # 1) 边框底：16x16材质平铺；星空大图(256)缩放铺满一次保留粒子分布
    if th[0] == '__starflow__':
        tex = make_star_flow(W, H, phase)
    else:
        tile = load_tile(th[0])
        if tile.size == (256, 256):
            tex = tile.resize((W, H), Image.NEAREST)
        else:
            base = (120, 120, 120)
            tex = tile_fill(tile, W, H, base)
    canvas.paste(tex, (0, 0), rmask(W, H, RADIUS))

    # 边框立体感：内缘高光 + 内框阴影（外缘不再描黑边，避免卡片外多出一圈黑线）
    shade = new_layer(); d = ImageDraw.Draw(shade)
    d.rounded_rectangle([5, 5, W - 6, H - 6], radius=RADIUS - 3, outline=HIGHLIGHT[kind], width=2)
    d.rounded_rectangle([BORDER - 3, BORDER - 3, W - BORDER + 2, H - BORDER + 2],
                        radius=max(RADIUS - 6, 3), outline=(0, 0, 0, 170), width=3)
    canvas = Image.alpha_composite(canvas, shade)

    # 2) 卡面内部底
    inner = new_layer()
    iw, ih = W - BORDER * 2, H - BORDER * 2
    inner.paste(Image.new('RGBA', (iw, ih), th[3] + (240,)),
                (BORDER, BORDER), rmask(iw, ih, max(RADIUS - 6, 3)))
    canvas = Image.alpha_composite(canvas, inner)

    # 3) 稀有度横幅
    layer = new_layer(); d = ImageDraw.Draw(layer)
    d.rounded_rectangle([BANNER_X, BANNER_Y, BANNER_X + BANNER_W, BANNER_Y + BANNER_H],
                        radius=6, fill=th[1] + (248,), outline=th[2] + (255,), width=2)
    canvas = Image.alpha_composite(canvas, layer)

    # 4) 卡名区底部分隔线
    layer = new_layer(); d = ImageDraw.Draw(layer)
    d.line([ART_X, NAME_Y + NAME_H, ART_X + ART_W, NAME_Y + NAME_H], fill=th[6] + (120,), width=1)
    canvas = Image.alpha_composite(canvas, layer)

    # 5) 插画区
    layer = new_layer(); d = ImageDraw.Draw(layer)
    d.rounded_rectangle([ART_X, ART_Y, ART_X + ART_W, ART_Y + ART_H], radius=6,
                        fill=th[4] + (252,), outline=th[6] + (210,), width=2)
    canvas = Image.alpha_composite(canvas, layer)

    # 6) 圆角描述框
    layer = new_layer(); d = ImageDraw.Draw(layer)
    d.rounded_rectangle([DESC_X, DESC_Y, DESC_X + DESC_W, DESC_Y + DESC_H], radius=DESC_R,
                        fill=th[5] + (246,), outline=th[6] + (235,), width=2)
    canvas = Image.alpha_composite(canvas, layer)
    return canvas


def add_glow(img, color, radius, strength):
    """外框发光：沿卡面外缘的环形光晕叠在卡面之上。
    旧实现把光晕合成在卡面下方，会被不透明边框整片盖住（改参数画面也不变）。"""
    ring = Image.new('L', (W, H), 0)
    rd = ImageDraw.Draw(ring)
    rd.rounded_rectangle([0, 0, W - 1, H - 1], radius=RADIUS, fill=255)
    inset = min(radius + 4, BORDER // 2)  # 光晕带只占边框外半圈，不糊到文字区
    rd.rounded_rectangle([inset, inset, W - 1 - inset, H - 1 - inset],
                         radius=max(RADIUS - inset, 3), fill=0)
    halo = ring.filter(ImageFilter.GaussianBlur(radius)).point(lambda v: int(v * strength))
    glow = Image.new('RGBA', (W, H), color + (0,))
    glow.putalpha(halo)
    out = Image.alpha_composite(img, glow)
    corner = Image.new('L', (W, H), 0)
    ImageDraw.Draw(corner).rounded_rectangle([1, 1, W - 2, H - 2], radius=RADIUS + 2, fill=255)
    r, g, b, a = out.split()
    return Image.merge('RGBA', (r, g, b, Image.composite(a, Image.new('L', (W, H), 0), corner)))


def add_enchant_effect(img, seed=263):
    """下界合金框专属：附魔紫色辉光 + 沿边框的闪烁附魔粒子（固定 seed 可复现）"""
    rng = random.Random(seed)
    # 边框环形遮罩（外圈 BORDER 宽，排除内部卡面文字区）
    ring = Image.new('L', (W, H), 0)
    rd = ImageDraw.Draw(ring)
    rd.rounded_rectangle([0, 0, W - 1, H - 1], radius=RADIUS, fill=255)
    rd.rounded_rectangle([BORDER, BORDER, W - BORDER - 1, H - BORDER - 1],
                         radius=max(RADIUS - 6, 3), fill=0)

    # 1) 边框紫色内辉光
    purple = Image.new('RGBA', (W, H), (150, 80, 235, 0))
    purple.putalpha(ring.filter(ImageFilter.GaussianBlur(5)).point(lambda v: int(v * 0.42)))
    img = Image.alpha_composite(img, purple)

    # 2) 附魔闪烁粒子：沿边框四边散布亮点，部分带十字星芒
    sparkle = new_layer()
    sd = ImageDraw.Draw(sparkle)
    pts = []
    for x in range(BORDER, W - BORDER, 13):
        pts.append((x, BORDER // 2 + rng.randint(-4, 4)))
        pts.append((x, H - BORDER // 2 + rng.randint(-4, 4)))
    for y in range(BORDER, H - BORDER, 13):
        pts.append((BORDER // 2 + rng.randint(-4, 4), y))
        pts.append((W - BORDER // 2 + rng.randint(-4, 4), y))
    tones = [(220, 170, 255), (190, 120, 255), (235, 205, 255), (160, 90, 245)]
    for (px, py) in pts:
        if rng.random() < 0.30:
            continue
        r = rng.choice([1, 1, 2, 2, 3])
        col = rng.choice(tones)
        sd.ellipse([px - r, py - r, px + r, py + r], fill=col + (255,))
        if rng.random() < 0.32:
            sd.line([px - r - 3, py, px + r + 3, py], fill=col + (170,), width=1)
            sd.line([px, py - r - 3, px, py + r + 3], fill=col + (170,), width=1)

    # 粒子柔光（限制在边框环内，不污染文字区）
    a = sparkle.split()[3]
    halo = Image.new('RGBA', (W, H), (170, 100, 245, 0))
    halo.putalpha(a.filter(ImageFilter.GaussianBlur(4)).point(lambda v: int(v * 0.7)))
    halo.putalpha(Image.composite(halo.split()[3], Image.new('L', (W, H), 0), ring))
    img = Image.alpha_composite(img, halo)
    img = Image.alpha_composite(img, sparkle)
    # 最终圆角裁剪：紫色辉光的高斯模糊会渗到四角，强制归零保证透明
    corner = Image.new('L', (W, H), 0)
    ImageDraw.Draw(corner).rounded_rectangle([1, 1, W - 2, H - 2], radius=RADIUS + 2, fill=255)
    r, g, b, a = img.split()
    img = Image.merge('RGBA', (r, g, b, Image.composite(a, Image.new('L', (W, H), 0), corner)))
    return img


def ring_mask(width=BORDER, inner_radius=None):
    """边框环形遮罩（外圈 width 宽，排除内部卡面文字区）"""
    ring = Image.new('L', (W, H), 0)
    rd = ImageDraw.Draw(ring)
    rd.rounded_rectangle([0, 0, W - 1, H - 1], radius=RADIUS, fill=255)
    rd.rounded_rectangle([width, width, W - 1 - width, H - 1 - width],
                         radius=(max(RADIUS - 6, 3) if inner_radius is None else inner_radius), fill=0)
    return ring


def clip_round(img):
    """按卡面圆角裁剪 alpha，保证四角透明"""
    corner = Image.new('L', (W, H), 0)
    ImageDraw.Draw(corner).rounded_rectangle([1, 1, W - 2, H - 2], radius=RADIUS + 2, fill=255)
    r, g, b, a = img.split()
    return Image.merge('RGBA', (r, g, b, Image.composite(a, Image.new('L', (W, H), 0), corner)))


def add_sparkles(img, tones, halo_color, density=0.5, big_prob=0.2, seed=263,
                 arm_max=3, step=13, halo_strength=0.6, corner_stars=0, corner_arm=None):
    """档位递增的星芒粒子：越高级越密、星芒越大；夯级/专属再加四角大星芒。"""
    rng = random.Random(seed)
    ring = ring_mask()
    sparkle = new_layer()
    sd = ImageDraw.Draw(sparkle)
    pts = []
    for x in range(BORDER, W - BORDER, step):
        pts.append((x, BORDER // 2 + rng.randint(-4, 4)))
        pts.append((x, H - BORDER // 2 + rng.randint(-4, 4)))
    for y in range(BORDER, H - BORDER, step):
        pts.append((BORDER // 2 + rng.randint(-4, 4), y))
        pts.append((W - BORDER // 2 + rng.randint(-4, 4), y))
    for (px, py) in pts:
        if rng.random() > density:
            continue
        r = rng.choice([1, 1, 2, 2, 3])
        col = rng.choice(tones)
        sd.ellipse([px - r, py - r, px + r, py + r], fill=col + (255,))
        if rng.random() < big_prob:
            arm = rng.randint(2, arm_max)
            sd.line([px - arm, py, px + arm, py], fill=col + (205,), width=1)
            sd.line([px, py - arm, px, py + arm], fill=col + (205,), width=1)
            sd.point((px, py), fill=(255, 255, 255, 255))

    corners = [(10, 10), (W - 11, 10), (10, H - 11), (W - 11, H - 11)]
    for i in range(min(corner_stars, len(corners))):
        cx, cy = corners[i]
        col = tones[rng.randrange(len(tones))]
        arm = corner_arm if corner_arm else min(arm_max + 2, 7)
        for k in range(arm):
            alpha = int(255 * (1 - k / (arm + 0.5)))
            for dx, dy in ((k, 0), (-k, 0), (0, k), (0, -k)):
                x_, y_ = cx + dx, cy + dy
                if 0 <= x_ < W and 0 <= y_ < H:
                    sd.point((x_, y_), fill=col + (alpha,))
        sd.rectangle([cx - 1, cy - 1, cx + 1, cy + 1], fill=(255, 255, 255, 255))

    a = sparkle.split()[3]
    halo = Image.new('RGBA', (W, H), halo_color + (0,))
    halo.putalpha(a.filter(ImageFilter.GaussianBlur(4)).point(lambda v: int(v * halo_strength)))
    halo.putalpha(Image.composite(halo.split()[3], Image.new('L', (W, H), 0), ring))
    img = Image.alpha_composite(img, halo)
    img = Image.alpha_composite(img, sparkle)
    return clip_round(img)


def add_sheen(img, color=(255, 246, 205), strength=0.22, band=64):
    """专属档：金框上的斜向抛光反光带（只落在边框环内）"""
    ring = ring_mask()
    sheen = Image.new('L', (W, H), 0)
    d = ImageDraw.Draw(sheen)
    for a in (90, 620):
        d.polygon([(a, 0), (a + band, 0), (a + band - H, H), (a - H, H)], fill=255)
    sheen = sheen.filter(ImageFilter.GaussianBlur(9))
    mask = Image.composite(sheen, Image.new('L', (W, H), 0), ring)
    layer = Image.new('RGBA', (W, H), color + (0,))
    layer.putalpha(mask.point(lambda v: int(v * strength)))
    return clip_round(Image.alpha_composite(img, layer))


# 档位递进：稀有 = 少量小星点；传说 = 附魔粒子（add_enchant_effect）；
# 夯级 = 彩色流光 + 密星芒 + 四角星；专属 = 强金光 + 抛光反光 + 密金芒 + 大四角星
TIER_SPARKLES = {
    'rare': dict(tones=[(190, 255, 248), (120, 240, 230), (240, 255, 255)], halo_color=(70, 220, 210),
                 density=0.14, big_prob=0.0, arm_max=2, seed=41, corner_stars=0),
    'ultimate': dict(tones=[(255, 255, 225), (224, 217, 255), (160, 215, 255), (255, 232, 140)],
                     halo_color=(205, 175, 255), density=0.60, big_prob=0.45, arm_max=5, seed=263,
                     corner_stars=4),
    'exclusive': dict(tones=[(255, 246, 190), (255, 215, 90), (255, 255, 225), (255, 200, 60)],
                      halo_color=(255, 210, 80), density=0.75, big_prob=0.55, arm_max=5, seed=520,
                      corner_stars=4, corner_arm=9),
}

def make_gray(img):
    """禁卡模式用的去色压暗版本（与游戏内 CardRenderer 的灰度观感一致）。"""
    col = img.convert('RGBA')
    px = col.load()
    for y in range(H):
        for x in range(W):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            lum = 0.299 * r + 0.587 * g + 0.114 * b
            v = max(0, min(255, int(lum * 0.55) + 4))
            px[x, y] = (max(0, v - 3), v, min(255, v + 2), a)
    return col


def render_card(kind, phase=0.0):
    """按档位叠完所有静态效果后的最终卡面（gen_anim.py 也复用它出动画帧）。"""
    img = build(kind, phase)
    glow = THEMES[kind][7]
    if glow:
        img = add_glow(img, glow[0], glow[1], glow[2])
    if kind == 'legendary':
        img = add_enchant_effect(img)
    if kind == 'exclusive':
        img = add_sheen(img)
    fx = TIER_SPARKLES.get(kind)
    if fx:
        img = add_sparkles(img, **fx)
    return img


if __name__ == '__main__':
    KINDS = ['common', 'rare', 'legendary', 'ultimate', 'exclusive']
    for kind in KINDS:
        img = render_card(kind)
        path = os.path.join(OUT, 'card_%s.png' % kind)
        img.save(path)
        make_gray(img).save(os.path.join(OUT, 'card_%s_gray.png' % kind))
        px = img.load()
        print('%s  四角alpha=%s' % (os.path.basename(path),
                                 [px[0, 0][3], px[W - 1, 0][3], px[0, H - 1][3], px[W - 1, H - 1][3]]))

    # 拼预览：叠在模拟游戏画面（蓝天草地）上
    bg = Image.new('RGBA', (W * 5 + 60, H + 20), (0, 0, 0, 255))
    bgp = bg.load()
    for y in range(bg.size[1]):
        for x in range(bg.size[0]):
            bgp[x, y] = (95, 168, 232, 255) if y < 300 else (106, 180, 62, 255)
    x = 10
    for kind in KINDS:
        bg.alpha_composite(Image.open(os.path.join(OUT, 'card_%s.png' % kind)).convert('RGBA'), (x, 10))
        x += W + 10
    if OUT_NAME == 'out':
        preview_path = os.path.join(HERE, 'preview_realtex.png')
    else:
        preview_path = os.path.join(OUT, 'preview.png')
    bg.convert('RGB').save(preview_path)
    print('预览完成 ' + os.path.basename(preview_path))

    if OUT_NAME != 'out':
        # 样图另出一张深色底，方便看发光
        dark = Image.new('RGBA', (W * 5 + 60, H + 20), (22, 24, 32, 255))
        x = 10
        for kind in KINDS:
            dark.alpha_composite(Image.open(os.path.join(OUT, 'card_%s.png' % kind)).convert('RGBA'), (x, 10))
            x += W + 10
        dark.convert('RGB').save(os.path.join(OUT, 'preview_dark.png'))
        print('预览完成 preview_dark.png')
