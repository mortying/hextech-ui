# 海克斯速通 · UI 仓库

选卡界面（五档卡面）的设计与实现，独立于主 Mod 仓库，方便换电脑继续做 UI。

- 主 Mod 仓库（卡片 / buff / 机制）：`https://github.com/mortying/-mc`
- 种子库仓库（网页 + 筛种工具）：`https://github.com/mortying/hextech-seed-library`
- **本仓库（UI）**：`https://github.com/mortying/hextech-ui`

## 目录

| 路径 | 内容 |
|---|---|
| `frames/` | 卡面贴图生成器（Python + Pillow）、从原版 jar 提取的真实方块材质、产出图 |
| `frames/gen_frames3.py` | **当前在用**：v3 生成器，五档材质边框 → `frames/out/` |
| `frames/gen_anim.py` | 夯级 8 帧彩色流光生成器（复用 `gen_frames3.render_card`，首帧 == 静态卡面）→ `frames/anim_out/` |
| `frames/gen_draft.py` | 开局 9 选 3 专属卡池的横版金框卡面底图（380×200）→ `frames/out/card_draft_starter.png` |
| `frames/gen_frames.py` | v1 旧版生成器（保留备查，已被 v3 取代） |
| `frames/realtex/` | 原版 16×16 方块纹理（stone / diamond_block / netherite_block / gold_block / end_portal 等） |
| `frames/out/` | 五档静态卡面 380×452 透明底 PNG |
| `frames/anim_out/` | 夯级彩色流光动画 8 帧（`card_ultimate_0..7.png`） |
| `mod/` | Mod 侧渲染代码与贴图资源，结构与主仓库 `src263/` 对应 |
| `mod/src/main/java/com/hextech/CardRenderer.java` | 卡面绘制：GUI 图集 sprite + 代码填字 + 档位动效 |
| `mod/src/main/java/com/hextech/CardScreen.java` | 主选卡界面与开局 9 选 3 界面（文字、图标、选中/悬停态） |
| `mod/src/main/resources/assets/hextech/textures/gui/sprites/` | 当前 CardRenderer 用的 GUI 图集 sprite（5 静态 + 8 夯级动画帧 + 开局横版卡 `card_draft_starter.png` + 5 张禁卡灰阶卡面 `card_*_gray.png`） |
| `mod/src/main/resources/assets/hextech/textures/gui/` | 旧方案（自建纹理）同名副本，保留备查，当前代码不读取 |
| `参考/` | 用户点头过的设计参考图、UI 规格、miora 设计稿 |

## 五档边框（用户 2026-12-18 已定）

| 档位 | 边框材质 | 文件 |
|---|---|---|
| 普通 | 石头 | `card_common.png` |
| 稀有 | 钻石块 | `card_rare.png` |
| 传说 | 下界合金块 + 附魔紫光 | `card_legendary.png` |
| 夯级 | 下界之星彩色流光（彩色渐变，程序生成） | `card_ultimate.png` / `card_ultimate_0..7.png` |
| 专属 | 金块 | `card_exclusive.png` |

设计原则（`参考/UI规格.md`）：
- MC 原生像素风，克制不花哨；材质边框 + 像素图标 + 中文文案。
- **卡面内部统一深色底**，不按类别给底色；类别只用一个小像素图标区分。
- 稀有度只靠边框材质区分，玩家一眼就懂。
- 参考图里的费用数字、「法术·移动」这类类型行、描述文字都是生图 AI 编的，**不要照抄**。

## 卡面版式（2x 坐标基准 380×452）

```
稀有度横幅 (32,30,316,28) → 卡名区 (y64,h40) → 插画区 (36,108,308,150)
→ 类别行 (y266,h26) → 描述框 (32,296,316,126)
```

贴图已画好边框 / 横幅框 / 插画框 / 描述框（四角 alpha=0），`CardRenderer` 只负责往预留区域里填文字和物品图标。

## 档位动效（CardRenderer 内，越高级越炫）

| 档位 | 动效 |
|---|---|
| 普通 | 静止 |
| 稀有 | 青色外光呼吸（约 1.9s 一个周期） |
| 传说 | 紫光呼吸 + 星芒闪动（24 颗、各自相位不同） |
| 夯级 | 8 帧彩色流光轮播（130ms/帧，约 1.04s 一圈）+ 星芒闪动 + 外光呼吸 |
| 专属 | 金色扫光沿四条边循环（2.6s）+ 金芒闪动 + 外光呼吸 |

动效都在 `CardRenderer.drawTierFx` 里用 `GuiGraphicsExtractor.fill` 叠在卡面边框上，不依赖额外帧贴图（除夯级 8 帧）。

## 开局 9 选 3 专属卡池

- 横版金框卡面：`frames/out/card_draft_starter.png`（380×200，金块材质边框 16px + 外发光）。
- `CardRenderer.drawStarterDraftCard` 负责底图 + 专属动效（呼吸/金色扫光/金芒，按卡序错开相位），`drawDraftIcon` 复用主卡物品图标映射。
- `CardScreen.drawStarterDraft/drawDraftCard` 填文字：标题行 + 物品图标 + 卡名 + 分隔线 + 描述；选中为绿色描边 +「✓ 已选」，悬停为金白描边，顶部有 3 个已选槽位。

## 重新生成卡面

```bash
cd frames
python gen_frames3.py     # 五档静态 → out/card_*.png（也可跟输出子目录名出样图）
python gen_anim.py        # 夯级 8 帧 → anim_out/card_ultimate_0..7.png
```

依赖 Pillow。`realtex/` 里的材质来自 `minecraft-26.3-client.jar` 的 `assets/minecraft/textures/block/`。

改完贴图后复制到 `mod/src/main/resources/assets/hextech/textures/gui/sprites/` 与主仓库 `src263/main/resources/assets/hextech/textures/gui/sprites/`，再回主仓库编译部署。

## 换电脑

见 `换电脑同步协议.md`。暗号：**`pull` = 我要走了（commit + push）**，**`push` = 我到了（fetch + pull）**。
