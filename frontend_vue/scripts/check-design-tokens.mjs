#!/usr/bin/env node
/**
 * LoveZS v4.0 互动双主题 Design Token 与规范一致性校验脚本
 * 用法：cd frontend_vue && npm run check:design
 * 零外部依赖，校验 design-system.json、src/style.css（默认深色 + 浅色）、index.html 与全部视图断点。
 */
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const frontendDir = path.resolve(__dirname, '..')
const repoRoot = path.resolve(frontendDir, '..')

const designMdPath = path.join(repoRoot, 'DESIGN.md')
const designJsonPath = path.join(repoRoot, 'design-system.json')
const styleCssPath = path.join(frontendDir, 'src', 'style.css')
const indexHtmlPath = path.join(frontendDir, 'index.html')

const errors = []

const norm = (value) => value.trim().replace(/\s+/g, ' ')
const isValidHex = (hex) => /^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$/.test(hex)

const walkJsonStrings = (node, cb, keyPath = '') => {
  if (typeof node === 'string') {
    cb(node, keyPath)
  } else if (Array.isArray(node)) {
    node.forEach((item, idx) => walkJsonStrings(item, cb, `${keyPath}[${idx}]`))
  } else if (node && typeof node === 'object') {
    for (const [k, v] of Object.entries(node)) {
      walkJsonStrings(v, cb, keyPath ? `${keyPath}.${k}` : k)
    }
  }
}

const parseDeclarations = (blockBody) => {
  const cleaned = blockBody.replace(/\/\*[\s\S]*?\*\//g, '')
  const map = new Map()
  const re = /(--[a-zA-Z0-9-]+|color-scheme)\s*:\s*([^;]+);/g
  let m
  while ((m = re.exec(cleaned)) !== null) {
    map.set(m[1], norm(m[2]))
  }
  return map
}

const extractBlock = (css, headerRegex) => {
  const match = css.match(headerRegex)
  if (!match) return null
  return match[1]
}

// 1. DESIGN.md 存在性
if (!fs.existsSync(designMdPath)) {
  errors.push('仓库根目录缺少 DESIGN.md')
}

// 2. design-system.json 解析与 hex 校验
let designJson = null
try {
  designJson = JSON.parse(fs.readFileSync(designJsonPath, 'utf8'))
} catch (err) {
  errors.push(`design-system.json 解析失败: ${err.message}`)
}

if (designJson) {
  walkJsonStrings(designJson, (val, keyPath) => {
    if (val.startsWith('#') && !isValidHex(val)) {
      errors.push(`design-system.json (${keyPath}): 非法色值 "${val}"`)
    }
  })
}

// 3. 解析 style.css 中的默认深色 (:root, [data-theme='dark']) 和浅色 ([data-theme='light']) 块
const styleCss = fs.readFileSync(styleCssPath, 'utf8')
const darkBody = extractBlock(styleCss, /:root,\s*\[data-theme='dark'\]\s*\{([\s\S]*?)\n\}/)
const lightBody = extractBlock(styleCss, /\[data-theme='light'\]\s*\{([\s\S]*?)\n\}/)

if (!darkBody) errors.push("src/style.css: 未找到 :root, [data-theme='dark'] { ... } 代码块")
if (!lightBody) errors.push("src/style.css: 未找到 [data-theme='light'] { ... } 代码块")

const darkTokens = darkBody ? parseDeclarations(darkBody) : new Map()
const lightTokens = lightBody ? parseDeclarations(lightBody) : new Map()

let sharedCount = 0
let darkCount = 0
let lightCount = 0

if (designJson?.sharedTokens) {
  for (const [k, expected] of Object.entries(designJson.sharedTokens)) {
    sharedCount += 1
    const actual = darkTokens.get(k)
    if (actual === undefined) {
      errors.push(`style.css 默认/:root 缺少共享 Token "${k}"`)
    } else if (actual !== norm(String(expected))) {
      errors.push(`共享 Token "${k}" 不一致: style.css="${actual}" vs design-system.json="${norm(String(expected))}"`)
    }
  }
} else {
  errors.push('design-system.json 缺少 sharedTokens')
}

if (designJson?.themes?.dark) {
  for (const [k, expected] of Object.entries(designJson.themes.dark)) {
    darkCount += 1
    const actual = darkTokens.get(k)
    if (actual === undefined) {
      errors.push(`style.css 深色块缺少 Token "${k}"`)
    } else if (actual !== norm(String(expected))) {
      errors.push(`深色 Token "${k}" 不一致: style.css="${actual}" vs design-system.json="${norm(String(expected))}"`)
    }
  }
} else {
  errors.push('design-system.json 缺少 themes.dark')
}

if (designJson?.themes?.light) {
  for (const [k, expected] of Object.entries(designJson.themes.light)) {
    lightCount += 1
    const actual = lightTokens.get(k)
    if (actual === undefined) {
      errors.push(`style.css 浅色块缺少 Token "${k}"`)
    } else if (actual !== norm(String(expected))) {
      errors.push(`浅色 Token "${k}" 不一致: style.css="${actual}" vs design-system.json="${norm(String(expected))}"`)
    }
  }
} else {
  errors.push('design-system.json 缺少 themes.light')
}

// 4. --touch-min >= 44px
const touchMin = darkTokens.get('--touch-min')
const touchPx = touchMin?.match(/^(\d+(?:\.\d+)?)px$/)
if (!touchPx || Number(touchPx[1]) < 44) {
  errors.push(`src/style.css: --touch-min 必须 >= 44px，当前为 "${touchMin ?? '未定义'}"`)
}

// 5. prefers-reduced-motion 检查
if (!styleCss.includes('prefers-reduced-motion: reduce')) {
  errors.push('src/style.css: 缺少 prefers-reduced-motion: reduce 适配')
}

// 6. index.html 安全区、零闪烁主题与特效启动检查
const indexHtml = fs.readFileSync(indexHtmlPath, 'utf8')
if (!/viewport-fit\s*=\s*cover/.test(indexHtml)) {
  errors.push('frontend_vue/index.html: viewport meta 缺少 viewport-fit=cover')
}
const hasThemeBoot = indexHtml.includes('lovezs_theme') && indexHtml.includes('dataset.theme')
if (!hasThemeBoot) {
  errors.push('frontend_vue/index.html: 缺少零闪烁主题初始化脚本 (lovezs_theme / dataset.theme)')
}
const hasEffectsBoot = indexHtml.includes('lovezs_effects') && indexHtml.includes('dataset.effects')
if (!hasEffectsBoot) {
  errors.push('frontend_vue/index.html: 缺少零闪烁特效强度初始化脚本 (lovezs_effects / dataset.effects)')
}

// 7. 扫描 src/ 下全部 .vue 和 .css，确保无遗留历史断点（640/720/1180/768）与非法 hex
const collectFiles = (dir) => {
  const results = []
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name)
    if (entry.isDirectory()) {
      results.push(...collectFiles(full))
    } else if (entry.name.endsWith('.vue') || entry.name.endsWith('.css')) {
      results.push(full)
    }
  }
  return results
}

const legacyBreakpointHits = []
const srcFiles = collectFiles(path.join(frontendDir, 'src'))
for (const file of srcFiles) {
  const rel = path.relative(frontendDir, file)
  const content = fs.readFileSync(file, 'utf8')
  const withoutCssIds = content.replace(/#[a-zA-Z_-][a-zA-Z0-9_-]*/g, (m) =>
    /^#[0-9a-fA-F]+$/.test(m) ? m : ''
  )
  const hexRe = /#([0-9a-fA-F]+)\b/g
  let match
  while ((match = hexRe.exec(withoutCssIds)) !== null) {
    const len = match[1].length
    if (len !== 3 && len !== 6 && len !== 8) {
      errors.push(`${rel}: 非法十六进制色值 "${match[0]}"`)
    }
  }
  const bpMatches = content.match(/@media\s*\(\s*max-width\s*:\s*(?:640|720|768|1180)px\s*\)/g)
  if (bpMatches) {
    legacyBreakpointHits.push(`${rel}: ${bpMatches.join(', ')}`)
  }
}

if (legacyBreakpointHits.length > 0) {
  errors.push(`发现未收口的历史断点（请迁移至 M3 599/839/1199/1599 或壳层 767）:\n    ${legacyBreakpointHits.join('\n    ')}`)
}

console.log('LoveZS v4.0 Interactive Dual-Theme Design Token Check')
console.log('-----------------------------------------------------')
console.log(`DESIGN.md: ${fs.existsSync(designMdPath) ? 'OK' : 'MISSING'}`)
console.log(`Synced sharedTokens: ${sharedCount}`)
console.log(`Synced dark tokens: ${darkCount}`)
console.log(`Synced light tokens: ${lightCount}`)
console.log(`--touch-min: ${touchMin ?? 'MISSING'}`)
console.log(`viewport-fit=cover: ${/viewport-fit\s*=\s*cover/.test(indexHtml) ? 'OK' : 'MISSING'}`)
console.log(`Zero-FOUC theme boot: ${hasThemeBoot ? 'OK' : 'MISSING'}`)
console.log(`Zero-FOUC effects boot: ${hasEffectsBoot ? 'OK' : 'MISSING'}`)
console.log(`Legacy breakpoints: ${legacyBreakpointHits.length}`)

if (errors.length > 0) {
  console.error('\nFAIL:')
  for (const err of errors) {
    console.error(`  - ${err}`)
  }
  process.exit(1)
}

console.log('\nPASS: v4.0 互动双主题 Design Tokens、零闪烁主题与特效脚本、安全区与 M3 断点全部校验通过。')
