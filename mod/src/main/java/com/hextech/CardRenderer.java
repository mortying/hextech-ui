package com.hextech;

import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Random;

/**
 * 卡面绘制：五档自制 PNG 卡面（GUI 图集 sprite）+ 代码填字。
 *
 * 卡面 PNG 放在 assets/hextech/textures/gui/sprites/，由资源重载收进 vanilla GUI 图集，
 * 用 blitSprite(RenderPipelines.GUI_TEXTURED, Identifier, ...) 绘制——与物品图标同一套
 * 已验证机制。资源包日志确认 hextech 已加载，GUI 图集无 mipmap（1024x1024x0）。
 * 自建 GpuTexture / TextureManager.register 均不显示，故弃用。
 *
 * 版式（2x 坐标基准 380x452，绘制时按实际卡宽高等比缩放）：
 *   稀有度横幅 (32,30,316,28) → 卡名区 (y64,h40) → 插画区 (36,108,308,150)
 *   → 类别行 (y266,h26) → 描述框 (32,296,316,126)
 *
 * 档位动效（越高级越炫）：
 *   普通 = 静止；稀有 = 青色外光呼吸；传说 = 紫光呼吸 + 星芒闪动；
 *   夯级 = 8 帧彩色流光轮播（card_ultimate_0..7）+ 星芒；专属 = 金色扫光绕边 + 金芒闪动。
 */
public final class CardRenderer {

    /** 贴图原始尺寸（2x） */
    public static final int TEX_W = 380;
    public static final int TEX_H = 452;

    // 贴图内各区域（2x 坐标）
    private static final int BANNER_X = 32, BANNER_Y = 30, BANNER_W = 316, BANNER_H = 28;
    private static final int NAME_Y = 64, NAME_H = 40;
    private static final int ART_X = 36, ART_Y = 108, ART_W = 308, ART_H = 150;
    private static final int CAT_Y = 266, CAT_H = 26;
    private static final int DESC_X = 32, DESC_Y = 296, DESC_W = 316, DESC_H = 126;

    /** 五档卡面 PNG：GUI 图集里的 sprite（对应 assets/hextech/textures/gui/sprites/card_*.png） */
    private static final Identifier SPR_COMMON =
            Identifier.parse("hextech:card_common");
    private static final Identifier SPR_RARE =
            Identifier.parse("hextech:card_rare");
    private static final Identifier SPR_LEGENDARY =
            Identifier.parse("hextech:card_legendary");
    private static final Identifier SPR_ULTIMATE =
            Identifier.parse("hextech:card_ultimate");
    private static final Identifier SPR_EXCLUSIVE =
            Identifier.parse("hextech:card_exclusive");
    /** 禁卡用的暗灰卡面（由各档卡面去色压暗生成，文件名 card_*_gray.png） */
    private static final Identifier SPR_COMMON_GRAY =
            Identifier.parse("hextech:card_common_gray");
    private static final Identifier SPR_RARE_GRAY =
            Identifier.parse("hextech:card_rare_gray");
    private static final Identifier SPR_LEGENDARY_GRAY =
            Identifier.parse("hextech:card_legendary_gray");
    private static final Identifier SPR_ULTIMATE_GRAY =
            Identifier.parse("hextech:card_ultimate_gray");
    private static final Identifier SPR_EXCLUSIVE_GRAY =
            Identifier.parse("hextech:card_exclusive_gray");
    /** 开局 9 选 3 专属卡池的横版卡面（assets/hextech/textures/gui/sprites/card_draft_starter.png） */
    private static final Identifier SPR_DRAFT_STARTER =
            Identifier.parse("hextech:card_draft_starter");

    /** 夯级 8 帧流光 sprite（assets/hextech/textures/gui/sprites/card_ultimate_0..7.png） */
    private static final Identifier[] SPR_ULTIMATE_FRAMES = new Identifier[8];
    static {
        for (int i = 0; i < SPR_ULTIMATE_FRAMES.length; i++) {
            SPR_ULTIMATE_FRAMES[i] = Identifier.parse("hextech:card_ultimate_" + i);
        }
    }

    // ---- 档位动效参数 ----
    private static final long ULTIMATE_FRAME_MS = 130L; // ≈7.7 fps，8 帧约 1.04 秒一圈
    private static final int FX_RARE = 0x40E0E0;
    private static final int FX_LEGENDARY = 0xB478FF;
    private static final int FX_ULTIMATE = 0xCDB0FF;
    private static final int FX_EXCLUSIVE = 0xFFD24A;
    private static final int[] TONES_LEGENDARY = { 0xE0D9FF, 0xC9A8FF, 0xFFFFFF, 0xB58CFF };
    private static final int[] TONES_ULTIMATE = { 0xFFFFFF, 0xFFF7C8, 0xE0D9FF, 0xB8E0FF };
    private static final int[] TONES_EXCLUSIVE = { 0xFFFFFF, 0xFFF3C4, 0xFFD86B, 0xFFEDB0 };
    /** 星芒粒子：{边(0上1下2左3右), 沿边比例, 相位, 周期倍率}，固定 seed 保证位置稳定 */
    private static final float[][] SPARKS = new float[24][4];
    static {
        Random rng = new Random(20261221L);
        for (int i = 0; i < SPARKS.length; i++) {
            SPARKS[i][0] = rng.nextInt(4);
            SPARKS[i][1] = 0.05F + 0.90F * rng.nextFloat();
            SPARKS[i][2] = rng.nextFloat();
            SPARKS[i][3] = 0.65F + 0.75F * rng.nextFloat();
        }
    }

    private static final int COL_TEXT = 0xFFFFFFFF;
    private static final int COL_GOLD = 0xFFFFD700;
    private static final int COL_GREEN = 0xFF66DD66;
    private static final int COL_RED = 0xFFFF6666;
    private static final int COL_YELLOW = 0xFFFFD24A;

    /** 卡面底色 / 各分区底色（近似原贴图配色） */
    private static final int COL_CARD_BG = 0xFF101418;   // 卡面主底
    private static final int COL_BANNER_BG = 0xFF1A1A20; // 横幅框底
    private static final int COL_ART_BG = 0xFF0B1416;    // 插画框底
    private static final int COL_DESC_BG = 0xFF141418;   // 描述框底

    private CardRenderer() {}

    /** 按稀有度取卡面 sprite；专属卡用金块档 */
    private static Identifier spriteFor(Card card) {
        if (card.isExclusive()) return SPR_EXCLUSIVE;
        switch (card.rarity) {
            case ULTIMATE: return SPR_ULTIMATE;
            case LEGENDARY: return SPR_LEGENDARY;
            case RARE: return SPR_RARE;
            default: return SPR_COMMON;
        }
    }

    /** 禁卡用的暗灰卡面 sprite；不再播放夯级流光 */
    private static Identifier spriteForGray(Card card) {
        if (card.isExclusive()) return SPR_EXCLUSIVE_GRAY;
        switch (card.rarity) {
            case ULTIMATE: return SPR_ULTIMATE_GRAY;
            case LEGENDARY: return SPR_LEGENDARY_GRAY;
            case RARE: return SPR_RARE_GRAY;
            default: return SPR_COMMON_GRAY;
        }
    }

    /**
     * 五档边框色（取自各档卡面 PNG 的真实材质主色），用于文字/描边/兜底。
     */
    private static int frameColor(Card card) {
        if (card.isExclusive()) return 0xFFF0C020;          // 专属：金块
        switch (card.rarity) {
            case ULTIMATE: return 0xFFB9A8FF;               // 夯级：彩色下界之星流光
            case LEGENDARY: return 0xFF8060A0;              // 传说：下界合金+附魔紫
            case RARE: return 0xFF40E0E0;                   // 稀有：钻石青
            default: return 0xFF909090;                     // 普通：石头灰
        }
    }

    /**
     * 用 g.fill 画像素风卡面：深色底 + 五档材质色边框 + 横幅/插画/描述分区框。
     * 全部走 GuiGraphicsExtractor.fill（当前截图证明它工作正常），零 GPU 纹理依赖。
     *
     * @param fc 本档边框主色
     */
    private static void drawFrame(GuiGraphicsExtractor g, Card card,
                                  int x, int y, int w, int h, int fc, long now,
                                  boolean gray) {
        // 卡面 PNG（GUI 图集 sprite）整张铺满卡位，1:1 还原用户点头的五档边框。
        // 不铺外接矩形底色：卡面四角是透明圆角，铺底会在外圈露出黑边。
        Identifier sprite;
        if (gray) {
            sprite = spriteForGray(card);
        } else {
            sprite = spriteFor(card);
            if (!card.isExclusive() && card.rarity == Card.Rarity.ULTIMATE) {
                // 夯级：8 帧流光循环播放
                int frame = (int) ((now / ULTIMATE_FRAME_MS) % SPR_ULTIMATE_FRAMES.length);
                sprite = SPR_ULTIMATE_FRAMES[frame];
            }
        }
        g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, w, h);
    }

    // ================= 档位动效（越高级越炫） =================

    /** 按档位叠加动效：普通不动，稀有呼吸，传说星芒，夯级流光，专属金色扫光 */
    private static void drawTierFx(GuiGraphicsExtractor g, Card card,
                                   int x, int y, int w, int h, long now) {
        if (card.isExclusive()) {
            drawExclusiveFx(g, x, y, w, h, 22, SPARKS.length, now);
            return;
        }
        int bw = borderPx(w);
        switch (card.rarity) {
            case RARE:
                drawEdgeGlow(g, x, y, w, h, FX_RARE, pulse(now, 1900L, 0.50F), bw);
                break;
            case LEGENDARY:
                drawEdgeGlow(g, x, y, w, h, FX_LEGENDARY, pulse(now, 2200L, 0.55F), bw);
                drawTwinkles(g, x, y, w, h, TONES_LEGENDARY, SPARKS.length, now, bw);
                break;
            case ULTIMATE:
                drawEdgeGlow(g, x, y, w, h, FX_ULTIMATE, pulse(now, 1400L, 0.55F), bw);
                drawTwinkles(g, x, y, w, h, TONES_ULTIMATE, 14, now, bw);
                break;
            default:
                break;
        }
    }

    /** 专属档动效（主选卡与开局 9 选 3 共用）；borderTex 为贴图边框厚度（2x 坐标） */
    private static void drawExclusiveFx(GuiGraphicsExtractor g, int x, int y, int w, int h,
                                        int borderTex, int twinkles, long now) {
        int bw = borderPx(w, borderTex);
        drawEdgeGlow(g, x, y, w, h, FX_EXCLUSIVE, pulse(now, 1500L, 0.60F), bw);
        drawGoldSweep(g, x, y, w, h, now, bw);
        drawTwinkles(g, x, y, w, h, TONES_EXCLUSIVE, twinkles, now, bw);
    }

    /**
     * 开局 9 选 3 的横版专属卡：金块边框底图 + 与主卡一致的专属动效。
     * 每张卡按 index 错开相位，9 张一起动时不会齐刷刷同步。
     */
    public static void drawStarterDraftCard(GuiGraphicsExtractor g, int x, int y, int w, int h, int index) {
        long now = System.currentTimeMillis() + index * 317L;
        g.fill(x, y, x + w, y + h, COL_CARD_BG);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, SPR_DRAFT_STARTER, x, y, w, h);
        drawExclusiveFx(g, x, y, w, h, 16, 18, now);
    }

    /** 开局 9 选 3 小卡上的物品图标（复用主卡的图标映射） */
    public static void drawDraftIcon(GuiGraphicsExtractor g, Card card, int x, int y, int size) {
        ItemStack icon;
        try {
            icon = iconFor(card);
        } catch (Throwable t) {
            // 物品组件尚未绑定时（如进入世界前）静默跳过，绝不拖垮整个界面
            return;
        }
        if (icon == null || icon.isEmpty()) {
            return;
        }
        float scale = Math.max(1.0F, size / 16.0F);
        try {
            org.joml.Matrix3x2fStack pose = g.pose();
            pose.pushMatrix();
            pose.translate(x + size / 2F, y + size / 2F);
            pose.scale(scale, scale);
            g.item(icon, -8, -8);
            pose.popMatrix();
        } catch (Throwable ignored) {
        }
    }

    /** 余弦呼吸，返回 0..maxAlpha */
    private static float pulse(long now, long periodMs, float maxAlpha) {
        double t = (now % periodMs) / (double) periodMs;
        return (float) ((0.5 - 0.5 * Math.cos(t * Math.PI * 2.0)) * maxAlpha);
    }

    private static int withAlpha(int rgb, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255F)));
        return (a << 24) | (rgb & 0x00FFFFFF);
    }

    /** 贴图 22/380 的边框厚度换算到实际卡宽 */
    private static int borderPx(int w) {
        return borderPx(w, 22);
    }

    /** 贴图 texBorder/380 的边框厚度换算到实际卡宽（开局横版小卡用 16） */
    private static int borderPx(int w, int texBorder) {
        return Math.max(2, Math.round(w * texBorder / (float) TEX_W));
    }

    /** 沿卡面外缘 + 边框内侧的呼吸光环（alpha 0 时跳过） */
    private static void drawEdgeGlow(GuiGraphicsExtractor g, int x, int y, int w, int h,
                                     int rgb, float alpha, int bw) {
        if (alpha <= 0.01F) {
            return;
        }
        int c1 = withAlpha(rgb, alpha);
        int c2 = withAlpha(rgb, alpha * 0.45F);
        // 外侧 2px 光晕（只伸出卡面外，不糊内容）
        g.fill(x + 3, y - 1, x + w - 3, y, c1);
        g.fill(x + 3, y + h, x + w - 3, y + h + 1, c1);
        g.fill(x - 1, y + 3, x, y + h - 3, c1);
        g.fill(x + w, y + 3, x + w + 1, y + h - 3, c1);
        g.fill(x + 5, y - 2, x + w - 5, y - 1, c2);
        g.fill(x + 5, y + h + 1, x + w - 5, y + h + 2, c2);
        g.fill(x - 2, y + 5, x - 1, y + h - 5, c2);
        g.fill(x + w + 1, y + 5, x + w + 2, y + h - 5, c2);
        // 边框内侧贴边加亮，让呼吸在卡面上也能看到
        int thick = Math.max(1, Math.round(bw / 6F));
        int inset = Math.max(2, Math.round(w * 4F / TEX_W));
        int cIn = withAlpha(rgb, alpha * 0.40F);
        g.fill(x + bw, y + inset, x + w - bw, y + inset + thick, cIn);
        g.fill(x + bw, y + h - inset - thick, x + w - bw, y + h - inset, cIn);
        g.fill(x + inset, y + bw, x + inset + thick, y + h - bw, cIn);
        g.fill(x + w - inset - thick, y + bw, x + w - inset, y + h - bw, cIn);
    }

    /** 沿边框闪烁的星芒粒子（每颗相位不同） */
    private static void drawTwinkles(GuiGraphicsExtractor g, int x, int y, int w, int h,
                                     int[] tones, int count, long now, int bw) {
        int baseR = Math.max(1, Math.round(w / 190F));
        double seconds = now / 1000.0;
        int n = Math.min(count, SPARKS.length);
        for (int i = 0; i < n; i++) {
            int side = (int) SPARKS[i][0];
            float along = SPARKS[i][1];
            float phase = SPARKS[i][2];
            double period = 1.15 * SPARKS[i][3];
            float tw = (float) (0.5 - 0.5 * Math.cos((seconds / period + phase) * Math.PI * 2.0));
            tw = tw * tw * tw;
            if (tw < 0.10F) {
                continue;
            }
            int px;
            int py;
            switch (side) {
                case 0:
                    px = x + Math.round(along * w);
                    py = y + bw / 2;
                    break;
                case 1:
                    px = x + Math.round(along * w);
                    py = y + h - bw / 2;
                    break;
                case 2:
                    px = x + bw / 2;
                    py = y + Math.round(along * h);
                    break;
                default:
                    px = x + w - bw / 2;
                    py = y + Math.round(along * h);
                    break;
            }
            int r = (i % 4 == 0) ? baseR + 1 : baseR;
            int rgb = tones[i % tones.length];
            g.fill(px - r, py - r, px + r + 1, py + r + 1, withAlpha(rgb, tw * 0.95F));
            if (i % 5 == 0 && tw > 0.45F) {
                int arm = Math.max(2, Math.round(w * 0.02F));
                int armCol = withAlpha(rgb, tw * 0.55F);
                g.fill(px - arm, py, px + arm + 1, py + 1, armCol);
                g.fill(px, py - arm, px + 1, py + arm + 1, armCol);
            }
        }
    }

    /** 专属金色扫光：亮带沿四条边循环跑，顶左→右、底右→左、左上→下、右下→上 */
    private static void drawGoldSweep(GuiGraphicsExtractor g, int x, int y, int w, int h,
                                      long now, int bw) {
        long cycle = 2600L;
        double p = (now % cycle) / (double) cycle;
        int thick = Math.max(1, Math.round(bw / 5F));
        int len = Math.max(16, Math.round(w * 0.34F));
        int off = Math.max(2, Math.round(bw / 3F));
        int travelX = (int) Math.round(p * (w + len)) - len / 2;
        int travelY = (int) Math.round(p * (h + len)) - len / 2;
        sweepH(g, x, y + off, w, x + travelX, len, thick);
        sweepH(g, x, y + h - off, w, x + w - travelX, len, thick);
        sweepV(g, y, h, x + off, y + travelY, len, thick);
        sweepV(g, y, h, x + w - off, y + h - travelY, len, thick);
    }

    /** 横向扫光带（切在卡面范围内） */
    private static void sweepH(GuiGraphicsExtractor g, int x, int cy, int w, int cx, int len, int thick) {
        int x1 = Math.max(x + 2, cx - len / 2);
        int x2 = Math.min(x + w - 2, cx + len / 2);
        if (x2 - x1 < 2) {
            return;
        }
        int soft = thick * 2;
        g.fill(x1, cy - soft, x2, cy + soft, withAlpha(0xFFFFE9A8, 0.18F));
        g.fill(x1 + (x2 - x1) / 8, cy - thick, x2 - (x2 - x1) / 8, cy + thick,
                withAlpha(0xFFFFF3C4, 0.38F));
        g.fill(x1 + (x2 - x1) / 4, cy - Math.max(1, thick / 2),
                x2 - (x2 - x1) / 4, cy + Math.max(1, thick / 2), withAlpha(0xFFFFFFFF, 0.75F));
    }

    /** 纵向扫光带 */
    private static void sweepV(GuiGraphicsExtractor g, int y, int h, int cx, int cy, int len, int thick) {
        int y1 = Math.max(y + 2, cy - len / 2);
        int y2 = Math.min(y + h - 2, cy + len / 2);
        if (y2 - y1 < 2) {
            return;
        }
        int soft = thick * 2;
        g.fill(cx - soft, y1, cx + soft, y2, withAlpha(0xFFFFE9A8, 0.18F));
        g.fill(cx - thick, y1 + (y2 - y1) / 8, cx + thick, y2 - (y2 - y1) / 8,
                withAlpha(0xFFFFF3C4, 0.38F));
        g.fill(cx - Math.max(1, thick / 2), y1 + (y2 - y1) / 4,
                cx + Math.max(1, thick / 2), y2 - (y2 - y1) / 4, withAlpha(0xFFFFFFFF, 0.75F));
    }

    /** 2x 贴图坐标 → 实际卡内坐标 */
    private static int sx(int v, int cardW) {
        return v * cardW / TEX_W;
    }

    private static int sy(int v, int cardH) {
        return v * cardH / TEX_H;
    }

    /**
     * 绘制一张完整卡面（精美边框贴图 + 文字）。
     *
     * @param x,y  卡左上角
     * @param w,h  卡实际宽高（贴图等比缩放到此尺寸）
     * @param hover 悬停高亮
     */
    public static void draw(GuiGraphicsExtractor g, Font font, Card card,
                            int x, int y, int w, int h, boolean hover) {
        draw(g, font, card, x, y, w, h, hover, false);
    }

    /**
     * 带禁卡灰度模式的完整卡面绘制。
     *
     * @param gray true = 使用去色压暗的灰色卡面与文字，并关闭档位动效/悬停金边（用于被 ban 的卡）
     */
    public static void draw(GuiGraphicsExtractor g, Font font, Card card,
                            int x, int y, int w, int h, boolean hover, boolean gray) {
        draw(g, font, card, x, y, w, h, hover, gray, false);
    }

    /**
     * 完整卡面绘制，spriteArt=true 时插画区改用预烘焙的物品贴图（GUI sprite）而非真实物品渲染。
     * 大厅/标题界面还没进世界，物品渲染不可用，卡片收集页需要走这条分支。
     */
    public static void draw(GuiGraphicsExtractor g, Font font, Card card,
                            int x, int y, int w, int h, boolean hover, boolean gray,
                            boolean spriteArt) {
        long now = System.currentTimeMillis();

        // 1) 卡面：用户点头的五档 PNG（GUI 图集 sprite），夯级使用 8 帧流光
        int fc = frameColor(card);
        drawFrame(g, card, x, y, w, h, fc, now, gray);
        // 档位动效：越高级越炫（普通不动 / 稀有呼吸 / 传说星芒 / 夯级流光 / 专属扫光）；禁卡不播放
        if (!gray) {
            drawTierFx(g, card, x, y, w, h, now);
        }

        // 悬停：外圈金色描边（禁卡不描金边）
        if (hover && !gray) {
            g.fill(x - 2, y - 2, x + w + 2, y - 1, COL_GOLD);
            g.fill(x - 2, y + h + 1, x + w + 2, y + h + 2, COL_GOLD);
            g.fill(x - 2, y - 1, x - 1, y + h + 1, COL_GOLD);
            g.fill(x + w + 1, y - 1, x + w + 2, y + h + 1, COL_GOLD);
        }

        // 2) 稀有度横幅文字（横幅框已在贴图里）
        int bx = x + sx(BANNER_X, w), by = y + sy(BANNER_Y, h);
        int bw = sx(BANNER_W, w), bh = sy(BANNER_H, h);
        String label = plain(card.rarityLabel());
        // 下移 2px：避免稀有度文字压到横幅上边线
        g.centeredText(font, label, bx + bw / 2, by + (bh - 8) / 2 + 2,
                gray ? grayColor(card.rarityColor(), 0.82F) : card.rarityColor());

        // 3) 卡名（居中，稀有度色）
        int nameY = y + sy(NAME_Y, h) + (sy(NAME_H, h) - 8) / 2;
        int nameCol = nameColor(card);
        g.centeredText(font, card.name, x + w / 2, nameY,
                gray ? grayColor(nameCol, 0.86F) : nameCol);

        // 4) 插画区：物品图标（插画框已在贴图里）
        int ax = x + sx(ART_X, w), ay = y + sy(ART_Y, h);
        int aw = sx(ART_W, w), ah = sy(ART_H, h);
        if (spriteArt) {
            drawArtSprite(g, card, ax, ay, aw, ah);
        } else {
            drawArt(g, card, ax, ay, aw, ah);
        }
        if (gray) {
            // 物品图标同样压成灰色并整体压暗，保留轮廓但不抢眼
            g.fill(ax, ay, ax + aw, ay + ah, 0xA85A5A60);
        }

        // 5) 类别行（图标 + 黄字）
        int cy = y + sy(CAT_Y, h) + (sy(CAT_H, h) - 8) / 2;
        String cat = categoryText(card);
        int catW = font.width(cat);
        int iconX = x + w / 2 - (catW + 12) / 2;
        int catCol = gray ? 0xFF9E9E9E : COL_YELLOW;
        g.fill(iconX, cy + 2, iconX + 6, cy + 8, catCol);
        g.text(font, cat, iconX + 12, cy, catCol);

        // 6) 描述框：按 / 拆正负面，绿/红（描述框已在贴图里）
        int dboxX = x + sx(DESC_X, w), dboxY = y + sy(DESC_Y, h);
        int dboxW = sx(DESC_W, w);
        int dx = dboxX + 6, dy = dboxY + 5;
        int maxW = dboxW - 12;
        int[] cursor = new int[] { dy };
        String[] lines = card.desc.split(" / ");
        for (String line : lines) {
            boolean negative = line.contains("−") || line.contains("-")
                    || (line.contains("耗") && !line.contains("不"))
                    || (line.contains("受伤") && (line.contains("+") || line.contains("＋")));
            int descCol = gray ? (negative ? 0xFF858585 : 0xFFA8A8A8)
                    : (negative ? COL_RED : COL_GREEN);
            wrap(g, font, line, dx, cursor, maxW, descCol, 11);
            cursor[0] += 2;
        }
    }

    /** 把任意文字颜色转成去色压暗后的灰色（仅用于禁卡灰度模式）。 */
    private static int grayColor(int argb, float factor) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        int lum = Math.round(0.299F * r + 0.587F * g + 0.114F * b);
        int v = Math.max(0, Math.min(255, Math.round(lum * factor)));
        return 0xFF000000 | (v << 16) | (v << 8) | v;
    }

    /**
     * 插画区（贴图分支）：用 cardart_&lt;item&gt; 预烘焙 GUI sprite 代替真实物品渲染。
     * 贴图由 tools/gen_card_art263.py 从原版客户端 jar 提取，标题/大厅界面也能正常显示。
     */
    private static void drawArtSprite(GuiGraphicsExtractor g, Card card, int x, int y, int w, int h) {
        if (w < 16 || h < 16) {
            return;
        }
        Identifier sprite = artSpriteFor(card);
        float scale = Math.max(1.0F, (h * 0.78F) / 16.0F);
        int size = Math.max(1, Math.round(16.0F * scale));
        int px = x + (w - size) / 2;
        int py = y + (h - size) / 2;
        try {
            g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, px, py, size, size);
        } catch (Throwable ignored) {
            int r = Math.min(w, h) / 2 - 4;
            if (r > 0) {
                int cx = x + w / 2;
                int cy = y + h / 2;
                g.fill(cx - r, cy - r, cx + r, cy + r, card.rarityColor());
            }
        }
    }

    /**
     * 与图标映射保持一致的 GUI sprite id：hextech:cardart_&lt;物品 id&gt;。
     * 不构造 ItemStack / 不查注册表——卡片收集页在标题与大厅打开时世界尚未加载。
     */
    private static Identifier artSpriteFor(Card card) {
        return Identifier.parse("hextech:cardart_" + spriteItemPath(card));
    }

    /** iconFor() 的纯数据版（保持相同的关键词顺序），只用于挑预烘焙贴图，不触碰物品栈。 */
    private static String spriteItemPath(Card card) {
        if (card.grantItems != null) {
            for (String spec : card.grantItems) {
                if (spec == null || spec.isEmpty()) {
                    continue;
                }
                String[] parts = spec.split(":");
                if (parts.length >= 3 && "minecraft".equals(parts[0])) {
                    return parts[1];
                }
            }
        }
        String n = card.name;
        if (n != null) {
            if (n.contains("龙") || n.contains("弑龙")) return "dragon_egg";
            if (n.contains("末影") || n.contains("珍珠") || n.contains("末地")) return "ender_pearl";
            if (n.contains("烈焰") || n.contains("岩浆") || n.contains("火")) return "blaze_rod";
            if (n.contains("凋零") || n.contains("凋灵")) return "wither_skeleton_skull";
            if (n.contains("猪灵") || n.contains("以物易物") || n.contains("谈判")) return "gold_ingot";
            if (n.contains("弓") || n.contains("射") || n.contains("箭")) return "bow";
            if (n.contains("剑") || n.contains("刃") || n.contains("暴击") || n.contains("破甲")
                    || n.contains("狂战") || n.contains("攻击") || n.contains("杀手")
                    || n.contains("猎手") || n.contains("伤害")) return "diamond_sword";
            if (n.contains("跳") || n.contains("摔落") || n.contains("重力")) return "rabbit_foot";
            if (n.contains("疾行") || n.contains("速度") || n.contains("冲刺") || n.contains("迅捷")
                    || n.contains("潜行") || n.contains("移速") || n.contains("灵魂行者")) return "golden_carrot";
            if (n.contains("滑翔") || n.contains("鞘翅")) return "elytra";
            if (n.contains("盾") || n.contains("护甲") || n.contains("防御") || n.contains("减伤")
                    || n.contains("硬皮") || n.contains("不动如山")) return "shield";
            if (n.contains("水") || n.contains("深潜") || n.contains("海")) return "water_bucket";
            if (n.contains("饱食") || n.contains("食物") || n.contains("口粮") || n.contains("素食")
                    || n.contains("料理") || n.contains("腐肉") || n.contains("吃")) return "cooked_beef";
            if (n.contains("挖掘") || n.contains("镐") || n.contains("工具") || n.contains("永不磨损")) return "diamond_pickaxe";
            if (n.contains("生命") || n.contains("回") || n.contains("再生") || n.contains("复活")
                    || n.contains("血")) return "golden_apple";
            if (n.contains("雷") || n.contains("雷霆")) return "end_rod";
            if (n.contains("冰") || n.contains("寒") || n.contains("雪")) return "ice";
            if (n.contains("时间") || n.contains("时光") || n.contains("回溯")) return "clock";
            if (n.contains("感应") || n.contains("雷达") || n.contains("指南针")) return "compass";
            if (n.contains("经验") || n.contains("掉落")) return "experience_bottle";
            if (n.contains("卡") || n.contains("赌")) return "enchanted_book";
            if (n.contains("爆炸") || n.contains("TNT") || n.contains("床爆")) return "tnt";
            if (n.contains("猫") || n.contains("苦力怕")) return "gunpowder";
            if (n.contains("蜘蛛")) return "spider_eye";
            if (n.contains("钻石")) return "diamond";
            if (n.contains("铁")) return "iron_ingot";
            if (n.contains("金")) return "gold_ingot";
            if (n.contains("幸运")) return "emerald";
        }
        switch (card.rarity) {
            case ULTIMATE: return "enchanted_golden_apple";
            case LEGENDARY: return "golden_apple";
            case RARE: return "diamond";
            default: return "stone";
        }
    }

    /**
     * 插画区：用物品图标代替（真实 MC 物品渲染，带光照/立体感）。
     * 图标按卡名/奖励物品映射，放大到插画区高度，居中绘制。
     */
    private static void drawArt(GuiGraphicsExtractor g, Card card, int x, int y, int w, int h) {
        if (w < 16 || h < 16) {
            return;
        }
        ItemStack icon;
        try {
            icon = iconFor(card);
        } catch (Throwable t) {
            return;
        }
        if (icon == null || icon.isEmpty()) {
            return;
        }
        float scale = Math.max(1.0F, (h * 0.78F) / 16.0F);
        int cx = x + w / 2;
        int cy = y + h / 2;
        try {
            org.joml.Matrix3x2fStack pose = g.pose();
            pose.pushMatrix();
            pose.translate(cx, cy);
            pose.scale(scale, scale);
            g.item(icon, -8, -8);
            pose.popMatrix();
        } catch (Throwable ignored) {
            int r = Math.min(w, h) / 2 - 4;
            if (r > 0) {
                g.fill(cx - r, cy - r, cx + r, cy + r, card.rarityColor());
            }
        }
    }

    /**
     * 给卡挑一个物品图标：
     * 1) 卡自带 grantItems（如 diamond_sword:1）-> 用第一个物品
     * 2) 否则按卡名关键词匹配
     * 3) 兜底按稀有度给通用图标
     */
    private static ItemStack iconFor(Card card) {
        if (card.grantItems != null) {
            for (String spec : card.grantItems) {
                if (spec == null || spec.isEmpty()) {
                    continue;
                }
                String[] parts = spec.split(":");
                if (parts.length >= 2) {
                    Item item = itemById(parts[0], parts[1]);
                    if (item != null) {
                        return new ItemStack(item);
                    }
                }
            }
        }
        Item item = iconByName(card.name);
        if (item != null) {
            return new ItemStack(item);
        }
        switch (card.rarity) {
            case ULTIMATE: return new ItemStack(Items.ENCHANTED_GOLDEN_APPLE);
            case LEGENDARY: return new ItemStack(Items.GOLDEN_APPLE);
            case RARE: return new ItemStack(Items.DIAMOND);
            default: return new ItemStack(Items.STONE);
        }
    }

    /** 用 "namespace:path" 从原版注册表取物品，取不到返回 null */
    private static Item itemById(String namespace, String path) {
        try {
            Identifier id = Identifier.parse(namespace + ":" + path);
            Item item = BuiltInRegistries.ITEM.getValue(id);
            if (item != null && item != Items.AIR) {
                return item;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** 按卡名关键词挑物品图标，覆盖不到的返回 null */
    private static Item iconByName(String name) {
        if (name == null) return null;
        if (name.contains("龙") || name.contains("弑龙")) return Items.DRAGON_EGG;
        if (name.contains("末影") || name.contains("珍珠") || name.contains("末地")) return Items.ENDER_PEARL;
        if (name.contains("烈焰") || name.contains("岩浆") || name.contains("火")) return Items.BLAZE_ROD;
        if (name.contains("凋零") || name.contains("凋灵")) return Items.WITHER_SKELETON_SKULL;
        if (name.contains("猪灵") || name.contains("以物易物") || name.contains("谈判")) return Items.GOLD_INGOT;
        if (name.contains("弓") || name.contains("射") || name.contains("箭")) return Items.BOW;
        if (name.contains("剑") || name.contains("刃") || name.contains("暴击") || name.contains("破甲")
                || name.contains("狂战") || name.contains("攻击") || name.contains("杀手")
                || name.contains("猎手") || name.contains("伤害")) return Items.DIAMOND_SWORD;
        if (name.contains("跳") || name.contains("摔落") || name.contains("重力")) return Items.RABBIT_FOOT;
        if (name.contains("疾行") || name.contains("速度") || name.contains("冲刺") || name.contains("迅捷")
                || name.contains("潜行") || name.contains("移速") || name.contains("灵魂行者")) return Items.GOLDEN_CARROT;
        if (name.contains("滑翔") || name.contains("鞘翅")) return Items.ELYTRA;
        if (name.contains("盾") || name.contains("护甲") || name.contains("防御") || name.contains("减伤")
                || name.contains("硬皮") || name.contains("不动如山")) return Items.SHIELD;
        if (name.contains("水") || name.contains("深潜") || name.contains("海")) return Items.WATER_BUCKET;
        if (name.contains("饱食") || name.contains("食物") || name.contains("口粮") || name.contains("素食")
                || name.contains("料理") || name.contains("腐肉") || name.contains("吃")) return Items.COOKED_BEEF;
        if (name.contains("挖掘") || name.contains("镐") || name.contains("工具") || name.contains("永不磨损")) return Items.DIAMOND_PICKAXE;
        if (name.contains("生命") || name.contains("回") || name.contains("再生") || name.contains("复活")
                || name.contains("血")) return Items.GOLDEN_APPLE;
        if (name.contains("雷") || name.contains("雷霆")) return Items.END_ROD;
        if (name.contains("冰") || name.contains("寒") || name.contains("雪")) return Items.ICE;
        if (name.contains("时间") || name.contains("时光") || name.contains("回溯")) return Items.CLOCK;
        if (name.contains("感应") || name.contains("雷达") || name.contains("指南针")) return Items.COMPASS;
        if (name.contains("经验") || name.contains("掉落")) return Items.EXPERIENCE_BOTTLE;
        if (name.contains("卡") || name.contains("赌")) return Items.ENCHANTED_BOOK;
        if (name.contains("爆炸") || name.contains("TNT") || name.contains("床爆")) return Items.TNT;
        if (name.contains("猫") || name.contains("苦力怕")) return Items.GUNPOWDER;
        if (name.contains("蜘蛛")) return Items.SPIDER_EYE;
        if (name.contains("钻石")) return Items.DIAMOND;
        if (name.contains("铁")) return Items.IRON_INGOT;
        if (name.contains("金")) return Items.GOLD_INGOT;
        if (name.contains("幸运")) return Items.EMERALD;
        return null;
    }

    /** 类别行文字 */
    private static String categoryText(Card card) {
        if (card.isExclusive()) {
            return card.exclusiveLabel().replaceAll("§.", "");
        }
        if (card.isInfo()) {
            return "信息 · " + (card.durationTicks / 20) + "s";
        }
        switch (card.type) {
            case ITEM: return "物品";
            case MECHANIC: return "机制 · 整局";
            default: return "数值 · 整局";
        }
    }

    /** 卡名颜色：按稀有度 */
    private static int nameColor(Card card) {
        if (card.isExclusive()) {
            return COL_GOLD;
        }
        switch (card.rarity) {
            case ULTIMATE: return 0xFFFF6655;
            case LEGENDARY: return 0xFFFFB347;
            case RARE: return 0xFFE08CFF;
            default: return COL_TEXT;
        }
    }

    /** 去掉颜色代码，便于居中计算宽度 */
    private static String plain(String s) {
        return s.replaceAll("§.", "");
    }

    /** 按像素宽度折行绘制 */
    private static void wrap(GuiGraphicsExtractor g, Font font, String value, int x,
                             int[] cursor, int maxWidth, int color, int lineHeight) {
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            String test = line.toString() + c;
            if (font.width(test) > maxWidth && line.length() > 0) {
                g.text(font, line.toString(), x, cursor[0], color);
                cursor[0] += lineHeight;
                line.setLength(0);
                line.append(c);
            } else {
                line.append(c);
            }
        }
        if (line.length() > 0) {
            g.text(font, line.toString(), x, cursor[0], color);
            cursor[0] += lineHeight;
        }
    }
}
