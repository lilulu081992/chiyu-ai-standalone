const { app, BrowserWindow, Menu, ipcMain, shell } = require('electron')
const path = require('path')
const fs = require('fs')

/**
 * 齿语 AI 运营后台桌面客户端。
 *
 * 只做两件事：保存线上地址、用内嵌 Chromium 打开该地址的后台。
 * 业务代码始终在线上，客户端升级一次即可让所有门店用到新版本，
 * 避免把后台打包进客户端后出现"几家门店版本不一致"。
 */

let mainWindow = null

/**
 * 单机版的默认地址：客户端与服务器装在同一台机器上时无需任何配置。
 * 连不上会自动落到设置页，用户可改成局域网 IP 或云端地址。
 */
const DEFAULT_BASE_URL = 'http://localhost:8088'

function configFile() {
  return path.join(app.getPath('userData'), 'config.json')
}

function readConfig() {
  try {
    const raw = fs.readFileSync(configFile(), 'utf8')
    const data = JSON.parse(raw)
    return data && typeof data.baseUrl === 'string' ? data : {}
  } catch (ignored) {
    return {}
  }
}

function writeConfig(data) {
  const file = configFile()
  fs.mkdirSync(path.dirname(file), { recursive: true })
  fs.writeFileSync(file, JSON.stringify(data, null, 2), 'utf8')
}

/** 允许只填域名，也允许填完整的 console.html 地址；统一去掉末尾斜杠 */
function normalizeBaseUrl(input) {
  let value = String(input || '').trim()
  if (!value) {
    throw new Error('请输入线上访问地址')
  }
  if (!/^https?:\/\//i.test(value)) {
    value = 'https://' + value
  }
  let url
  try {
    url = new URL(value)
  } catch (ignored) {
    throw new Error('地址格式不正确，例如 https://admin.example.com')
  }
  if (url.protocol !== 'http:' && url.protocol !== 'https:') {
    throw new Error('只支持 http/https 地址')
  }
  if (!url.hostname) {
    throw new Error('地址格式不正确，例如 https://admin.example.com')
  }
  url.hash = ''
  return url.toString().replace(/\/$/, '')
}

function consoleUrlFor(baseUrl) {
  const url = new URL(baseUrl)
  if (/\.html?$/i.test(url.pathname)) {
    return url.toString()
  }
  return baseUrl.replace(/\/$/, '') + '/console.html'
}

function openSettings(message) {
  if (!mainWindow) {
    return
  }
  const query = message ? { error: message } : {}
  mainWindow.loadFile('settings.html', { query }).catch(() => {})
}

function buildMenu() {
  const template = [
    {
      label: '应用',
      submenu: [
        {
          label: '在浏览器中打开',
          click: () => {
            const cfg = readConfig()
            if (cfg.baseUrl) {
              shell.openExternal(consoleUrlFor(cfg.baseUrl))
            }
          }
        },
        {
          label: '服务器设置',
          click: () => openSettings()
        },
        { type: 'separator' },
        { role: 'quit', label: '退出' }
      ]
    },
    {
      label: '编辑',
      submenu: [
        { role: 'undo', label: '撤销' },
        { role: 'redo', label: '重做' },
        { type: 'separator' },
        { role: 'cut', label: '剪切' },
        { role: 'copy', label: '复制' },
        { role: 'paste', label: '粘贴' },
        { role: 'selectAll', label: '全选' }
      ]
    },
    {
      label: '视图',
      submenu: [
        { role: 'reload', label: '刷新' },
        { role: 'resetZoom', label: '实际大小' },
        { role: 'zoomIn', label: '放大' },
        { role: 'zoomOut', label: '缩小' },
        { type: 'separator' },
        { role: 'toggleDevTools', label: '开发者工具' }
      ]
    }
  ]
  Menu.setApplicationMenu(Menu.buildFromTemplate(template))
}

function createWindow() {
  mainWindow = new BrowserWindow({
    width: 1440,
    height: 900,
    minWidth: 1180,
    minHeight: 720,
    title: '齿语 AI 运营后台',
    icon: path.join(__dirname, 'build', 'icon.ico'),
    show: false,
    backgroundColor: '#f2f7f7',
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true
    }
  })

  mainWindow.once('ready-to-show', () => mainWindow.show())

  // 站外链接交给系统浏览器，避免在后台窗口里打开未知页面
  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https?:/i.test(url)) {
      shell.openExternal(url)
    }
    return { action: 'deny' }
  })

  mainWindow.webContents.on('will-navigate', (event, url) => {
    if (!/^https?:/i.test(url)) {
      return
    }
    const cfg = readConfig()
    if (!cfg.baseUrl) {
      return
    }
    let origin
    let target
    try {
      origin = new URL(cfg.baseUrl).origin
      target = new URL(url).origin
    } catch (ignored) {
      return
    }
    if (target !== origin) {
      event.preventDefault()
      shell.openExternal(url)
    }
  })

  mainWindow.webContents.on('did-fail-load', (event, code, desc, url, isMainFrame) => {
    // -3 是用户主动中断，不是故障；file:// 是本机设置页，也不处理
    if (!isMainFrame || code === -3 || String(url).startsWith('file:')) {
      return
    }
    openSettings('无法连接服务器，请检查地址与网络后重试')
  })

  const cfg = readConfig()
  // 单机版默认直连本机服务；公司/多店再在设置页改成对应地址
  mainWindow.loadURL(consoleUrlFor(cfg.baseUrl || DEFAULT_BASE_URL)).catch(() => openSettings())
  buildMenu()
}

ipcMain.handle('config:get', () => {
  const cfg = readConfig()
  return { baseUrl: cfg.baseUrl || DEFAULT_BASE_URL, isDefault: !cfg.baseUrl }
})

ipcMain.handle('config:save', (event, input) => {
  const baseUrl = normalizeBaseUrl(input)
  writeConfig({ baseUrl, savedAt: new Date().toISOString() })
  if (mainWindow) {
    mainWindow.loadURL(consoleUrlFor(baseUrl))
  }
  return { baseUrl }
})

app.whenReady().then(() => {
  createWindow()
  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) {
      createWindow()
    }
  })
})

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') {
    app.quit()
  }
})
