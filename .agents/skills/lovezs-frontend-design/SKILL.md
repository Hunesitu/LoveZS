---
name: lovezs-frontend-design
description: LoveZS v4.0 interactive dual-theme design system and visual QA workflow (Starlight Liquid Glass dark-first + Editorial Porcelain light, circular View Transition reveal, vivid effects default, sound off, crisp --font-num tabular numerals, v-tilt, AmbientCanvas). Use whenever creating, modifying, restyling, or reviewing any LoveZS Vue page, component, CSS style, effect, theme toggle, responsive layout, or design token under frontend_vue/.
---

# LoveZS Frontend Design & Interactive QA (v4.0)

Follow this workflow whenever modifying any file under `frontend_vue/` or updating LoveZS design tokens.

### 1. Load the Source of Truth
- Read `DESIGN.md` and `design-system.json` before changing colors, surfaces, optical tokens, typography, spacing, radii, or breakpoints.
- Do not introduce conflicting design frameworks (Ant Design 24-column admin chrome, Carbon dense tables, Fluent 6-tier breakpoints).

### 2. Core Design & Interaction Rules
- **Default dark-first theme & vivid effects, sound off**: `:root, [data-theme='dark']` defines Starlight Liquid Glass (`#0b0b0e` obsidian canvas, `#e86a96` rose with `--on-accent: #1d0911`, `#dfb984` gold, `--aurora-1..3`, `--specular-highlight`, `--glass-rim`). `[data-theme='light']` defines Editorial Porcelain (`#fbf9f6` canvas, `#c93b6b` rose, `#8c6126` gold, `#706874` muted ink). Keep `effectsLevel` defaulting to `'vivid'` (respecting `prefers-reduced-motion: reduce`) and `soundEnabled` locked to `false`.
- **Typography**: Use `--font-serif` for romantic headings/quotes, `--font-sans` for UI/body, and **`--font-num`** (`font-variant-numeric: tabular-nums lining-nums`) for all numerals, counters, timers, game digits, and stats.
- **Minimal UI chrome**: Keep Login/Register free of top-right floating docks, Settings limited to its original cards (`数据备份 / 关于 / 危险区域`), Diaries in its standard gallery view, and Countdowns milestone fireworks triggered by clicking the milestone card directly (no extra celebrate button).
- **Circular View Transition reveal**: Remaining theme toggle buttons (sidebar footer & mobile top bar) MUST pass `$event` to `uiStore.toggleTheme($event)`.
- **Accessibility & layout**: Minimum `44px` touch targets (`--touch-min`), `viewport-fit=cover`, `--safe-*` insets, M3 breakpoints (`599/839/1199/1599px`) and shell switch (`767px / 768px`). Use 2-space indentation for Vue / TS / CSS / JSON.

### 3. Automated Token & Build Verification
Run inside `frontend_vue/`:
```bash
npm run check:design && npm run build
```
Both commands must exit `0` with zero token mismatches, zero missing boot scripts, zero legacy breakpoints, and zero TypeScript errors.

### 4. Dual-Theme & Clean Auth Browser QA
Follow `references/audit-checklist.md` against a local Vite preview server across Desktop (`1440×900`) and Mobile (`390×844`) verifying clean auth pages without `.auth-fx-dock`, default `vivid` effects, both `AmbientCanvas` layers mounted, `44px` touch targets, zero horizontal overflow, and zero console errors.
