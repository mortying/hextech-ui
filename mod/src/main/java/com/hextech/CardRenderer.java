package com.hextech;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * 卡面绘制：五档精美卡面贴图（真实 MC 材质边框）+ 代码填字。
 *
 * 关键：26.3 下 mod 的 assets 不进资源管理器（日志只有 vanilla 包），
 * 无论独立纹理注册还是注入图集都取不到贴图 → 紫黑。
 * 因此这里完全绕过资源管理器与图集：用 classloader 直接从 jar 读 PNG，
 * 自己建 GpuTexture / GpuTextureView，再用 blit(GpuTextureView,...) 绘制。
 *
 * 贴图本身已画好：材质边框 + 稀有度横幅框 + 插画框 + 描述框（四角透明）。
 * 代码只负责在预留区域里填文字 / 物品图标。
 *
 * 版式（2x 坐标基准 380x452，绘制时按实际卡宽高等比缩放）：
 *   稀有度横幅 (32,30,316,28) → 卡名区 (y64,h40) → 插画区 (36,108,308,150)
 *   → 类别行 (y266,h26) → 描述框 (32,296,316,126)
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

    /** jar 内卡面 PNG 路径（classloader 读取，不经资源管理器） */
    private static final String PATH_COMMON = "/assets/hextech/textures/gui/card_common.png";
    private static final String PATH_RARE = "/assets/hextech/textures/gui/card_rare.png";
    private static final String PATH_LEGENDARY = "/assets/hextech/textures/gui/card_legendary.png";
    private static final String PATH_ULTIMATE = "/assets/hextech/textures/gui/card_ultimate.png";
    private static final String PATH_EXCLUSIVE = "/assets/hextech/textures/gui/card_exclusive.png";

    /** 已建好的卡面纹理缓存（key=jar 内路径）。仅渲染线程访问，无需加锁。 */
    private static final Map<String, GpuTextureView> TEXTURES = new HashMap<>();
    private static GpuSampler SAMPLER;
    private static boolean loggedResult = false;

    private static final int COL_TEXT = 0xFFFFFFFF;
    private static final int COL_GOLD = 0xFFFFD700;
    private static final int COL_GREEN = 0xFF66DD66;
    private static final int COL_RED = 0xFFFF6666;
    private static final int COL_YELLOW = 0xFFFFD24A;

    private CardRenderer() {}

    /** 按稀有度取卡面 jar 内路径；专属卡用金块档 */
    private static String pathFor(Card card) {
        if (card.isExclusive()) {
            return PATH_EXCLUSIVE;
        }
        switch (card.rarity) {
            case ULTIMATE: return PATH_ULTIMATE;
            case LEGENDARY: return PATH_LEGENDARY;
            case RARE: return PATH_RARE;
            default: return PATH_COMMON;
        }
    }

    /**
     * 取（或首次创建）卡面纹理的 GpuTextureView。
     *
     * 完全绕过资源管理器与图集：用 classloader 从 mod jar 直接读 PNG，
     * NativeImage.read → GpuDevice.createTexture → createTextureView → writeToTexture → submit。
     * 必须在渲染线程调用（draw 由 GUI 渲染触发，天然满足）。
     * 失败返回 null，draw 退化为纯色铺底（绝不紫黑）。
     */
    private static GpuTextureView textureFor(String jarPath) {
        GpuTextureView cached = TEXTURES.get(jarPath);
        if (cached != null && !cached.isClosed()) {
            return cached;
        }
        try {
            InputStream in = CardRenderer.class.getResourceAsStream(jarPath);
            if (in == null) {
                if (!loggedResult) {
                    loggedResult = true;
                    System.out.println("[hextech/card] 读不到卡面资源 " + jarPath);
                }
                return null;
            }
            NativeImage image;
            try {
                image = NativeImage.read(in);
            } finally {
                in.close();
            }
            int w = image.getWidth();
            int h = image.getHeight();
            GpuDevice device = RenderSystem.getDevice();
            GpuTexture tex = device.createTexture(
                    () -> "hextech/card" + jarPath, 5, GpuFormat.RGBA8_UNORM, w, h, 1, 1);
            GpuTextureView view = device.createTextureView(tex);
            // 关键：必须 submit，否则命令被丢弃，纹理内容全 0（视图有效但全透明）
            CommandEncoder encoder = device.createCommandEncoder();
            encoder.writeToTexture(tex, image);
            encoder.submit();
            image.close();
            if (SAMPLER == null) {
                SAMPLER = RenderSystem.getSamplerCache().getSampler(
                        AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE,
                        FilterMode.NEAREST, FilterMode.NEAREST, false);
            }
            TEXTURES.put(jarPath, view);
            if (!loggedResult) {
                loggedResult = true;
                System.out.println("[hextech/card] 卡面纹理就绪 " + jarPath + " " + w + "x" + h);
            }
            return view;
        } catch (Throwable t) {
            if (!loggedResult) {
                loggedResult = true;
                System.out.println("[hextech/card] 建卡面纹理失败 " + jarPath + " : " + t);
            }
            return null;
        }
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
        int frameColor = card.rarityColor();

        // 1) 精美卡面：整张 PNG 铺满卡位，1:1 还原用户点头的五档边框。
        //    贴图已画好边框/横幅框/插画框/描述框，不叠加黑遮罩，保持原色清晰。
        GpuTextureView view = textureFor(pathFor(card));
        if (view != null && SAMPLER != null) {
            g.blit(view, SAMPLER, x, y, w, h, 0.0F, 0.0F, 1.0F, 1.0F);
        } else {
            // 兜底：纹理建不起来时用纯稀有度色铺底（仍能显示，绝不紫黑）
            g.fill(x, y, x + w, y + h, frameColor);
        }

        // 悬停：外圈金色描边
        if (hover) {
            g.fill(x - 2, y - 2, x + w + 2, y - 1, COL_GOLD);
            g.fill(x - 2, y + h + 1, x + w + 2, y + h + 2, COL_GOLD);
            g.fill(x - 2, y - 1, x - 1, y + h + 1, COL_GOLD);
            g.fill(x + w + 1, y - 1, x + w + 2, y + h + 1, COL_GOLD);
        }

        // 2) 稀有度横幅文字（横幅框已在贴图里）
        int bx = x + sx(BANNER_X, w), by = y + sy(BANNER_Y, h);
        int bw = sx(BANNER_W, w), bh = sy(BANNER_H, h);
        String label = plain(card.rarityLabel());
        g.centeredText(font, label, bx + bw / 2, by + (bh - 8) / 2, card.rarityColor());

        // 3) 卡名（居中，稀有度色）
        int nameY = y + sy(NAME_Y, h) + (sy(NAME_H, h) - 8) / 2;
        g.centeredText(font, card.name, x + w / 2, nameY, nameColor(card));

        // 4) 插画区：物品图标（插画框已在贴图里）
        int ax = x + sx(ART_X, w), ay = y + sy(ART_Y, h);
        int aw = sx(ART_W, w), ah = sy(ART_H, h);
        drawArt(g, card, ax, ay, aw, ah);

        // 5) 类别行（图标 + 黄字）
        int cy = y + sy(CAT_Y, h) + (sy(CAT_H, h) - 8) / 2;
        String cat = categoryText(card);
        int catW = font.width(cat);
        int iconX = x + w / 2 - (catW + 12) / 2;
        g.fill(iconX, cy + 2, iconX + 6, cy + 8, COL_YELLOW);
        g.text(font, cat, iconX + 12, cy, COL_YELLOW);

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
            wrap(g, font, line, dx, cursor, maxW, negative ? COL_RED : COL_GREEN, 11);
            cursor[0] += 2;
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
        ItemStack icon = iconFor(card);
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
