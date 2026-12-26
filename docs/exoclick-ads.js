/**
 * Reusable ExoClick Ad Loader & Hybrid WebView Guard for dmxplay.site
 *
 * Features:
 * 1. Reads zone IDs from `window.DMX_EXOCLICK_CONFIG` (populated via untracked `ads-config.js`
 *    or environment variables like NEXT_PUBLIC_EXOCLICK_BANNER_ZONE / EXOCLICK_POPUNDER_ZONE).
 * 2. HYBRID RULE: Automatically detects when opened inside the DMXplay native Android WebView
 *    (via User-Agent token `DMXplayAndroidApp` or JS bridge `window.DMXplayNativeBridge`) and
 *    disables ExoClick popunders and overlapping banners to prevent conflicts with Start.io ads.
 * 3. Renders responsive banner slots inside `.exoclick-slot[data-exo-key]` containers.
 * 4. Enforces frequency capping (max 1 popunder per session/hour via localStorage + sessionStorage).
 */
(function () {
  "use strict";

  var PROVIDER_SRC = "https://a.magsrv.com/ad-provider.js";
  var POPUNDER_STORAGE_KEY = "dmx_exo_last_popunder_ts";
  var POPUNDER_SESSION_KEY = "dmx_exo_popunder_session_shown";

  function isConfigured(zoneId) {
    var v = String(zoneId || "").trim();
    return Boolean(v && v !== "NOT_CONFIGURED" && /^\d+$/.test(v));
  }

  function isRunningInsideAndroidApp() {
    try {
      var ua = String(navigator.userAgent || "");
      if (ua.indexOf("DMXplayAndroidApp") !== -1) return true;
      if (window.DMXplayNativeBridge || window.AndroidYtBridge) return true;
      // Standard Android WebView heuristic (; wv) combined with DMXplay host
      if (/; wv\)/i.test(ua) && /dmxplay/i.test(window.location.hostname || "")) return true;
    } catch (_err) {
      return false;
    }
    return false;
  }

  function readConfig() {
    var raw = window.DMX_EXOCLICK_CONFIG || {};
    return {
      bannerZoneId: raw.bannerZoneId || raw.EXOCLICK_BANNER_ZONE || "NOT_CONFIGURED",
      nativeZoneId: raw.nativeZoneId || raw.EXOCLICK_NATIVE_ZONE || "NOT_CONFIGURED",
      footerZoneId: raw.footerZoneId || raw.EXOCLICK_FOOTER_ZONE || "NOT_CONFIGURED",
      popunderZoneId: raw.popunderZoneId || raw.EXOCLICK_POPUNDER_ZONE || "NOT_CONFIGURED",
      popunderCooldownMinutes: Math.max(15, Number(raw.popunderCooldownMinutes || 60)),
      enablePopunder: raw.enablePopunder !== false
    };
  }

  function ensureProviderScript() {
    if (document.getElementById("dmx-exoclick-provider")) return;
    var s = document.createElement("script");
    s.id = "dmx-exoclick-provider";
    s.async = true;
    s.type = "application/javascript";
    s.src = PROVIDER_SRC;
    document.head.appendChild(s);
  }

  function renderResponsiveBanners(cfg) {
    var slots = document.querySelectorAll(".exoclick-slot[data-exo-key]");
    if (!slots.length) return false;

    var injectedAny = false;
    slots.forEach(function (slot) {
      if (slot.getAttribute("data-exo-mounted") === "true") return;
      var key = slot.getAttribute("data-exo-key");
      var zoneId = cfg[key] || "";
      if (!isConfigured(zoneId)) {
        slot.setAttribute("hidden", "hidden");
        return;
      }

      slot.removeAttribute("hidden");
      slot.style.display = "flex";
      slot.style.justifyContent = "center";
      slot.style.alignItems = "center";
      slot.style.width = "100%";
      slot.style.maxWidth = "728px";
      slot.style.margin = "12px auto";
      slot.style.overflow = "hidden";

      var ins = document.createElement("ins");
      ins.className = "eas6a97888e2";
      ins.setAttribute("data-zoneid", String(zoneId).trim());
      slot.appendChild(ins);
      slot.setAttribute("data-exo-mounted", "true");
      injectedAny = true;
    });

    if (injectedAny) {
      ensureProviderScript();
      (window.AdProvider = window.AdProvider || []).push({ serve: {} });
    }
    return injectedAny;
  }

  function canTriggerPopunder(cooldownMinutes) {
    try {
      if (sessionStorage.getItem(POPUNDER_SESSION_KEY) === "1") return false;
      var lastTs = Number(localStorage.getItem(POPUNDER_STORAGE_KEY) || "0");
      var cooldownMs = cooldownMinutes * 60 * 1000;
      return (Date.now() - lastTs) >= cooldownMs;
    } catch (_err) {
      return false;
    }
  }

  function markPopunderShown() {
    try {
      sessionStorage.setItem(POPUNDER_SESSION_KEY, "1");
      localStorage.setItem(POPUNDER_STORAGE_KEY, String(Date.now()));
    } catch (_err) {}
  }

  function initFrequencyCappedPopunder(cfg) {
    if (!cfg.enablePopunder || !isConfigured(cfg.popunderZoneId)) return;
    if (!canTriggerPopunder(cfg.popunderCooldownMinutes)) return;

    var armed = true;
    function onFirstUserGesture() {
      if (!armed) return;
      armed = false;
      document.removeEventListener("click", onFirstUserGesture, true);
      if (!canTriggerPopunder(cfg.popunderCooldownMinutes)) return;

      markPopunderShown();
      var ins = document.createElement("ins");
      ins.className = "eas6a97888e3";
      ins.setAttribute("data-zoneid", String(cfg.popunderZoneId).trim());
      ins.style.display = "none";
      document.body.appendChild(ins);
      ensureProviderScript();
      (window.AdProvider = window.AdProvider || []).push({ serve: {} });
    }

    document.addEventListener("click", onFirstUserGesture, true);
  }

  function init() {
    var insideApp = isRunningInsideAndroidApp();
    window.DMX_IS_ANDROID_WEBVIEW = insideApp;

    if (insideApp) {
      // Hide ExoClick slots cleanly inside the Android WebView so Start.io owns native monetization
      document.querySelectorAll(".exoclick-slot").forEach(function (el) {
        el.style.display = "none";
        el.setAttribute("hidden", "hidden");
      });
      return;
    }

    var cfg = readConfig();
    renderResponsiveBanners(cfg);
    initFrequencyCappedPopunder(cfg);
  }

  window.DMXExoClick = {
    init: init,
    isAndroidWebView: isRunningInsideAndroidApp
  };

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init);
  } else {
    init();
  }
})();
