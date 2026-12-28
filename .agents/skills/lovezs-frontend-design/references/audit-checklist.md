# LoveZS v4.0 Interactive Dual-Theme Audit Checklist

- [ ] `npm run check:design` exits `0` (shared including `--font-num`, dark, light tokens including `--aurora-1..3`, `--specular-highlight`, `--glass-rim` synced; zero-FOUC `lovezs_theme` & `lovezs_effects` scripts present; `0` legacy breakpoints).
- [ ] `npm run build` (`vue-tsc -b && vite build`) exits `0` with zero TypeScript errors.
- [ ] Unparameterized `/login` boots with `data-theme="dark"`, `theme-color="#0b0b0e"`, and `data-effects="vivid"`, with sound locked off (`false`).
- [ ] `.auth-fx-dock` is absent (`count === 0`) on both `/login` and `/register`.
- [ ] `AmbientCanvas` layers (`canvas.ambient-bg-canvas` and `canvas.ambient-fx-canvas`) are mounted.
- [ ] Numeric displays across `Dashboard.vue`, `Countdowns.vue`, and `Games.vue` use `--font-num` with `tabular-nums lining-nums`.
- [ ] Desktop (`1440×900`) & Mobile (`390×844`) on `/login` and `/register` have:
  - All inputs, password toggles, submit buttons, and link buttons `>= 44px` height
  - Zero horizontal overflow (`scrollWidth <= innerWidth`)
  - Zero console errors or unexpected failed requests
- [ ] `prefers-reduced-motion: reduce` and `data-effects="minimal"` disable `AmbientCanvas` loop and `v-tilt`.
