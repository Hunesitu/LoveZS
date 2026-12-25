# LoveZS 设计系统规范（DESIGN.md）

本文档是 **LoveZS** 前端的永久设计规范与唯一事实源。所有新建或修改的 Vue 页面、组件与样式必须先遵守本规范，并与 [`design-system.json`](./design-system.json) 和 [`frontend_vue/src/style.css`](./frontend_vue/src/style.css) 中的 `:root` Tokens 保持一致。

---

## 1. 项目定位与设计灵魂

- **产品定位**：面向情侣的私人浪漫回忆空间（日记、照片墙、重要日倒计时、互动小游戏），兼顾桌面端与移动端 Web 浏览。
- **技术栈**：Vue 3 + TypeScript + Vite（CSS Custom Properties 为主要 Token 载体，保留现有自托管字体与原生 View Transitions 动效）。
- **品牌灵魂 — 暗夜放映厅（Projection Room）**：
  - 必须保留 LoveZS 的高辨识度视觉气质，避免套用通用大厂规范后变得千篇一律：
    - 深邃影院夜幕底色（`--page: #05050b`），叠极轻星点与径向光晕。
    - **单光源原则**：卡片渐变只作右上角一盏柔和玫瑰灯晕（`rgba(239, 111, 169, 0.12)`），不做满屏花哨壁纸。
    - 香槟金（`--gold: #f5c88f`）克制用于 Kicker 眉标、引语、星光细节与关键强调；玫瑰粉（`--rose` / `--rose-bright`）用于主交互与情感焦点。
    - 字体对比：自托管拉丁衬线 `Cormorant Garamond` + 中文宋体回退作展示标题与情绪短句；自托管 `Inter` + 系统无衬线中文字体作正文与界面控件。
    - 通透毛玻璃面板（`backdrop-filter: blur(18px)`）与柔和克制的入场/共享元素动效，全面适配 `prefers-reduced-motion: reduce`。

---

## 2. 六大官方设计体系评估与选型（防冲突原则）

在评估 Apple HIG、Google Material Design 3、Microsoft Fluent 2、IBM Carbon、Atlassian Design System 与 Ant Design 后，LoveZS 采用 **2 套主体系 + 其余明确边界**：

| 设计体系 | 定位 | 在 LoveZS 中的角色与约束 |
| --- | --- | --- |
| **Apple Human Interface Guidelines (Layout)** | 个人/内容型与多端优雅体验 | **主体系 ①**：视觉层级（自上而下/由首至尾阅读顺序、对齐即关联、缩进即从属）、媒体页渐进式披露、浮层控件与内容分层（毛玻璃）、安全区适配（`viewport-fit=cover` + `env(safe-area-inset-*)`）、舒适阅读行宽（`720px` / `920px`）、最小触摸目标 **`44×44px`**。 |
| **Google Material Design 3 (Adaptive Layouts & Breakpoints)** | 跨手机/平板/桌面的自适应结构 | **主体系 ②**：5 档官方视口断点（`Compact` / `Medium` / `Expanded` / `Large` / `Extra-large`）、面板数量切换规则、3 种规范布局映射（Feed / List-detail / Supporting pane），以及接近性、相似性、隐式/显式分组与留白原则。 |
| **Microsoft Fluent 2** | 效率工具与 Windows 桌面体系 | **仅共享 `4px` 基础间距韵律**（`4/8/12/16/20/24/32/40/48/64px`）。**禁止**引入 Fluent 的 6 档断点（`479/639/1023/1365/1919`）与 Windows 风格控件壳层。 |
| **IBM Carbon Design System** | 企业级信息密集应用 | **不作为主体系**。**禁止**引入 Carbon 密集型表格密度、2x Grid 数据后台风格或 `2px` 极小微间距；LoveZS 始终保持宁静、有呼吸感的留白。 |
| **Atlassian Design System** | 复杂协作 SaaS 空间管理 | **仅借鉴三段式间距心智**（Small `4–8px` 组件内 / Medium `12–24px` 组件间 / Large `32–64px` 区块间）。**禁止**引入 `space.100` / `space.200` 等重复 Token 别名。 |
| **Ant Design** | 管理后台与 24 栏数据看板 | **不作为主体系**。**禁止**引入 24 栏管理后台栅格与重表格/表单 Chrome；LoveZS 统一使用 CSS Grid Bento / `auto-fit` 与 M3 自适应面板。 |

---

## 3. 统一 Design Tokens 规范（唯一事实源）

- 机器校验基线：[`design-system.json`](./design-system.json) 中的 `cssTokens` 与 [`frontend_vue/src/style.css`](./frontend_vue/src/style.css) `:root` **必须 1:1 严格一致**（由 `npm run check:design` 自动校验）。
- **硬性禁令**：新建或修改组件时，**禁止**随意写死非标间距（如 `13px`、`18px`、`26px`）、非标圆角（如 `7px`、`14px`、`18px`）、任意字号、硬编码色值（已定义语义 Token 的场景）以及高度/宽度小于 `44px` 的主要可点击控件。
- 旧版别名（如 `--pink-*`、`--text-primary`、`--bg-soft`、`--border-soft`、`--shadow-soft`）仅用于向后兼容存量页面，**新代码一律使用下方标准 Token**。

### 3.1 色彩 Tokens

| 分类 | Token | 值 | 用途 |
| --- | --- | --- | --- |
| 画布 | `--page` | `#05050b` | 主背景影院黑 |
| 画布 | `--page-2` | `#0c0a16` | 次级深色底 |
| 表面 | `--panel` | `rgba(18, 13, 24, 0.88)` | 主面板/卡片底 |
| 表面 | `--panel-soft` | `rgba(25, 18, 34, 0.74)` | 柔和次级面板 |
| 表面 | `--panel-glass` | `rgba(38, 24, 50, 0.72)` | 浮层毛玻璃控件底 |
| 表面 | `--panel-strong` | `rgba(13, 10, 18, 0.96)` | 高不透明度弹层/菜单 |
| 品牌 | `--rose` | `#ef6fa9` | 品牌主色、徽章、主按钮渐变 |
| 品牌 | `--rose-bright` | `#ff9ac8` | 高亮强调、激活态、悬停链接 |
| 品牌 | `--rose-soft` | `rgba(239, 111, 169, 0.18)` | 柔和标签/高亮底色 |
| 辅色 | `--violet` | `#8b68ff` | 主按钮渐变起色、夜幕氛围光 |
| 辅色 | `--orchid` | `#be64c9` | 装饰性过渡色 |
| 辅色 | `--gold` | `#f5c88f` | Kicker 眉标、引语、重要日与星光强调 |
| 辅色 | `--gold-soft` | `rgba(245, 200, 143, 0.18)` | 金色柔光底色 |
| 文字 | `--ink` | `#fbf7ff` | 主标题、核心正文（最高对比度） |
| 文字 | `--ink-soft` | `#cfc5dd` | 次级正文、说明文字、常规按钮文字 |
| 文字 | `--ink-muted` | `#8d849e` | 辅助信息、元信息、时间戳 |
| 文字 | `--ink-dim` | `#5a5466` | 弱化占位、极次要装饰文字 |
| 边线 | `--line` | `rgba(255, 255, 255, 0.1)` | 默认卡片/控件描边 |
| 边线 | `--line-strong` | `rgba(255, 143, 200, 0.34)` | 悬停、聚焦与激活态描边 |
| 语义 | `--success` | `#8be6bd` | 成功状态 |
| 语义 | `--warning` | `#f5c88f` | 警告/提醒（复用香槟金） |
| 语义 | `--danger` | `#ff7f9a` | 错误/危险操作 |
| 语义 | `--info` | `#9fc8ff` | 提示信息 |

### 3.2 字体与字阶 Tokens

- 衬线展示：`--font-serif: 'Cormorant Garamond', 'Noto Serif SC', 'Songti SC', 'STSong', 'SimSun', Georgia, serif`
- 无衬线正文：`--font-sans: 'Inter', 'Noto Sans SC', -apple-system, BlinkMacSystemFont, 'Segoe UI', 'PingFang SC', '微软雅黑', sans-serif`

| Token | 值 | 典型用途 |
| --- | --- | --- |
| `--text-xs` | `0.75rem` (12px) | 标签、徽章、Kicker、辅助元信息 |
| `--text-sm` | `0.875rem` (14px) | 按钮、表单标签、次级正文 |
| `--text-base` | `1rem` (16px) | 主正文（移动端避免小于 16px 触发 iOS 自动缩放） |
| `--text-lg` | `1.125rem` (18px) | 小节标题、卡片主标题 |
| `--text-xl` | `1.25rem` (20px) | 模态标题、重点数字 |
| `--text-2xl` | `1.5rem` (24px) | 移动端页面标题、认证卡片标题 |
| `--text-3xl` | `2rem` (32px) | 桌面端页面主标题 |
| `--leading-tight` | `1.2` | 标题 |
| `--leading-normal` | `1.6` | 常规界面说明与正文 |
| `--leading-relaxed` | `1.75` | 长文日记阅读与引语 |

### 3.3 间距刻度（4px / 0.25rem 基准）

| 分组 | Token | rem | px | 典型用法 |
| --- | --- | --- | --- | --- |
| Small（组件内） | `--space-0` | `0` | `0` | 重置 |
| Small（组件内） | `--space-1` | `0.25rem` | `4px` | 微间距、紧凑图标偏移 |
| Small（组件内） | `--space-2` | `0.5rem` | `8px` | 图标与文字间距、标签与输入框间距、按钮内竖向留白 |
| Medium（组件间） | `--space-3` | `0.75rem` | `12px` | 输入框内左右留白、紧凑列表项间距 |
| Medium（组件间） | `--space-4` | `1rem` | `16px` | Compact 外边距、表单组间距、移动端卡片内边距、基础网格 `gap` |
| Medium（组件间） | `--space-5` | `1.25rem` | `20px` | 按钮水平内边距、页头底部间距、常规 Bento 间距 |
| Medium（组件间） | `--space-6` | `1.5rem` | `24px` | Medium+ 外边距、桌面端卡片内边距 |
| Large（区块间） | `--space-8` | `2rem` | `32px` | 页面区块垂直间隔、认证卡片内边距 |
| Large（区块间） | `--space-10` | `2.5rem` | `40px` | 宽屏主要模块间隔 |
| Large（区块间） | `--space-12` | `3rem` | `48px` | 视觉焦点区留白 |
| Large（区块间） | `--space-16` | `4rem` | `64px` | 独立空状态或大屏章节分隔 |

### 3.4 圆角分级

| Token | 值 | 用途 |
| --- | --- | --- |
| `--radius-xs` | `6px` | 微控件、照片墙爱心小格 |
| `--radius-sm` | `10px` | 按钮、输入框、导航项、小缩略图、共享过渡图片 |
| `--radius-md` | `16px` | 标准卡片、页头面板、信息块 |
| `--radius-lg` | `22px` | 主角面板、`cinematic-card`、模态框、Toast |
| `--radius-xl` | `22px` | 登录/注册等焦点面板（与 `--radius-lg` 对齐） |
| `--radius-pill` | `9999px` | 标签、徽章、胶囊状态、圆形按钮/滚动条滑块 |

### 3.5 阴影、层级与动效

- 阴影：`--shadow-sm` / `--shadow-md` / `--shadow-lg`（深色环境投影）、`--shadow-glow`（玫瑰氛围晕）、`--shadow-gold`（金色微光）、`--shadow-focus`（统一聚焦环 `0 0 0 4px rgba(255, 143, 200, 0.2)`）。
- 动效时长：`--dur-fast: 140ms`（按压/微反馈）、`--dur-base: 200ms`（状态切换）、`--dur-slow: 360ms`（抽屉/灯箱/共享元素）、`--dur-reveal: 520ms`（页面首屏揭示）。
- 动效曲线：`--ease-out`（入场/退场）、`--ease-out-soft`（整页轻过渡）、`--ease-in-out`（对称切换）。
- 无障碍硬要求：全局与每个自定义动画组件必须支持 `@media (prefers-reduced-motion: reduce)`。

### 3.6 布局、触摸与安全区 Tokens

| Token | 值 | 说明 |
| --- | --- | --- |
| `--touch-min` | `44px` | Apple HIG 最小触摸热区（按钮、输入框、图标按钮、退出按钮均 ≥ 44px） |
| `--container-reading` | `720px` | 长文日记舒适阅读宽度 |
| `--container-narrow` | `920px` | 设置、表单、窄页容器最大宽度（`.page-narrow`） |
| `--container-max` | `1480px` | 全站内容区最大居中宽度 |
| `--sidebar-collapsed-w` | `64px` | 桌面端折叠侧栏宽度 |
| `--sidebar-expanded-w` | `248px` | 桌面端展开侧栏宽度 |
| `--topbar-h` | `56px` | 移动端顶栏基础高度（不含顶部安全区） |
| `--safe-top/right/bottom/left` | `env(safe-area-inset-*, 0px)` | 刘海屏、灵动岛、底部手势条安全区 |

---

## 4. 栅格、断点、对齐与留白规则

### 4.1 响应式断点（Material Design 3 五档）

| 档位 | 视口宽度 | 面板建议 | 外边距 / 间距 | 导航与典型表现 |
| --- | --- | --- | --- | --- |
| **Compact** | `< 600px` | 1 栏 | 外边距 `16px`，间距 `12–16px` | 单列流式，主按钮全宽，抽屉导航 |
| **Medium** | `600px – 839px` | 1 栏（可选 2 栏） | 外边距 `16–24px`，间距 `16px` | 视口 `< 768px` 为移动端顶栏+抽屉，`≥ 768px` 切换为折叠侧栏 |
| **Expanded** | `840px – 1199px` | 1–2 栏 | 外边距 `24px`，间距 `16–20px` | 折叠侧栏 + 双栏/自适应网格 |
| **Large** | `1200px – 1599px` | 2 栏 | 外边距 `24–44px`，间距 `20–24px` | 完整 Bento 仪表盘，侧栏悬停展开 |
| **Extra-large** | `≥ 1600px` | 2 栏（上限 3 栏） | 最大宽 `1480px` 居中留白 | 禁止无上限拉伸文字或图片卡片 |

> **导航壳层与历史断点迁移说明**：LoveZS 的主导航壳层当前以 **`767px / 768px`** 作为抽屉与折叠侧栏的分界线（`Layout.vue` / `App.vue` / `style.css` 已统一消除 1px 冲突）。存量业务视图中仍有少量 `640px`、`720px`、`1180px` 历史断点——**禁止新增任意像素断点**，后续修改相关页面时应逐步收口到 M3 断点（`599/600`、`839/840`、`1199/1200`、`1599/1600`）或壳层 `767/768`。

### 4.2 规范布局映射（M3 Canonical Layouts）

- **Feed / Bento 网格**：`Dashboard.vue`、`Diaries.vue`、`Countdowns.vue`、`PhotoWall.vue`（保持等距 `gap` 与清晰主次比例，Compact 下折叠为单列）。
- **List-detail / 专注阅读**：`DiaryDetail.vue`、`DiaryEditor.vue`、`Notifications.vue`（正文遵循阅读宽度上限，操作栏与内容分离）。
- **Supporting / 居中窄页**：`Settings.vue`、`Games.vue`、`Login.vue`、`Register.vue`（`.page-narrow` 或居中焦点卡片，避免边缘漂移）。

### 4.3 对齐、留白与安全区规则

- **阅读顺序与对齐**：核心标题/操作遵循自上而下、从左到右；同组元素保持左对齐或居中对齐一致，缩进仅表达从属层级；图标与文字垂直居中，间距用 `--space-2`。
- **分组与负空间**：优先用接近性与留白做**隐式分组**（组件内 `4–8px` < 组件间 `12–24px` < 区块间 `32–64px`），仅在需要明确交互边界时使用 `--line` 描边卡片做**显式分组**。
- **安全区**：`index.html` 必须保持 `viewport-fit=cover`；移动端顶栏、侧栏抽屉、主内容区底部、Toast 与灯箱浮层必须应用 `--safe-top/right/bottom/left`，防止被刘海、灵动岛或底部 Home Indicator 遮挡。
- **防溢出**：全站任意页面在 `390×844` 至 `1440×900` 视口下必须满足 `document.documentElement.scrollWidth <= window.innerWidth`。

---

## 5. 前端开发与视觉验收流程

1. **改前必读**：新建或修改任意前端页面/组件前，先读取本文件与 `frontend_vue/src/style.css` `:root` Tokens。
2. **改后自动校验**：在 `frontend_vue/` 目录依次运行：
   ```bash
   npm run check:design
   npm run build
   ```
3. **真实渲染截图验收**：本地预览构建产物，分别在桌面端（`1440×900`）与移动端（`390×844`）截取真实画面，检查对齐、留白、视觉层级、暗夜放映厅风格一致性、触摸热区（`≥ 44px`）、安全区与横向溢出。发现问题立即修正并重跑校验与截图。
