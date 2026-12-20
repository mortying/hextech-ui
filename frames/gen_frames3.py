# -*- coding: utf-8 -*-
"""
卡面边框贴图生成器 v3 —— 用真实 MC 方块纹理平铺边框（用户 2026-12-20 参考图）

五档材质（原版 16x16 纹理，从 minecraft-26.3-client.jar 提取）：
  common     石头 stone.png
  rare       钻石块 diamond_block.png
  legendary  下界合金块 netherite_block.png
  ultimate   下界之星 nether_star.png（带透明，合成到深色底 + 星星图案）
  exclusive  金块 gold_block.png  （专属卡专用，新增第 5 张）

版式沿用 v2：厚材质边框 → 顶部横幅 → 卡名区 → 插画区 → 类别行 → 圆角描述框
输出 380x452 透明底 PNG 到 out/，四角 alpha=0。
"""
import os
import random
from PIL import Image, ImageDraw, ImageFilter

W, H = 380, 452
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, 'out')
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
    'rare':      ('diamond.png',     (10, 74, 82),   (110, 240, 230), (13, 26, 30), (8, 16, 19), (17, 34, 38), (70, 200, 192),  ((70, 220, 210), 5, 0.30)),
    'legendary': ('netherite.png',   (48, 30, 66),   (200, 130, 255), (24, 16, 30), (14, 9, 18), (34, 23, 40), (170, 120, 210), ((178, 92, 255), 9, 0.62)),
    'ultimate':  ('end_portal_teal.png', (10, 20, 20), (130, 235, 205), (10, 18, 18), (7, 13, 14), (14, 26, 26), (95, 200, 175), ((90, 220, 190), 7, 0.45)),
    'exclusive': ('gold.png',        (86, 62, 6),    (255, 224, 90),  (26, 20, 8),  (16, 12, 5), (34, 27, 10), (220, 180, 50),  ((255, 200, 60), 6, 0.38)),
}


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


def build(kind):
    th = THEMES[kind]
    tile = load_tile(th[0])
    canvas = new_layer()

    # 1) 边框底：16x16材质平铺；星空大图(256)缩放铺满一次保留粒子分布
    if tile.size == (256, 256):
        tex = tile.resize((W, H), Image.NEAREST)
    else:
        base = (120, 120, 120)
        tex = tile_fill(tile, W, H, base)
    canvas.paste(tex, (0, 0), rmask(W, H, RADIUS))

    # 边框立体感：外缘压暗 + 内缘高光 + 内框阴影
    shade = new_layer(); d = ImageDraw.Draw(shade)
    d.rounded_rectangle([0, 0, W - 1, H - 1], radius=RADIUS, outline=(0, 0, 0, 190), width=4)
    d.rounded_rectangle([5, 5, W - 6, H - 6], radius=RADIUS - 3, outline=(255, 255, 255, 70), width=2)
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
        if rng.random() < 0.40:
            continue
        r = rng.choice([1, 1, 2, 2, 3])
        col = rng.choice(tones)
        sd.ellipse([px - r, py - r, px + r, py + r], fill=col + (255,))
        if rng.random() < 0.25:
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


for kind in ['common', 'rare', 'legendary', 'ultimate', 'exclusive']:
    img = build(kind)
    glow = THEMES[kind][7]
    if glow:
        img = add_glow(img, glow[0], glow[1], glow[2])
    if kind == 'legendary':
        img = add_enchant_effect(img)
    path = os.path.join(OUT, 'card_%s.png' % kind)
    img.save(path)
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
for kind in ['common', 'rare', 'legendary', 'ultimate', 'exclusive']:
    bg.alpha_composite(Image.open(os.path.join(OUT, 'card_%s.png' % kind)).convert('RGBA'), (x, 10))
    x += W + 10
bg.convert('RGB').save(os.path.join(HERE, 'preview_realtex.png'))
print('预览完成 preview_realtex.png')
