#!/usr/bin/env node
/**
 * LoveZS 设计 Token 与规范一致性校验脚本
 * 用法：cd frontend_vue && npm run check:design
 * 零外部依赖，确保 design-system.json、src/style.css、index.html、Layout.vue 与 App.vue 保持同步。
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
const appVuePath = path.join(frontendDir, 'src', 'App.vue')
const layoutVuePath = path.join(frontendDir, 'src', 'components', 'Layout.vue')

const errors = []
const notes = []

const norm = (value) => value.trim().replace(/\s+/g, ' ')

const isValidHex = (hex) => /^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$/.test(hex)

const collectInvalidHexes = (text, label) => {
  const re = /#([0-9a-fA-F]+)\b/g
  let match
  while ((match = re.exec(text)) !== null) {
    const token = match[0]
    const len = match[1].length
    if (len !== 3 && len !== 6 && len !== 8) {
      errors.push(`${label}: 非法十六进制色值 "${token}"`)
    }
  }
}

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

const parseRootTokens = (css) => {
  const rootMatch = css.match(/:root\s*\{([\s\S]*?)\n\}/)
  if (!rootMatch) {
    errors.push('src/style.css: 未找到 :root { ... } 代码块')
    return new Map()
  }
  const body = rootMatch[1].replace(/\/\*[\s\S]*?\*\//g, '')
  const tokens = new Map()
  const declRe = /(--[a-zA-Z0-9-]+)\s*:\s*([^;]+);/g
  let m
  while ((m = declRe.exec(body)) !== null) {
    tokens.set(m[1], norm(m[2]))
  }
  return tokens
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

// 3. src/style.css :root 与 design-system.json cssTokens 1:1 同步
const styleCss = fs.readFileSync(styleCssPath, 'utf8')
const rootTokens = parseRootTokens(styleCss)

let checkedTokenCount = 0
if (designJson?.cssTokens && typeof designJson.cssTokens === 'object') {
  for (const [name, expected] of Object.entries(designJson.cssTokens)) {
    checkedTokenCount += 1
    const actual = rootTokens.get(name)
    if (actual === undefined) {
      errors.push(`src/style.css :root 缺少 Token "${name}"（design-system.json 期望 "${expected}"）`)
    } else if (actual !== norm(String(expected))) {
      errors.push(`Token "${name}" 不一致: style.css="${actual}" vs design-system.json="${norm(String(expected))}"`)
    }
  }
} else {
  errors.push('design-system.json 缺少 cssTokens 对象')
}

// 4. --touch-min >= 44px
const touchMin = rootTokens.get('--touch-min')
const touchPx = touchMin?.match(/^(\d+(?:\.\d+)?)px$/)
if (!touchPx || Number(touchPx[1]) < 44) {
  errors.push(`src/style.css: --touch-min 必须 >= 44px，当前为 "${touchMin ?? '未定义'}"`)
}

// 5. prefers-reduced-motion 检查
if (!styleCss.includes('prefers-reduced-motion: reduce')) {
  errors.push('src/style.css: 缺少 prefers-reduced-motion: reduce 适配')
}

// 6. index.html viewport-fit=cover
const indexHtml = fs.readFileSync(indexHtmlPath, 'utf8')
if (!/viewport-fit\s*=\s*cover/.test(indexHtml)) {
  errors.push('frontend_vue/index.html: viewport meta 缺少 viewport-fit=cover')
}

// 7. 核心壳层文件检查（无非法 hex，无 max-width: 768px 1px 冲突）
const shellFiles = [
  ['src/style.css', styleCss],
  ['src/App.vue', fs.readFileSync(appVuePath, 'utf8')],
  ['src/components/Layout.vue', fs.readFileSync(layoutVuePath, 'utf8')],
]
for (const [label, content] of shellFiles) {
  const withoutCssIds = content.replace(/#[a-zA-Z_-][a-zA-Z0-9_-]*/g, (m) =>
    /^#[0-9a-fA-F]+$/.test(m) ? m : ''
  )
  collectInvalidHexes(withoutCssIds, label)
  if (/@media\s*\(\s*max-width\s*:\s*768px\s*\)/.test(content)) {
    errors.push(`${label}: 发现 @media (max-width: 768px)，请统一为 767px 以匹配壳层断点`)
  }
}

// 8. 统计存量视图中的历史断点（仅作提示，不阻塞构建）
const viewsDir = path.join(frontendDir, 'src', 'views')
const legacyBreakpoints = []
if (fs.existsSync(viewsDir)) {
  for (const file of fs.readdirSync(viewsDir).filter((f) => f.endsWith('.vue')).sort()) {
    const content = fs.readFileSync(path.join(viewsDir, file), 'utf8')
    const matches = content.match(/@media\s*\((?:max|min)-width\s*:\s*(?:640|720|1180)px\)/g)
    if (matches) {
      legacyBreakpoints.push(`${file}: ${matches.length} 处`)
    }
  }
}
if (legacyBreakpoints.length > 0) {
  notes.push(`存量历史断点待后续按需收口到 M3 断点（600/840/1200/1600）: ${legacyBreakpoints.join(', ')}`)
}

console.log('LoveZS Design Token Check')
console.log('-------------------------')
console.log(`DESIGN.md: ${fs.existsSync(designMdPath) ? 'OK' : 'MISSING'}`)
console.log(`Synced cssTokens: ${checkedTokenCount}`)
console.log(`--touch-min: ${touchMin ?? 'MISSING'}`)
console.log(`viewport-fit=cover: ${/viewport-fit\s*=\s*cover/.test(indexHtml) ? 'OK' : 'MISSING'}`)

for (const note of notes) {
  console.log(`NOTE: ${note}`)
}

if (errors.length > 0) {
  console.error('\nFAIL:')
  for (const err of errors) {
    console.error(`  - ${err}`)
  }
  process.exit(1)
}

console.log('\nPASS: 所有设计 Token 与基础无障碍/安全区规范校验通过。')
