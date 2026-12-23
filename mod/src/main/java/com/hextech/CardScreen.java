package com.hextech;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * 三选一卡牌界面（26.3 保留式渲染，像素风格）。
 * 世界暂停、必须选、30 秒超时；点击卡片本身即选择，无额外按钮。
 */
public class CardScreen extends Screen {
    private static final int CARD_W = 160;
    private static final int CARD_H = 190;
    private static final int GAP = 14;
    /** 卡片下方「换」按钮 */
    private static final int REROLL_W = 64;
    private static final int REROLL_H = 16;
    private static final int REROLL_GAP = 6;

    // 像素风配色（ARGB）
    private static final int COL_BG = 0xC8101014;        // 卡片底
    private static final int COL_BORDER_OUT = 0xFF000000; // 外描边
    private static final int COL_BORDER_IN = 0xFFFFFFFF;  // 内高光
    private static final int COL_HEADER = 0xFF2B2B33;    // 标题条
    private static final int COL_DIVIDER = 0xFF555566;   // 分隔线
    private static final int COL_TEXT = 0xFFFFFFFF;
    private static final int COL_GRAY = 0xFFAAAAAA;
    private static final int COL_GOLD = 0xFFFFD700;

    /**
     * 防误触保护：界面弹出后的这段时间内忽略一切选卡输入。
     * 玩家可能正在按住左键挖方块/攻击，弹窗瞬间的点击会被当成选卡。
     */
    private static final long GUARD_MS = 500L;
    private final long openedAt = System.currentTimeMillis();
    /** 本帧是否处于保护期（渲染用，由 extractRenderState 更新） */
    private boolean lockedNow = false;

    public CardScreen() {
        super(Component.literal("§6海克斯速通"));
    }

    /** 是否仍在防误触保护期内 */
    private boolean guardActive() {
        return System.currentTimeMillis() - openedAt < GUARD_MS;
    }

    private int[] layout() {
        int maxW = (this.width - 40 - GAP * 2) / 3;
        int w = Math.min(CARD_W, maxW);
        int h = w * CARD_H / CARD_W;
        int maxH = this.height - 165;
        if (h > maxH) {
            h = Math.max(110, maxH);
            w = h * CARD_W / CARD_H;
        }
        if (w < 90) {
            w = 90;
            h = w * CARD_H / CARD_W;
        }
        int left = this.width / 2 - (w * 3 + GAP * 2) / 2;
        // 整块（卡 + 下方按钮 + 倒计时/提示）垂直居中
        int top = this.height / 2 - (h + 52) / 2;
        if (top < 56) top = 56;
        return new int[] { left, top, w, h };
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        g.fill(0, 0, this.width, this.height, 0x9008080C);

        // 防误触保护期内：不高亮悬停卡片，也不接受选卡输入
        boolean locked = guardActive();
        this.lockedNow = locked;

        if (HexManager.isStarterDraft()) {
            drawStarterDraft(g, mouseX, mouseY, locked);
            return;
        }

        Card[] offer = HexManager.getCurrentOffer();
        if (offer == null) return;

        String exclusivePool = HexManager.getCurrentExclusivePool();
        boolean exclusive = exclusivePool != null;

        int[] l = layout();

        // 顶部显示本次抽卡的触发原因；专属池用醒目金色标题
        String reason = HexManager.getDrawReason();
        if (exclusive) {
            String poolName = poolName(exclusivePool);
            text(g, "§e§l★ " + poolName + " ★", this.width / 2, 18, COL_GOLD, true);
        } else if (reason != null && !reason.isEmpty()) {
            text(g, "§6§l触发：" + reason, this.width / 2, 18, COL_GOLD, true);
        } else {
            text(g, "§6§l海克斯速通§r · 选择一张卡牌", this.width / 2, 18, COL_GOLD, true);
        }
        text(g, exclusive ? "§e专属卡 · 世界已暂停 · 必须选 1 张"
                : "§8世界已暂停 · 必须选择一张", this.width / 2, 34, COL_GRAY, true);

        for (int i = 0; i < 3; i++) {
            int x = l[0] + i * (l[2] + GAP);
            boolean hover = !locked && mouseX >= x && mouseX < x + l[2]
                    && mouseY >= l[1] && mouseY < l[1] + l[3];
            drawCard(g, offer[i], x, l[1], l[2], l[3], hover, i, mouseX, mouseY);
        }

        int controlY = l[1] + l[3] + REROLL_GAP + REROLL_H + 8;
        int countdown = HexManager.getCardCountdown();
        if (countdown > 0) {
            int seconds = (countdown + 19) / 20;
            text(g, "§e" + seconds + " 秒后随机选择", this.width / 2, controlY, 0xFFDDDDDD, true);
        } else {
            // 专属池不限时：不会随机代选，必须玩家自己点
            text(g, "§e不限时 · 请手动选择", this.width / 2, controlY, 0xFFDDDDDD, true);
        }
        if (locked) {
            text(g, "§c防误触保护中 · 0.5 秒后可选择", this.width / 2, controlY + 14, COL_GRAY, true);
        } else {
            text(g, "§7[1/2/3] 选卡 · 卡片下方「换」可重抽一次 · G 卡组",
                    this.width / 2, controlY + 14, COL_GRAY, true);
        }
    }

    /** 专属抽卡池显示名 */
    private String poolName(String pool) {
        if ("nether".equals(pool)) return "地狱专属卡池";
        if ("pr".equals(pool)) return "PR专属卡池";
        if ("end".equals(pool)) return "末地专属卡池";
        if ("starter".equals(pool)) return "开局专属卡池";
        return "专属卡池";
    }

    /** 沿矩形画 t 像素粗的描边（只画四条边，不填充内部） */
    private void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int color, int t) {
        g.fill(x, y, x + w, y + t, color);
        g.fill(x, y + h - t, x + w, y + h, color);
        g.fill(x, y + t, x + t, y + h - t, color);
        g.fill(x + w - t, y + t, x + w, y + h - t, color);
    }

    /** 开局 9 选 3 的网格布局：3 列 3 行，横版卡保持 380:200 比例并随屏幕自适应 */
    private int[] starterGrid() {
        int gap = 8;
        int top = 44;
        int available = this.height - top - 18;
        int ch = Math.min(94, (available - gap * 2) / 3);
        if (ch < 34) ch = 34;
        int cw = Math.min(178, (this.width - 24 - gap * 2) / 3);
        cw = Math.min(cw, Math.max(60, ch * 380 / 200));
        if (cw < 60) cw = 60;
        int totalH = ch * 3 + gap * 2;
        // 屏幕高时九宫格垂直居中（标题固定顶部）
        int free = this.height - 44 - 20 - totalH;
        if (free > 0) top += free / 2;
        int totalW = cw * 3 + gap * 2;
        int left = Math.max(6, this.width / 2 - totalW / 2);
        return new int[] { left, top, cw, ch, gap };
    }

    /** 开局 9 选 3：三行三列，点击切换选中，选满 3 张自动确认 */
    private void drawStarterDraft(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean locked) {
        Card[] cards = HexManager.getStarterDraft();
        if (cards == null) return;
        int[] grid = starterGrid();
        int left = grid[0], top = grid[1], cw = grid[2], ch = grid[3], gap = grid[4];
        int totalW = cw * 3 + gap * 2;
        int totalH = ch * 3 + gap * 2;

        // 柔和背板 + 细金线（替掉原来那块粗黄外框，让九张金框卡本身发亮）
        // 背板上沿留到 y=39 以下，别压到"已选 X / 3"那行和金色槽位
        g.fill(left - 5, top - 5, left + totalW + 5, top + totalH + 5, 0x8C0A0806);
        outline(g, left - 6, top - 6, totalW + 12, totalH + 12, 0x66FFD24A, 1);

        text(g, "§e§l★ 开局专属卡池 ★ 从 9 张中选 3 张", this.width / 2, 12, COL_GOLD, true);

        // 已选进度：文字 + 三个金色槽位
        int picked = HexManager.getStarterPickedCount();
        String countText = "已选 " + picked + " / 3 · 世界已暂停";
        int tw = this.font.width(countText);
        int pipsW = 3 * 10 + 2 * 2;
        int sx = this.width / 2 - (tw + 8 + pipsW) / 2;
        g.text(this.font, "§e" + countText, sx, 28, 0xFFDDDDDD);
        int px = sx + tw + 8;
        for (int i = 0; i < 3; i++) {
            boolean on = i < picked;
            g.fill(px, 27, px + 10, 37, on ? 0xFFFFD700 : 0xFF6E5A26);
            g.fill(px + 2, 29, px + 8, 35, on ? 0xFF66FF7A : 0xFF141008);
            px += 12;
        }

        for (int i = 0; i < cards.length; i++) {
            int col = i % 3;
            int row = i / 3;
            int x = left + col * (cw + gap);
            int y = top + row * (ch + gap);
            boolean hover = !locked && mouseX >= x && mouseX < x + cw
                    && mouseY >= y && mouseY < y + ch;
            boolean selected = HexManager.isStarterPicked(i);
            drawDraftCard(g, cards[i], x, y, cw, ch, hover, selected, i);
        }
        text(g, locked ? "§c防误触保护中 · 0.5 秒后可选择"
                        : "§7点击卡片选中 / 取消 · 选满 3 张自动确认",
                this.width / 2, top + totalH + 4, COL_GRAY, true);
    }

    private void drawDraftCard(GuiGraphicsExtractor g, Card card, int x, int y,
                               int w, int h, boolean hover, boolean selected, int index) {
        int rc = card.rarityColor();

        // 金块材质横版卡面 + 专属动效（与主选卡同一套：呼吸/扫光/金芒）
        CardRenderer.drawStarterDraftCard(g, x, y, w, h, index);

        // 悬停 / 选中描边
        if (selected) {
            outline(g, x - 2, y - 2, w + 4, h + 4, 0xFF66FF7A, 2);
        } else if (hover) {
            outline(g, x - 2, y - 2, w + 4, h + 4, 0xFFFFEDB0, 1);
        }

        // 标题行：专属 [n] + 已选
        text(g, card.rarityLabel() + "  §8[" + (index + 1) + "]", x + 12, y + 10, rc, false);
        if (selected) {
            String sel = "✓ 已选";
            g.text(this.font, "§a§l" + sel, x + w - 12 - this.font.width(sel), y + 10, 0xFF66FF66);
        }

        // 物品图标 + 卡名
        CardRenderer.drawDraftIcon(g, card, x + 12, y + 21, 16);
        g.text(this.font, card.rarityColorPrefix() + card.name, x + 32, y + 22, COL_TEXT);

        // 分隔线 + 描述
        g.fill(x + 12, y + 39, x + w - 12, y + 40, 0x99B08A2A);
        int[] cursor = new int[] { y + 43 };
        String[] lines = card.desc.split(" / ");
        for (String line : lines) {
            boolean negative = line.contains("−") || line.contains("-")
                    || (line.contains("耗") && !line.contains("不"));
            drawWrapped(g, line, x + 12, cursor, w - 24, negative ? 0xFFFF6666 : 0xFF66DD66, 10);
            cursor[0] += 1;
        }
    }

    private void drawCard(GuiGraphicsExtractor g, Card card, int x, int y, int w, int h,
                          boolean hover, int index, int mouseX, int mouseY) {
        // 卡面：五档材质边框贴图（透明底）+ 代码填字
        CardRenderer.draw(g, this.font, card, x, y, w, h, hover);

        // 每张卡下方一个简单的「换」按钮（重抽一次）
        boolean used = HexManager.hasRerolledOffer(index);
        int bw = Math.min(REROLL_W, w);
        int bx = x + (w - bw) / 2;
        int by = y + h + REROLL_GAP;
        boolean bhover = !lockedNow && !used && mouseX >= bx && mouseX < bx + bw
                && mouseY >= by && mouseY < by + REROLL_H;
        int bg = used ? 0xFF232327 : (bhover ? 0xFF4A4A57 : 0xFF33333C);
        g.fill(bx, by, bx + bw, by + REROLL_H, bg);
        int edgeL = used ? 0xFF3A3A40 : (bhover ? 0xFFFFE066 : 0xFF8A8A98);
        int edgeD = used ? 0xFF18181C : 0xFF15151A;
        g.fill(bx, by, bx + bw, by + 1, edgeL);
        g.fill(bx, by, bx + 1, by + REROLL_H, edgeL);
        g.fill(bx, by + REROLL_H - 1, bx + bw, by + REROLL_H, edgeD);
        g.fill(bx + bw - 1, by, bx + bw, by + REROLL_H, edgeD);
        g.centeredText(this.font, used ? "已换" : "换", bx + bw / 2, by + (REROLL_H - 8) / 2,
                used ? 0xFF777777 : 0xFFFFFFFF);
    }

    private void drawWrapped(GuiGraphicsExtractor g, String value, int x, int[] cursor,
                             int maxWidth, int color, int lineHeight) {
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            String test = line.toString() + c;
            if (this.font.width(test) > maxWidth && line.length() > 0) {
                g.text(this.font, line.toString(), x, cursor[0], color);
                cursor[0] += lineHeight;
                line.setLength(0);
                line.append(c);
            } else {
                line.append(c);
            }
        }
        if (line.length() > 0) {
            g.text(this.font, line.toString(), x, cursor[0], color);
            cursor[0] += lineHeight;
        }
    }

    private void text(GuiGraphicsExtractor g, String value, int x, int y, int color, boolean center) {
        if (center) {
            g.centeredText(this.font, value, x, y, color);
        } else {
            g.text(this.font, value, x, y, color);
        }
    }

    private boolean inRerollButton(int index, double mouseX, double mouseY, int[] l) {
        int x = l[0] + index * (l[2] + GAP);
        int bw = Math.min(REROLL_W, l[2]);
        int bx = x + (l[2] - bw) / 2;
        int by = l[1] + l[3] + REROLL_GAP;
        return mouseX >= bx && mouseX < bx + bw
                && mouseY >= by && mouseY < by + REROLL_H;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        // 防误触：弹窗后 1 秒内的点击一律吞掉（玩家很可能还按着左键在挖方块/攻击）
        if (guardActive()) return true;
        // 26.3：左键 button()==1（原版 isValidClickButton 同样是 ==1）
        if (event.button() != 1) return false;
        if (HexManager.isStarterDraft()) {
            Card[] cards = HexManager.getStarterDraft();
            int[] grid = starterGrid();
            int left = grid[0], top = grid[1], cw = grid[2], ch = grid[3], gap = grid[4];
            for (int i = 0; i < cards.length; i++) {
                int x = left + (i % 3) * (cw + gap);
                int y = top + (i / 3) * (ch + gap);
                if (event.x() >= x && event.x() < x + cw && event.y() >= y && event.y() < y + ch) {
                    HexManager.toggleStarterPick(i);
                    return true;
                }
            }
            return false;
        }
        Card[] offer = HexManager.getCurrentOffer();
        if (offer == null) return false;
        int[] l = layout();
        for (int i = 0; i < 3; i++) {
            int x = l[0] + i * (l[2] + GAP);
            // 先判断「换一次」按钮，避免点到按钮却把这张卡选了
            if (inRerollButton(i, event.x(), event.y(), l)) {
                HexManager.rerollOfferCard(i);
                return true;
            }
            if (event.x() >= x && event.x() < x + l[2] && event.y() >= l[1] && event.y() < l[1] + l[3]) {
                HexManager.chooseCard(offer[i]);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int k = event.key(); // 26.3：数字 1/2/3 = 49/50/51
        if (HexManager.isStarterDraft()) {
            // 数字 1-9 切换对应卡选中
            if (k >= 49 && k <= 57) {
                // 防误触：保护期内吞掉选卡键，不做任何切换
                if (guardActive()) return true;
                HexManager.toggleStarterPick(k - 49);
                return true;
            }
            return super.keyPressed(event);
        }
        Card[] offer = HexManager.getCurrentOffer();
        if (offer != null && k >= 49 && k <= 51) {
            // 防误触：保护期内吞掉选卡键
            if (guardActive()) return true;
            HexManager.chooseCard(offer[k - 49]);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }
}
