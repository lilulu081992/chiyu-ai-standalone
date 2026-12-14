#!/usr/bin/env node
/**
 * 小程序构建 + 上传（miniprogram-ci）
 *
 * 用法：
 *   node tools/upload-weapp.cjs                     # 只构建，检查产物
 *   node tools/upload-weapp.cjs --upload            # 构建并上传为体验版
 *   VERSION=1.0.1 DESC="修复预约时间" node tools/upload-weapp.cjs --upload
 *
 * 必需环境变量（--upload 时）：
 *   WX_APPID       小程序 AppID，wx 开头 18 位
 *   WX_PRIVATE_KEY 后台「开发管理 → 开发设置 → 小程序代码上传」生成的密钥文件路径
 *
 * 可选：
 *   API_BASE       接口地址，默认读 .env.production 的 TARO_APP_API_BASE
 *   OUTPUT_DIR     产物目录，默认 dist-weapp
 *   ROBOT          上传机器人编号 1-30，默认 1
 */
const fs = require('fs')
const path = require('path')
const { execSync } = require('child_process')

const ROOT = path.resolve(__dirname, '..')
const ENV_FILE = path.join(ROOT, '.env.production')
const OUTPUT_DIR = process.env.OUTPUT_DIR || 'dist-weapp'
const OUT_PATH = path.join(ROOT, OUTPUT_DIR)
const doUpload = process.argv.includes('--upload')
// 体验版可以勾选「不校验合法域名」，用 IP 直连跑通；正式版必须 HTTPS 备案域名
const allowHttp = process.env.ALLOW_HTTP === '1'

function readEnvFile() {
  const map = {}
  if (!fs.existsSync(ENV_FILE)) return map
  fs.readFileSync(ENV_FILE, 'utf8').split(/\r?\n/).forEach((line) => {
    const m = line.match(/^\s*([A-Z0-9_]+)\s*=\s*(.*)\s*$/)
    if (m) map[m[1]] = m[2]
  })
  return map
}

function fail(msg) {
  console.error('\n✗ ' + msg + '\n')
  process.exit(1)
}

/* ---------------------------------------------------------------- 1. 前置校验 */
const envFile = readEnvFile()
const API_BASE = process.env.API_BASE || envFile.TARO_APP_API_BASE || ''

if (!API_BASE) fail('缺少接口地址：请在 .env.production 设置 TARO_APP_API_BASE，或用 API_BASE 环境变量传入')

const isHttps = /^https:\/\//.test(API_BASE)

if (!isHttps && !allowHttp) {
  fail(
    '接口地址必须是 HTTPS：' + API_BASE + '\n' +
    '  正式版/体验版默认都走域名校验，IP 无法加入 request 白名单。\n' +
    '  要先用 IP 跑通内部体验，加 ALLOW_HTTP=1 重新执行（产物会勾选「不校验合法域名」，仅开发版/体验版生效，正式版仍会被拦）。'
  )
}

if (!isHttps) {
  console.warn('\n⚠ 接口地址是 HTTP：' + API_BASE)
  console.warn('  本次产物勾选「不校验合法域名」，只对开发版/体验版有效。')
  console.warn('  提交审核前务必换成 HTTPS 备案域名，否则正式版请求全部失败。\n')
}

let appid = process.env.WX_APPID || ''
const keyPath = process.env.WX_PRIVATE_KEY || ''

if (doUpload) {
  if (!/^wx[0-9a-f]{16}$/.test(appid)) fail('WX_APPID 格式不对，应为 wx + 16 位十六进制：' + (appid || '(空)'))
  if (!keyPath || !fs.existsSync(keyPath)) fail('WX_PRIVATE_KEY 指向的密钥文件不存在：' + (keyPath || '(空)'))
}

/* ---------------------------------------------------------------- 2. 构建 */
console.log('▶ 构建微信小程序 ...')
console.log('  接口地址：' + API_BASE)
try {
  execSync('npx taro build --type weapp', {
    cwd: ROOT,
    stdio: 'inherit',
    env: { ...process.env, TARO_OUTPUT_DIR: OUTPUT_DIR, TARO_APP_API_BASE: API_BASE },
  })
} catch (e) {
  fail('构建失败，先修掉上面的编译错误')
}

if (!fs.existsSync(path.join(OUT_PATH, 'app.json'))) {
  fail('产物不完整：' + OUT_PATH + '/app.json 不存在')
}

/* ---------------------------------------------------------------- 3. 产出后处理 */
// 3.1 包体积
function dirSize(dir) {
  let total = 0
  for (const name of fs.readdirSync(dir)) {
    const p = path.join(dir, name)
    const st = fs.statSync(p)
    total += st.isDirectory() ? dirSize(p) : st.size
  }
  return total
}
const kb = dirSize(OUT_PATH) / 1024
console.log('  产物体积：' + kb.toFixed(0) + ' KB' + (kb > 2048 ? '  ⚠ 超过 2MB 主包上限' : '  ✓'))

// 3.2 注入 AppID 与隐私校验开关
const projFile = path.join(OUT_PATH, 'project.config.json')
const proj = fs.existsSync(projFile)
  ? JSON.parse(fs.readFileSync(projFile, 'utf8'))
  : { miniprogramRoot: './', compileType: 'miniprogram' }

proj.appid = appid || proj.appid
proj.projectname = 'chiyu-patient'
proj.description = '齿语口腔 · 患者端'
proj.miniprogramRoot = './'
proj.compileType = 'miniprogram'
proj.setting = Object.assign({}, proj.setting, {
  // 用 IP 直连时必须关掉域名校验，否则开发版/体验版也发不出请求
  urlCheck: isHttps,
  // 开启隐私协议校验：调用手机号等隐私接口前，微信会走官方隐私授权流程
  __usePrivacyCheck__: true,
  minified: true,
  minifyWXML: true,
  minifyWXSS: true,
})
delete proj.setting.compileHotReLoad
fs.writeFileSync(projFile, JSON.stringify(proj, null, 2) + '\n', 'utf8')
console.log('  已注入 appid：' + (appid || '(保留游客模式，仅可本地调试)'))

// 3.3 产物里不应残留 http:// 明文接口
const appJs = path.join(OUT_PATH, 'app.js')
if (fs.existsSync(appJs) && fs.readFileSync(appJs, 'utf8').includes('http://')) {
  const hit = fs.readFileSync(appJs, 'utf8').match(/http:\/\/[^\s"']+/g)
  console.log('  ⚠ 产物里仍有 http 地址：' + (hit ? [...new Set(hit)].join(', ') : '未知'))
}

/* ---------------------------------------------------------------- 4. 上传 */
if (!doUpload) {
  console.log('\n✓ 构建完成：' + OUT_PATH)
  console.log('  仅构建不上传。加 --upload 并配置 WX_APPID / WX_PRIVATE_KEY 即可上传体验版。\n')
  process.exit(0)
}

console.log('▶ 上传代码 ...')
const ci = require('miniprogram-ci')
const pkg = require(path.join(ROOT, 'package.json'))
const version = process.env.VERSION || pkg.version || '1.0.0'
const desc = process.env.DESC || ('CI 上传 ' + new Date().toLocaleString('zh-CN'))

const project = new ci.Project({
  appid,
  type: 'miniProgram',
  projectPath: OUT_PATH,
  privateKeyPath: path.resolve(keyPath),
  ignores: ['node_modules/**/*', '*.md'],
})

ci.upload({
  project,
  version,
  desc,
  robot: Number(process.env.ROBOT || 1),
  setting: { es6: false, minify: true, autoPrefixWXSS: true },
  onProgressUpdate: (t) => {
    if (typeof t === 'string') process.stdout.write('  ' + t + '\n')
  },
})
  .then((res) => {
    console.log('\n✓ 上传成功')
    console.log('  版本：' + version)
    console.log('  包大小：' + (res.subPackageInfo || []).length + ' 个分包')
    console.log('\n  下一步：小程序后台 → 版本管理 → 把开发版设为体验版或提交审核\n')
  })
  .catch((err) => {
    console.error('\n✗ 上传失败：' + (err && err.message ? err.message : err))
    console.error('  常见原因：IP 未加入白名单 / 密钥与 AppID 不匹配 / 无该小程序开发权限\n')
    process.exit(1)
  })
