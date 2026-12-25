# LoveZS Visual Audit Checklist

Inspect rendered screenshots at **Desktop (`1440 × 900`)** and **Mobile (`390 × 844`)** against every item below before approving a frontend change.

## 1. Layout & Alignment
- Top-to-bottom, leading-to-trailing reading order puts primary context and actions first.
- Related elements share crisp left/center alignment; indentation only signals subordination.
- Cards inside a grid row align cleanly with consistent `--space-*` gutters.
- Extra-large widths stay centered inside `--container-max: 1480px` (narrow pages inside `--container-narrow: 920px`).

## 2. Whitespace & Grouping Rhythm
- Intra-component spacing (`4–8px`) < inter-component spacing (`12–24px`) < section gaps (`32–64px`).
- Mobile outer padding is at least `16px` (`--space-4`); no text or card edge touches viewport borders.
- Related items feel grouped through proximity; explicit `--line` borders are used sparingly.

## 3. Typography & Visual Hierarchy
- Display headings use serif `--font-serif`; body/UI controls use `--font-sans`.
- Kicker (`.romance-kicker`) → heading → subtitle → body → secondary meta form a clear hierarchy.
- Body text contrast is comfortably legible against dark surfaces (`--ink` / `--ink-soft`).
- No orphan wrapping on short button labels or cramped multi-line titles on mobile.

## 4. Touch Targets & Safe Area (Apple HIG)
- Primary buttons, inputs, selects, icon buttons, toast close buttons, and logout controls measure **`>= 44px`** tall (and `>= 44px` wide for icon-only buttons).
- Fixed top bars, bottom toasts, drawers, and modals respect `--safe-top`, `--safe-right`, `--safe-bottom`, `--safe-left`.
- Interactive states show clear focus rings (`--shadow-focus`) and hover contrast.

## 5. Brand Identity ("Projection Room / 暗夜放映厅")
- Dark cinema canvas (`#05050b`) with restrained top-right rose glow and champagne-gold accents.
- No stray light-theme backgrounds, generic admin tables, or conflicting Ant/Carbon/Fluent chrome.
- Motion feels gentle and respects `prefers-reduced-motion: reduce`.

## 6. Overflow, Assets & Runtime Health
- `document.documentElement.scrollWidth <= window.innerWidth` at both `1440×900` and `390×844`.
- Self-hosted fonts (`Cormorant Garamond` / `Inter`) load without external Google Fonts errors.
- Images preserve aspect ratio (no stretching or harsh clipping) and use appropriate media variants.
- Zero unexpected JavaScript console errors or broken static asset requests.
