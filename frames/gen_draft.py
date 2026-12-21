# -*- coding: utf-8 -*-
"""
开局 9 选 3 专属卡池的横版卡面底图（380x200，2x）。

沿用 card_exclusive 的金块材质风格：金块纹理平铺边框 + 立体明暗 + 深色暖底 + 金色外发光。
边框厚度 16（2x 坐标），比主卡 22 窄一点，给横版小卡多留文字空间；
文字、图标、选中态和扫光/星芒动效都由游戏内 CardScreen / CardRenderer 绘制。
输出 frames/out/card_draft_starter.png。
"""
import os

from PIL import Image, ImageDraw, ImageFilter

W, H = 380, 200
BORDER = 16
RADIUS = 10
GOLD = (255, 214, 90)
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, 'out')
TEXDIR = os.path.join(HERE, 'realtex')


def rmask(w, h, r):
    m = Image.new('L', (w, h), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, w - 1, h - 1], radius=r, fill=255)
    return m


def tile_fill(tile, w, h, base):
    out = Image.new('RGB', (w, h), base)
    tw, th = tile.size
    for y in range(0, h, th):
        for x in range(0, w, tw):
            out.paste(tile, (x, y), tile)
    return out.convert('RGBA')


def build():
    tile = Image.open(os.path.join(TEXDIR, 'gold.png')).convert('RGBA')
    if tile.size != (16, 16):
        tile = tile.resize((16, 16), Image.NEAREST)
    tile = tile.resize((32, 32), Image.NEAREST)

    canvas = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    canvas.paste(tile_fill(tile, W, H, (120, 120, 120)), (0, 0), rmask(W, H, RADIUS))

    # 立体感：内缘高光 + 内框阴影（外缘不再描黑边，避免卡片外多出一圈黑线）
    shade = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(shade)
    d.rounded_rectangle([4, 4, W - 5, H - 5], radius=RADIUS - 2,
                        outline=(255, 247, 210, 185), width=2)
    d.rounded_rectangle([BORDER - 2, BORDER - 2, W - BORDER + 1, H - BORDER + 1],
                        radius=max(RADIUS - 4, 3), outline=(0, 0, 0, 170), width=2)
    canvas = Image.alpha_composite(canvas, shade)

    # 内部深色暖底
    inner = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(inner)
    d.rounded_rectangle([BORDER, BORDER, W - BORDER - 1, H - BORDER - 1],
                        radius=max(RADIUS - 4, 3), fill=(25, 19, 8, 248))
    canvas = Image.alpha_composite(canvas, inner)

    # 内侧细金线
    line = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(line)
    d.rounded_rectangle([BORDER + 1, BORDER + 1, W - BORDER - 2, H - BORDER - 2],
                        radius=max(RADIUS - 4, 3), outline=(255, 214, 90, 55), width=1)
    return Image.alpha_composite(canvas, line)


def add_glow(img, color, radius, strength):
    """边框环内金色柔光（叠在卡面上，避免被不透明边框盖住）"""
    ring = Image.new('L', (W, H), 0)
    rd = ImageDraw.Draw(ring)
    rd.rounded_rectangle([0, 0, W - 1, H - 1], radius=RADIUS, fill=255)
    inset = radius + 2
    rd.rounded_rectangle([inset, inset, W - 1 - inset, H - 1 - inset],
                         radius=max(RADIUS - inset, 2), fill=0)
    halo = ring.filter(ImageFilter.GaussianBlur(radius)).point(lambda v: int(v * strength))
    glow = Image.new('RGBA', (W, H), color + (0,))
    glow.putalpha(halo)
    out = Image.alpha_composite(img, glow)
    corner = Image.new('L', (W, H), 0)
    ImageDraw.Draw(corner).rounded_rectangle([1, 1, W - 2, H - 2], radius=RADIUS + 1, fill=255)
    r, g, b, a = out.split()
    return Image.merge('RGBA', (r, g, b, Image.composite(a, Image.new('L', (W, H), 0), corner)))


def main():
    os.makedirs(OUT, exist_ok=True)
    img = add_glow(build(), GOLD, 7, 0.42)
    path = os.path.join(OUT, 'card_draft_starter.png')
    img.save(path)
    px = img.load()
    print('saved', path)
    print('corners alpha', [px[0, 0][3], px[W - 1, 0][3], px[0, H - 1][3], px[W - 1, H - 1][3]])


if __name__ == '__main__':
    main()
