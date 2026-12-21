# -*- coding: utf-8 -*-
"""
夯级卡面「彩色下界之星流光」动画帧生成器。

直接复用 gen_frames3.render_card('ultimate', phase=f/8)：边框流光相位逐帧滚动，
其余（边框立体感、外发光、星芒、四角星）与静态卡面完全一致，第 0 帧 == card_ultimate.png。
生成 8 帧 380x452 透明底 PNG 到 anim_out/，代码按固定帧率循环切帧即可。
"""
import os

from PIL import Image

from gen_frames3 import W, H, HERE, render_card

OUT = os.path.join(HERE, 'anim_out')
os.makedirs(OUT, exist_ok=True)
FRAMES = 8


def main():
    frames = []
    for f in range(FRAMES):
        img = render_card('ultimate', phase=f / FRAMES)
        frames.append(img)
        path = os.path.join(OUT, 'card_ultimate_%d.png' % f)
        img.save(path)
        px = img.load()
        corners = [px[0, 0][3], px[W - 1, 0][3], px[0, H - 1][3], px[W - 1, H - 1][3]]
        print('frame %d: %s 四角=%s' % (f, os.path.basename(path), corners))

    # 第 0 帧应与静态卡面逐像素一致（保证静态/动画切换无缝）
    static_path = os.path.join(HERE, 'out', 'card_ultimate.png')
    if os.path.exists(static_path):
        static = Image.open(static_path).convert('RGBA')
        if static.tobytes() == frames[0].tobytes():
            print('校验通过：动画第 0 帧 == out/card_ultimate.png')
        else:
            print('注意：动画第 0 帧与 out/card_ultimate.png 不一致（可能静态图还没重新生成）')

    # 预览：8帧横排（看颜色是否在流动）
    strip = Image.new('RGB', (W // 2 * FRAMES + 10, H // 2 + 8), (20, 20, 24))
    for f in range(FRAMES):
        im = frames[f].resize((W // 2, H // 2), Image.NEAREST)
        strip.paste(im, (f * (W // 2) + 5, 4), im)
    strip.save(os.path.join(HERE, 'anim_preview.png'))
    print('预览 anim_preview.png 完成')


if __name__ == '__main__':
    main()
