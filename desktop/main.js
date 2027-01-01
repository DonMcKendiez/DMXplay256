const {
  app,
  BrowserWindow,
  Menu,
  Tray,
  Notification,
  clipboard,
  globalShortcut,
  ipcMain,
  nativeImage,
  shell
} = require("electron");
const fs = require("fs");
const path = require("path");
const http = require("http");
const https = require("https");

const PORTAL_URL = "https://dmxplay.site";
const COBALT_API_URL = "https://api.dmxplay.site/api/cobalt";
const MAX_AUTO_RETRIES = 5;
const MEDIA_URL_RE = /^https?:\/\/(www\.|m\.|music\.)?(youtube\.com|youtu\.be|vimeo\.com|dailymotion\.com|tiktok\.com|instagram\.com|x\.com|twitter\.com)\/.+/i;
const EXTERNAL_PAYMENT_HOSTS = ["jjuma.com", "api.jjuma.com", "app.jjuma.com", "pay.google.com"];

let mainWindow = null;
let downloaderWindow = null;
let tray = null;
let clipboardTimer = null;
let clipboardWatchEnabled = true;
let lastClipboardUrl = "";

const downloadsDir = path.join(app.getPath("downloads"), "DMXplay");
const stateFile = path.join(app.getPath("userData"), "downloads-queue.json");
let downloads = [];

function ensureDownloadsDir() {
  if (!fs.existsSync(downloadsDir)) {
    fs.mkdirSync(downloadsDir, { recursive: true });
  }
}

function loadQueue() {
  try {
    if (fs.existsSync(stateFile)) {
      const parsed = JSON.parse(fs.readFileSync(stateFile, "utf8"));
      if (Array.isArray(parsed)) {
        downloads = parsed.map((item) =>
          item.status === "downloading" || item.status === "resolving"
            ? { ...item, status: "failed", error: "Interrupted before completion" }
            : item
        );
      }
    }
  } catch (_) {
    downloads = [];
  }
}

function saveQueue() {
  try {
    fs.writeFileSync(stateFile, JSON.stringify(downloads.slice(0, 200), null, 2), "utf8");
  } catch (_) {}
}

function broadcastQueue() {
  saveQueue();
  for (const win of [mainWindow, downloaderWindow]) {
    if (win && !win.isDestroyed()) {
      win.webContents.send("dmx:downloads-updated", downloads);
    }
  }
}

function sanitizeFilename(name, fallbackExt) {
  const cleaned = String(name || "dmx_media")
    .replace(/[<>:"/\\|?*\x00-\x1f]/g, "")
    .replace(/\s+/g, " ")
    .trim()
    .slice(0, 100);
  const ext = fallbackExt.replace(/^\./, "");
  if (!cleaned) return `dmx_${Date.now()}.${ext}`;
  return cleaned.toLowerCase().endsWith(`.${ext.toLowerCase()}`) ? cleaned : `${cleaned}.${ext}`;
}

function postJson(urlStr, bodyObj, timeoutMs = 20000) {
  return new Promise((resolve, reject) => {
    const parsed = new URL(urlStr);
    const mod = parsed.protocol === "https:" ? https : http;
    const payload = Buffer.from(JSON.stringify(bodyObj), "utf8");
    const req = mod.request(
      {
        hostname: parsed.hostname,
        port: parsed.port || (parsed.protocol === "https:" ? 443 : 80),
        path: `${parsed.pathname}${parsed.search}`,
        method: "POST",
        headers: {
          "Accept": "application/json",
          "Content-Type": "application/json",
          "Content-Length": payload.length,
          "User-Agent": "DMXplayDesktop/1.0 (Cobalt-v10)"
        },
        timeout: timeoutMs
      },
      (res) => {
        const chunks = [];
        res.on("data", (c) => chunks.push(c));
        res.on("end", () => {
          const text = Buffer.concat(chunks).toString("utf8");
          try {
            resolve({ status: res.statusCode || 0, json: JSON.parse(text), raw: text });
          } catch (_) {
            resolve({ status: res.statusCode || 0, json: null, raw: text });
          }
        });
      }
    );
    req.on("timeout", () => req.destroy(new Error("Request timed out")));
    req.on("error", reject);
    req.write(payload);
    req.end();
  });
}

function streamToFile(fileUrl, destPath, userAgent, onProgress, redirectsLeft = 5) {
  return new Promise((resolve, reject) => {
    if (redirectsLeft <= 0) return reject(new Error("Too many redirects"));
    const parsed = new URL(fileUrl);
    const mod = parsed.protocol === "https:" ? https : http;
    const req = mod.get(
      fileUrl,
      {
        headers: {
          "User-Agent": userAgent || "com.google.android.youtube/19.29.37 (Linux; U; Android 14) gzip",
          "Accept": "*/*"
        },
        timeout: 30000
      },
      (res) => {
        if ([301, 302, 303, 307, 308].includes(res.statusCode) && res.headers.location) {
          res.resume();
          const nextUrl = new URL(res.headers.location, fileUrl).toString();
          resolve(streamToFile(nextUrl, destPath, userAgent, onProgress, redirectsLeft - 1));
          return;
        }
        const ct = String(res.headers["content-type"] || "").toLowerCase();
        if (res.statusCode < 200 || res.statusCode >= 300) {
          res.resume();
          reject(new Error(`Upstream HTTP ${res.statusCode}`));
          return;
        }
        if (ct.includes("text/html") || ct.includes("application/json")) {
          res.resume();
          reject(new Error("Upstream returned HTML/JSON instead of media"));
          return;
        }
        const total = parseInt(res.headers["content-length"] || "0", 10) || 0;
        let received = 0;
        const partPath = `${destPath}.part`;
        const out = fs.createWriteStream(partPath);
        res.on("data", (chunk) => {
          received += chunk.length;
          if (total > 0) {
            onProgress(Math.min(99, Math.round((received / total) * 100)), received, total);
          } else {
            onProgress(0, received, 0);
          }
        });
        res.on("error", (err) => {
          out.close();
          reject(err);
        });
        out.on("error", reject);
        out.on("finish", () => {
          out.close(() => {
            try {
              fs.renameSync(partPath, destPath);
              resolve({ received, total });
            } catch (err) {
              reject(err);
            }
          });
        });
        res.pipe(out);
      }
    );
    req.on("timeout", () => req.destroy(new Error("Download stream timed out")));
    req.on("error", reject);
  });
}

async function runDownloadJob(id) {
  const item = downloads.find((d) => d.id === id);
  if (!item) return;

  ensureDownloadsDir();
  const isAudio = item.format.startsWith("mp3") || item.format === "m4a";
  const quality = item.format.replace(/^(mp4_|mp3_)/, "");

  for (let attempt = item.retries || 0; attempt <= MAX_AUTO_RETRIES; attempt++) {
    item.retries = attempt;
    item.status = "resolving";
    item.error = attempt > 0 ? `Retrying (${attempt}/${MAX_AUTO_RETRIES})...` : "";
    broadcastQueue();

    try {
      const resp = await postJson(COBALT_API_URL, {
        url: item.url,
        downloadMode: isAudio ? "audio" : "auto",
        audioFormat: item.format === "m4a" ? "best" : "mp3",
        audioBitrate: isAudio && /^\d+$/.test(quality) ? quality : "192",
        videoQuality: !isAudio && /^\d+$/.test(quality) ? quality : "720",
        filenameStyle: "pretty"
      });

      const data = resp.json || {};
      const streamUrl = data.tunnelUrl || data.url || data.directUrl || "";
      if (!streamUrl || (resp.status >= 400 && !data.ok)) {
        throw new Error(data.text || (data.error && data.error.code) || `Cobalt API HTTP ${resp.status}`);
      }

      const ext = data.extension || (isAudio ? (item.format === "m4a" ? "m4a" : "mp3") : "mp4");
      const fileName = sanitizeFilename(data.filename || data.title || `dmx_${item.id}`, ext);
      const destPath = path.join(downloadsDir, fileName);

      item.title = data.title || fileName;
      item.filePath = destPath;
      item.engine = data.engine || "Cobalt v10 Edge";
      item.status = "downloading";
      item.error = "";
      broadcastQueue();

      await streamToFile(streamUrl, destPath, data.userAgent || "", (pct, received, total) => {
        item.progress = pct;
        item.receivedBytes = received;
        item.totalBytes = total;
        broadcastQueue();
      });

      item.status = "completed";
      item.progress = 100;
      item.error = "";
      broadcastQueue();

      if (Notification.isSupported()) {
        new Notification({ title: "DMXplay Download Complete", body: item.title }).show();
      }
      return;
    } catch (err) {
      item.error = err.message || "Download failed";
      if (attempt < MAX_AUTO_RETRIES) {
        item.status = "retrying";
        broadcastQueue();
        await new Promise((r) => setTimeout(r, Math.min(8000, 1200 * (attempt + 1))));
      } else {
        item.status = "failed";
        broadcastQueue();
      }
    }
  }
}

function shouldOpenExternally(rawUrl) {
  try {
    const parsed = new URL(rawUrl);
    if (!["http:", "https:"].includes(parsed.protocol)) return true;
    const host = parsed.hostname.toLowerCase();
    if (EXTERNAL_PAYMENT_HOSTS.some((h) => host === h || host.endsWith(`.${h}`))) return true;
    if (host.endsWith("dmxplay.site") || host === "localhost" || host === "127.0.0.1") return false;
    return true;
  } catch (_) {
    return false;
  }
}

function createMainWindow() {
  mainWindow = new BrowserWindow({
    width: 1280,
    height: 820,
    minWidth: 920,
    minHeight: 620,
    backgroundColor: "#060B16",
    title: "DMXplay Desktop",
    titleBarStyle: process.platform === "win32" ? "hidden" : "default",
    titleBarOverlay: process.platform === "win32"
      ? { color: "#060B16", symbolColor: "#E2E8F0", height: 34 }
      : false,
    webPreferences: {
      preload: path.join(__dirname, "preload.js"),
      contextIsolation: true,
      nodeIntegration: false,
      partition: "persist:dmxplay"
    }
  });

  mainWindow.webContents.setUserAgent(`${mainWindow.webContents.getUserAgent()} DMXplayDesktop/1.0`);

  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (shouldOpenExternally(url)) {
      shell.openExternal(url);
      return { action: "deny" };
    }
    return { action: "allow" };
  });

  mainWindow.webContents.on("will-navigate", (event, url) => {
    if (shouldOpenExternally(url)) {
      event.preventDefault();
      shell.openExternal(url);
    }
  });

  mainWindow.loadURL(PORTAL_URL);
  mainWindow.on("closed", () => {
    mainWindow = null;
  });
}

function openDownloaderWindow(prefillUrl = "") {
  if (downloaderWindow && !downloaderWindow.isDestroyed()) {
    downloaderWindow.show();
    downloaderWindow.focus();
    if (prefillUrl) {
      downloaderWindow.webContents.send("dmx:prefill-url", prefillUrl);
    }
    return;
  }

  downloaderWindow = new BrowserWindow({
    width: 560,
    height: 680,
    minWidth: 440,
    minHeight: 500,
    backgroundColor: "#081020",
    title: "DMXplay Link Downloader (Cobalt v10)",
    autoHideMenuBar: true,
    webPreferences: {
      preload: path.join(__dirname, "preload.js"),
      contextIsolation: true,
      nodeIntegration: false
    }
  });

  downloaderWindow.loadFile(path.join(__dirname, "downloader-ui.html"));
  downloaderWindow.webContents.once("did-finish-load", () => {
    downloaderWindow.webContents.send("dmx:downloads-updated", downloads);
    if (prefillUrl) {
      downloaderWindow.webContents.send("dmx:prefill-url", prefillUrl);
    }
  });
  downloaderWindow.on("closed", () => {
    downloaderWindow = null;
  });
}

function startClipboardWatcher() {
  if (clipboardTimer) clearInterval(clipboardTimer);
  clipboardTimer = setInterval(() => {
    if (!clipboardWatchEnabled) return;
    const text = String(clipboard.readText() || "").trim();
    if (!text || text === lastClipboardUrl) return;
    if (MEDIA_URL_RE.test(text)) {
      lastClipboardUrl = text;
      if (Notification.isSupported()) {
        const n = new Notification({
          title: "Media Link Detected",
          body: "Click to download with DMXplay Cobalt Engine"
        });
        n.on("click", () => openDownloaderWindow(text));
        n.show();
      }
    }
  }, 2200);
}

function createTray() {
  const iconPath = path.join(__dirname, "assets", "icon.png");
  const icon = fs.existsSync(iconPath) ? nativeImage.createFromPath(iconPath) : nativeImage.createEmpty();
  tray = new Tray(icon);
  tray.setToolTip("DMXplay Desktop");
  const menu = Menu.buildFromTemplate([
    { label: "Open DMXplay", click: () => (mainWindow ? mainWindow.show() : createMainWindow()) },
    { label: "Link Downloader (Ctrl+D)", click: () => openDownloaderWindow() },
    { label: "Open Downloads Folder", click: () => { ensureDownloadsDir(); shell.openPath(downloadsDir); } },
    { type: "separator" },
    { label: "Quit", click: () => app.quit() }
  ]);
  tray.setContextMenu(menu);
  tray.on("click", () => (mainWindow ? mainWindow.show() : createMainWindow()));
}

function registerIpc() {
  ipcMain.handle("dmx:get-version", () => app.getVersion());
  ipcMain.handle("dmx:get-downloads", () => downloads);
  ipcMain.handle("dmx:open-folder", () => {
    ensureDownloadsDir();
    return shell.openPath(downloadsDir);
  });
  ipcMain.handle("dmx:reveal-file", (_e, filePath) => {
    if (filePath && fs.existsSync(filePath)) shell.showItemInFolder(filePath);
  });
  ipcMain.handle("dmx:open-file", (_e, filePath) => {
    if (filePath && fs.existsSync(filePath)) return shell.openPath(filePath);
    return "Missing file";
  });
  ipcMain.handle("dmx:open-downloader", (_e, url) => openDownloaderWindow(url || ""));
  ipcMain.handle("dmx:open-external", (_e, url) => {
    if (typeof url === "string" && /^https?:\/\//i.test(url)) shell.openExternal(url);
  });
  ipcMain.handle("dmx:get-clipboard-watch", () => clipboardWatchEnabled);
  ipcMain.handle("dmx:set-clipboard-watch", (_e, enabled) => {
    clipboardWatchEnabled = Boolean(enabled);
    return clipboardWatchEnabled;
  });
  ipcMain.handle("dmx:read-clipboard", () => String(clipboard.readText() || "").trim());

  ipcMain.handle("dmx:start-download", (_e, payload = {}) => {
    const rawUrl = String(payload.url || "").trim();
    const format = String(payload.format || "mp4_720").trim();
    if (!/^https?:\/\//i.test(rawUrl)) {
      return { ok: false, error: "Please enter a valid http(s) URL." };
    }
    const item = {
      id: `${Date.now()}_${Math.floor(Math.random() * 1000)}`,
      url: rawUrl,
      title: rawUrl,
      format,
      status: "resolving",
      progress: 0,
      receivedBytes: 0,
      totalBytes: 0,
      retries: 0,
      engine: "Cobalt v10 Edge",
      filePath: "",
      error: ""
    };
    downloads.unshift(item);
    broadcastQueue();
    runDownloadJob(item.id);
    return { ok: true, id: item.id };
  });

  ipcMain.handle("dmx:retry-download", (_e, id) => {
    const item = downloads.find((d) => d.id === id);
    if (!item) return { ok: false };
    item.retries = 0;
    item.error = "";
    item.status = "resolving";
    broadcastQueue();
    runDownloadJob(id);
    return { ok: true };
  });

  ipcMain.handle("dmx:remove-download", (_e, id) => {
    downloads = downloads.filter((d) => d.id !== id);
    broadcastQueue();
    return { ok: true };
  });
}

const gotLock = app.requestSingleInstanceLock();
if (!gotLock) {
  app.quit();
} else {
  app.on("second-instance", () => {
    if (mainWindow) {
      if (mainWindow.isMinimized()) mainWindow.restore();
      mainWindow.focus();
    }
  });

  app.whenReady().then(() => {
    loadQueue();
    registerIpc();
    createMainWindow();
    createTray();
    startClipboardWatcher();
    globalShortcut.register("CommandOrControl+D", () => openDownloaderWindow());
  });

  app.on("will-quit", () => {
    globalShortcut.unregisterAll();
    if (clipboardTimer) clearInterval(clipboardTimer);
  });

  app.on("window-all-closed", () => {
    if (process.platform !== "darwin") app.quit();
  });
}
