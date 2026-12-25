---
name: lovezs-frontend-design
description: >-
  LoveZS frontend design system and visual QA workflow. Use this skill whenever
  creating, modifying, restyling, or reviewing any LoveZS Vue page, component,
  CSS style, responsive layout, modal, toast, or design token under frontend_vue/.
---

# LoveZS Frontend Design Skill

Enforce LoveZS's permanent **Projection Room (暗夜放映厅)** design system (grounded in Apple HIG Layout + Google Material Design 3 Adaptive Layouts) on every frontend change, and visually verify rendered screenshots before finishing.

## Workflow

### 1. Read the Single Source of Truth (Before Coding)

1. Read [`DESIGN.md`](../../../DESIGN.md) at the repository root.
2. Inspect `:root` custom properties in [`frontend_vue/src/style.css`](../../../frontend_vue/src/style.css) and [`design-system.json`](../../../design-system.json).
3. Reuse existing global classes (`.page-header`, `.page-narrow`, `.cinematic-card`, `.glass-card`, `.btn-primary`, `.btn-secondary`, `.btn-danger`, `.input-field`, `.tag`, `.romance-kicker`) instead of reinventing styles.

### 2. Design & Implementation Rules

- **Primary layout systems**: Follow Apple HIG visual hierarchy, safe-area insets, readable measure (`--container-reading: 720px`, `--container-narrow: 920px`), and minimum touch targets (`--touch-min: 44px`), paired with Material Design 3 breakpoints (`<600px`, `600–839px`, `840–1199px`, `1200–1599px`, `≥1600px`). Shell drawer/rail switch is `767px / 768px`.
- **No conflicting frameworks**: Do **not** apply Ant Design 24-column admin grids, Carbon dense tables / 2px spacing, Fluent 6-tier breakpoint numbers (`479/639/1023/1365/1919`), or Atlassian `space.100` aliases.
- **No arbitrary literals**: Always use canonical CSS tokens (`--space-*`, `--radius-*`, `--text-*`, `--leading-*`, `--page`, `--panel*`, `--rose*`, `--gold*`, `--ink*`, `--line*`, `--dur-*`, `--ease-*`, `--safe-*`). Use 2-space indentation for Vue / TS / CSS.
- **Preserve brand identity**: Maintain deep cinema-night dark surfaces, single-light-source top-right rose glow, restrained champagne-gold accents, self-hosted `Cormorant Garamond` / `Inter` + system Chinese fallback, and `prefers-reduced-motion: reduce`.
- **Safe area & anti-overflow**: Never remove `viewport-fit=cover` in `index.html`. Ensure fixed headers, drawers, toasts, and lightboxes clear `--safe-top/right/bottom/left`. No horizontal overflow (`scrollWidth <= innerWidth`) from `390px` to `1440px`.

### 3. Automated Token & Build Verification

Run inside `frontend_vue/`:

```bash
npm run check:design
npm run build
```

Both commands must exit `0` before visual inspection. If you intentionally add or change a canonical token, update `frontend_vue/src/style.css`, `design-system.json` (`cssTokens` + structured group), and `DESIGN.md` together.

### 4. Visual Screenshot Audit (Mandatory)

1. Serve the production build locally:
   ```bash
   npm run preview -- --host 127.0.0.1 --port 4173
   ```
   (Stop this temporary server when inspection completes.)
2. Render and capture real screenshots in a browser at both:
   - **Desktop**: `1440 × 900`
   - **Mobile**: `390 × 844`
3. Review every affected view (and `/login` or `/register` if testing unauthenticated) against [audit-checklist.md](./references/audit-checklist.md).
4. Auto-fix any misalignment, cramped spacing, sub-44px touch target, contrast issue, clipping, or horizontal overflow found, then re-run Step 3 and re-capture to confirm.
