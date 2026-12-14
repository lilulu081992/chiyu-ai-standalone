const { contextBridge, ipcRenderer } = require('electron')

// 只暴露两个最小能力：读取已保存地址、保存新地址。
// 页面本身没有任何 Node 权限，避免后台网页拿到本机能力。
contextBridge.exposeInMainWorld('chiyuDesktop', {
  getBaseUrl: () => ipcRenderer.invoke('config:get'),
  saveBaseUrl: value => ipcRenderer.invoke('config:save', value)
})
