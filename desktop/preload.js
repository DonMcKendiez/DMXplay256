const { contextBridge, ipcRenderer } = require("electron");

contextBridge.exposeInMainWorld("dmxDesktop", {
  getVersion: () => ipcRenderer.invoke("dmx:get-version"),
  getDownloads: () => ipcRenderer.invoke("dmx:get-downloads"),
  startDownload: (payload) => ipcRenderer.invoke("dmx:start-download", payload),
  retryDownload: (id) => ipcRenderer.invoke("dmx:retry-download", id),
  removeDownload: (id) => ipcRenderer.invoke("dmx:remove-download", id),
  openDownloadsFolder: () => ipcRenderer.invoke("dmx:open-folder"),
  revealFile: (filePath) => ipcRenderer.invoke("dmx:reveal-file", filePath),
  openFile: (filePath) => ipcRenderer.invoke("dmx:open-file", filePath),
  openDownloaderWindow: (prefillUrl) => ipcRenderer.invoke("dmx:open-downloader", prefillUrl),
  openExternal: (url) => ipcRenderer.invoke("dmx:open-external", url),
  getClipboardWatch: () => ipcRenderer.invoke("dmx:get-clipboard-watch"),
  setClipboardWatch: (enabled) => ipcRenderer.invoke("dmx:set-clipboard-watch", enabled),
  readClipboard: () => ipcRenderer.invoke("dmx:read-clipboard"),
  onDownloadsUpdated: (cb) => {
    const handler = (_event, items) => cb(items);
    ipcRenderer.on("dmx:downloads-updated", handler);
    return () => ipcRenderer.removeListener("dmx:downloads-updated", handler);
  },
  onPrefillUrl: (cb) => {
    const handler = (_event, url) => cb(url);
    ipcRenderer.on("dmx:prefill-url", handler);
    return () => ipcRenderer.removeListener("dmx:prefill-url", handler);
  }
});
