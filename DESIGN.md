# LoveZS 前端设计规范（v4.0 · Starlight Liquid Glass）

> 本文件是 LoveZS 前端的视觉与互动设计契约，配套机器可读事实源 [`design-system.json`](./design-system.json) 与自动校验脚本 [`frontend_vue/scripts/check-design-tokens.mjs`](./frontend_vue/scripts/check-design-tokens.mjs)。

---

## 1. 设计理念与双主题方向

- **定位**：私人浪漫回忆空间（照片墙、恋爱日记、重要日倒数、双人数字炸弹）。
- **默认主题（`dark`）：Starlight Liquid Glass（深邃星海液态玻璃）**
  - 中性曜石黑底色（`#0b0b0e`）、M3 五阶石墨灰表面（`#16161b`–`#2d2d36`）、柔亮玫瑰（`#e86a96`）搭配高对比深色主按钮文字（`--on-accent: #1d0911`，WCAG AA ≥ 6.3:1）、香槟暖金（`#dfb984`），叠加呼吸极光（`--aurora-1..3`）与交互星海画布。
- **浅色主题（`light`）：Apple Editorial Porcelain（奶油暖白）**
  - 温润瓷白画布（`#fbf9f6`）、纯净高光卡片（`#ffffff`）、玫瑰主色（`#c93b6b`）、古铜金（`#8c6126`）、深炭墨文字（`#1c191d`）与漂浮玫瑰花瓣散景。
- **圆形水波扩散主题切换**：侧栏底部与移动端顶栏的主题切换按钮触发 View Transitions API 圆形 `clip-path` 扩散过渡（从点击坐标向外展开，520ms），持久化于 `localStorage['lovezs_theme']`（支持 `?theme=light|dark` 覆盖）。
- **字体分工**：
  - 标题 / 浪漫文案：`--font-serif`（`Cormorant Garamond` + 系统宋体）。
  - 正文 / UI：`--font-sans`（`Inter` + 系统无衬线）。
  - 数字 / 计时器 / 密码 / 统计：`--font-num`（`'Inter', 'SF Pro Display', 'DIN Alternate', -apple-system, BlinkMacSystemFont, 'PingFang SC', sans-serif`），统一使用 `font-variant-numeric: tabular-nums lining-nums`。
- **零闪烁初始化**：`frontend_vue/index.html` 内置同步启动脚本，首帧渲染前即写入 `data-theme`、`theme-color` 与 `data-effects`。

---

## 2. 互动特效体系（默认绚丽、音效关闭）

| 档位 (`data-effects`) | 说明 |
| --- | --- |
| `vivid`（默认） | 满血星海极光/玫瑰花瓣、指针近邻星轨连线、鼠标星尘尾迹、点击绽放爱心、3D 磁吸玻璃倾斜与照片墙流星光环。 |
| `refined` | 降低粒子密度与光晕强度，保留圆形水波切主题与核心按钮粒子反馈，关闭鼠标尾迹与流星。 |
| `minimal` | 停止 `AmbientCanvas` RAF（零 CPU）、禁用 `v-tilt` 倾斜与呼吸动画，适配 `prefers-reduced-motion: reduce`。 |

- **全局引擎**：
  - `src/components/AmbientCanvas.vue`：双层固定画布（背景氛围 `z-index: 0` + 前景粒子 `z-index: 9990`）。
  - `src/utils/fxBus.ts`：统一派发 `hearts` / `confetti` / `fireworks` / `explosion` / `ripple`。
  - `src/directives/tilt.ts`：`v-tilt` 指令提供透视倾斜与跟随高光（`--specular-highlight` / `--glass-rim`）。
  - `src/utils/sound.ts`：保留静音实现；默认及初始化均锁定为关闭，不在界面显示音效开关。
- **核心页面保持简洁原布局**：
  - **登录 / 注册页（`Login.vue` / `Register.vue`）**：右上角不显示悬浮控制胶囊，保留卡片 `v-tilt` 与登录/注册成功爱心粒子。
  - **设置页（`Settings.vue`）**：保持原有 `数据备份 / 关于 / 危险区域` 卡片结构，不额外堆叠主题/特效/音效设置卡片。
  - **心形照片墙（`PhotoWall.vue`）**：macOS Dock 波浪悬浮、灵动岛控制台（**散开星海 ⇄ 聚拢成心**、**心动脉冲**、**随机抽回忆轮盘**）与 **3D 拍立得翻转故事灯箱**。
  - **首页 Bento（`Dashboard.vue`）**：实时跳秒恋爱计时器（点击切换累计小时/心跳）、点击放礼花的进度圆环、12 条 3D 翻转情话盲盒、可点击筛选日记的心情分布条。
  - **日记（`Diaries.vue`）**：保留原画廊布局与 `v-tilt`，收藏即时冒爱心、路由 `mood` 联动筛选（不额外提供拍立得视图切换）。
  - **重要日（`Countdowns.vue`）**：不显示“放礼花庆祝”按钮，改为直接点击里程碑/纪念日大卡片即可燃放烟花彩纸。
  - **数字炸弹（`Games.vue`）**：数字统一使用 `--font-num`，0 命中微震屏、胜利烟花礼花、失败爆破震屏。

---

## 3. Tokens 校验与约束

由 `npm run check:design`（`frontend_vue/scripts/check-design-tokens.mjs`）强制校验：
- `design-system.json` 与 `src/style.css` 默认深色块（`:root, [data-theme='dark']`）及浅色块（`[data-theme='light']`）100% 同步（含 `--font-num`、`--aurora-1..3`、`--specular-highlight`、`--glass-rim`）。
- 触摸热区 `--touch-min >= 44px`、`viewport-fit=cover`、`prefers-reduced-motion: reduce`。
- `index.html` 必须包含 `lovezs_theme` 与 `lovezs_effects` 零闪烁初始化。
- 严禁遗留历史断点 `640px` / `720px` / `768px` / `1180px`；统一使用 M3 断点 `599/839/1199/1599px` 与壳层切换 `767px / 768px`。
- 禁止使用未授权的硬编码暗色补丁；普通文字与主按钮对比度维持 WCAG AA（≥ 4.8:1）。
