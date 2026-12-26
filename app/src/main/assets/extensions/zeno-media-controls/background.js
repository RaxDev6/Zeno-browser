const MIN_SPEED = 0.25;
const MAX_SPEED = 4.0;
const STATUS_WINDOW_MS = 2500;
const RECONNECT_DELAYS_MS = [250, 750, 1500, 3000];

let defaultSpeed = 1.0;
let port = null;
let reconnectAttempt = 0;
let reconnectTimer = null;

// Per-tab speed isolation: Gecko tabId -> selected speed
const tabSpeeds = new Map();

// Track best (highest-score) status per tab so idle/hidden/ad frames do not overwrite
// the active fullscreen or playing media element's status.
const bestStatusByTab = new Map();

function clampSpeed(speed) {
  const num = Number(speed);
  if (!Number.isFinite(num) || num <= 0) return null;
  return Math.min(MAX_SPEED, Math.max(MIN_SPEED, Math.round(num * 100) / 100));
}

function isCustomSpeed(speed) {
  return Math.abs(speed - 1.0) > 0.001;
}

function getSpeedForTab(tabId) {
  if (tabId !== undefined && tabSpeeds.has(tabId)) {
    return tabSpeeds.get(tabId);
  }
  return defaultSpeed;
}

function scheduleReconnect() {
  if (reconnectTimer !== null || reconnectAttempt >= RECONNECT_DELAYS_MS.length) {
    return;
  }
  const delay = RECONNECT_DELAYS_MS[reconnectAttempt];
  reconnectAttempt += 1;
  reconnectTimer = setTimeout(() => {
    reconnectTimer = null;
    connectNativePort();
  }, delay);
}

function handleNativeMessage(msg) {
  if (!msg || typeof msg !== "object") return;

  const type = typeof msg.type === "string" ? msg.type : "setSpeed";

  if (type === "setDefaultSpeed") {
    const next = clampSpeed(msg.speed);
    if (next === null) return;
    defaultSpeed = next;
    if (msg.applyToActive !== false) {
      applySpeedToActiveTab(next, Boolean(msg.userInitiated));
    }
    return;
  }

  if (type === "syncActiveTab") {
    const next = clampSpeed(msg.speed);
    if (next === null) return;
    bestStatusByTab.clear();
    applySpeedToActiveTab(next, false);
    return;
  }

  if (type === "setPipVideoMode") {
    applyPipVideoModeToActiveTab(Boolean(msg.enabled));
    return;
  }

  if (typeof msg.speed === "number") {
    const next = clampSpeed(msg.speed);
    if (next === null) return;
    const target = msg.target || "activeTab";
    const userInitiated = Boolean(msg.userInitiated);
    bestStatusByTab.clear();
    if (target === "allTabs") {
      defaultSpeed = next;
      applySpeedToAllTabs(next, userInitiated);
    } else {
      applySpeedToActiveTab(next, userInitiated);
    }
  }
}

function connectNativePort() {
  if (port) return;
  try {
    port = browser.runtime.connectNative("zenoMediaControls");
    reconnectAttempt = 0;
    if (reconnectTimer !== null) {
      clearTimeout(reconnectTimer);
      reconnectTimer = null;
    }
    port.onMessage.addListener(handleNativeMessage);
    port.onDisconnect.addListener(() => {
      port = null;
      scheduleReconnect();
    });
  } catch (_err) {
    port = null;
    scheduleReconnect();
  }
}

function postNativeMessage(payload) {
  if (!port) {
    connectNativePort();
  }
  if (port) {
    try {
      port.postMessage(payload);
    } catch (_err) {
      port = null;
      scheduleReconnect();
    }
  }
}

function shouldForwardStatus(tabId, score, isFullscreen) {
  const key = tabId === undefined ? "__active__" : tabId;
  const now = Date.now();
  const prev = bestStatusByTab.get(key);
  const incomingScore = typeof score === "number" ? score : 0;

  if (!prev || now - prev.timestamp > STATUS_WINDOW_MS) {
    bestStatusByTab.set(key, {
      score: incomingScore,
      isFullscreen: Boolean(isFullscreen),
      timestamp: now,
    });
    return true;
  }

  if (Boolean(isFullscreen) && !prev.isFullscreen) {
    bestStatusByTab.set(key, {
      score: incomingScore,
      isFullscreen: true,
      timestamp: now,
    });
    return true;
  }

  if (incomingScore >= prev.score) {
    bestStatusByTab.set(key, {
      score: incomingScore,
      isFullscreen: Boolean(isFullscreen) || prev.isFullscreen,
      timestamp: now,
    });
    return true;
  }

  return false;
}

/**
 * Executed across ALL frames (including nested player iframes and about:blank frames)
 * so players like Zee5, Shaka, DASH, HLS, or YouTube never miss a speed command just
 * because another frame responded first.
 */
function buildFrameApplyScript(speed, userInitiated) {
  const safeSpeed = clampSpeed(speed) || 1.0;
  const initiatedFlag = userInitiated ? "true" : "false";
  return `(() => {
    const target = ${safeSpeed};
    if (typeof window.__zenoMediaControlsSetSpeed === "function") {
      return window.__zenoMediaControlsSetSpeed(target, ${initiatedFlag});
    }
    const protoDesc = typeof HTMLMediaElement !== "undefined"
      ? Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, "playbackRate")
      : null;
    const defaultProtoDesc = typeof HTMLMediaElement !== "undefined"
      ? Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, "defaultPlaybackRate")
      : null;
    function setPitch(el, enabled) {
      try {
        if ("preservesPitch" in el) el.preservesPitch = enabled;
        else if ("mozPreservesPitch" in el) el.mozPreservesPitch = enabled;
        else if ("webkitPreservesPitch" in el) el.webkitPreservesPitch = enabled;
      } catch (_err) {}
    }
    function setRate(el, rate) {
      try {
        setPitch(el, true);
        if (defaultProtoDesc && typeof defaultProtoDesc.set === "function") {
          defaultProtoDesc.set.call(el, rate);
        } else {
          el.defaultPlaybackRate = rate;
        }
        if (protoDesc && typeof protoDesc.set === "function") {
          protoDesc.set.call(el, rate);
        } else {
          el.playbackRate = rate;
        }
        const actual = protoDesc && typeof protoDesc.get === "function"
          ? protoDesc.get.call(el)
          : el.playbackRate;
        if (Math.abs(actual - rate) > 0.05 && Math.abs(rate - 1.0) > 0.001) {
          setPitch(el, false);
          if (protoDesc && typeof protoDesc.set === "function") {
            protoDesc.set.call(el, rate);
          } else {
            el.playbackRate = rate;
          }
        }
        const finalActual = protoDesc && typeof protoDesc.get === "function"
          ? protoDesc.get.call(el)
          : el.playbackRate;
        return Math.abs(finalActual - rate) <= 0.05;
      } catch (_err) {
        return false;
      }
    }
    function getShadow(el) {
      try { if (el.openOrClosedShadowRoot) return el.openOrClosedShadowRoot; } catch (_err) {}
      try { if (el.shadowRoot) return el.shadowRoot; } catch (_err) {}
      return null;
    }
    function collect(root, out, seen) {
      if (!root || !root.querySelectorAll) return;
      try {
        for (const m of root.querySelectorAll("video, audio")) {
          if (!seen.has(m)) { seen.add(m); out.push(m); }
        }
      } catch (_err) {}
      try {
        for (const el of root.querySelectorAll("*")) {
          const sr = getShadow(el);
          if (sr) collect(sr, out, seen);
        }
      } catch (_err) {}
    }
    const media = [];
    collect(document, media, new Set());
    let applied = 0;
    let isDrm = false;
    let actualSpeed = 1.0;
    let score = -1;
    const fsEl = document.fullscreenElement || document.webkitFullscreenElement || document.mozFullScreenElement;
    for (const m of media) {
      if (m.mediaKeys) isDrm = true;
      if (setRate(m, target)) applied++;
      let s = 0;
      if (fsEl && (fsEl === m || (fsEl.contains && fsEl.contains(m)))) s += 10000;
      if (!m.paused && !m.ended && m.readyState > 0) s += 1000;
      if (m.tagName === "VIDEO") s += 100;
      if (m.mediaKeys) s += 200;
      if (s > score) {
        score = s;
        actualSpeed = typeof m.playbackRate === "number" ? m.playbackRate : actualSpeed;
      }
    }
    return {
      ok: true,
      applied,
      totalVideos: media.length,
      totalMedia: media.length,
      actualSpeed,
      requestedSpeed: target,
      supported: media.length === 0 || applied > 0,
      isDrm,
      score,
      isFullscreen: score >= 10000,
    };
  })();`;
}

function forwardBestFrameResult(tabId, results, userInitiated) {
  if (!Array.isArray(results)) return;
  const withMedia = results.filter((r) => r && (r.totalMedia > 0 || r.totalVideos > 0));
  if (withMedia.length === 0) return;

  withMedia.sort((a, b) => (b.score || 0) - (a.score || 0));
  const best = withMedia[0];
  if (shouldForwardStatus(tabId, best.score, best.isFullscreen)) {
    postNativeMessage({
      type: "playbackStatus",
      tabId,
      requestedSpeed: best.requestedSpeed,
      actualSpeed: best.actualSpeed,
      applied: best.applied,
      totalMedia: best.totalMedia || best.totalVideos,
      supported: Boolean(best.supported),
      isDrm: Boolean(best.isDrm),
      userInitiated: Boolean(userInitiated),
      locked: isCustomSpeed(best.requestedSpeed),
      reason: best.supported ? "" : (best.isDrm ? "drm_rejected" : "rate_rejected"),
    });
  }
}

/**
 * Always applies across EVERY frame in the tab. Never short-circuits on the first frame
 * returned by sendMessage so nested player iframes always receive the speed update.
 */
function applySpeedToTab(tabId, speed, userInitiated) {
  if (tabId === undefined) return;
  const clamped = clampSpeed(speed);
  if (clamped === null) return;

  tabSpeeds.set(tabId, clamped);

  browser.tabs.executeScript(tabId, {
    allFrames: true,
    matchAboutBlank: true,
    runAt: "document_start",
    code: buildFrameApplyScript(clamped, userInitiated),
  }).then((results) => {
    forwardBestFrameResult(tabId, results, userInitiated);
  }).catch(() => {
    // Fallback for frames that cannot accept executeScript during early load.
    browser.tabs.sendMessage(tabId, {
      type: "setPlaybackSpeed",
      speed: clamped,
      userInitiated: Boolean(userInitiated),
    }).catch(() => {});
  });
}

function buildPipVideoModeScript(enabled) {
  if (!enabled) {
    return `(() => {
      const style = document.getElementById("zeno-pip-clean-style");
      if (style && style.parentNode) style.parentNode.removeChild(style);
      document.querySelectorAll(".zeno-pip-active-video").forEach((el) => {
        el.classList.remove("zeno-pip-active-video");
      });
      document.querySelectorAll(".zeno-pip-ancestor").forEach((el) => {
        el.classList.remove("zeno-pip-ancestor");
      });
      return { ok: true, enabled: false };
    })();`;
  }
  return `(() => {
    const videos = Array.from(document.querySelectorAll("video"));
    if (videos.length === 0) return { ok: false, reason: "no_video" };
    const fsEl = document.fullscreenElement || document.webkitFullscreenElement || document.mozFullScreenElement;
    let best = null;
    let bestScore = -1;
    for (const v of videos) {
      const rect = v.getBoundingClientRect ? v.getBoundingClientRect() : { width: 0, height: 0 };
      const area = Math.max(0, rect.width) * Math.max(0, rect.height);
      let score = 0;
      if (fsEl && (fsEl === v || (fsEl.contains && fsEl.contains(v)))) score += 1000000;
      if (!v.paused && !v.ended && v.readyState > 0) score += 100000;
      if (v.mediaKeys) score += 50000;
      if (area > 0) score += Math.min(40000, area / 100);
      if (v.videoWidth > 0 && v.videoHeight > 0) score += 1000;
      if (score > bestScore) {
        bestScore = score;
        best = v;
      }
    }
    if (!best) return { ok: false, reason: "no_best_video" };

    document.querySelectorAll(".zeno-pip-active-video").forEach((el) => {
      el.classList.remove("zeno-pip-active-video");
    });
    document.querySelectorAll(".zeno-pip-ancestor").forEach((el) => {
      el.classList.remove("zeno-pip-ancestor");
    });

    best.classList.add("zeno-pip-active-video");
    let node = best.parentElement;
    while (node && node !== document.documentElement) {
      node.classList.add("zeno-pip-ancestor");
      node = node.parentElement;
    }

    let style = document.getElementById("zeno-pip-clean-style");
    if (!style) {
      style = document.createElement("style");
      style.id = "zeno-pip-clean-style";
      (document.head || document.documentElement).appendChild(style);
    }
    style.textContent = \`
      html, body {
        overflow: hidden !important;
        background: #000 !important;
        margin: 0 !important;
        padding: 0 !important;
        width: 100vw !important;
        height: 100vh !important;
        max-width: 100vw !important;
        max-height: 100vh !important;
      }
      body *,
      body *::before,
      body *::after {
        visibility: hidden !important;
      }
      .zeno-pip-ancestor {
        visibility: visible !important;
        transform: none !important;
        filter: none !important;
        backdrop-filter: none !important;
        perspective: none !important;
        contain: none !important;
        will-change: auto !important;
        isolation: auto !important;
        opacity: 1 !important;
        overflow: visible !important;
        z-index: auto !important;
        clip-path: none !important;
        mask: none !important;
        background: transparent !important;
      }
      .zeno-pip-ancestor::before,
      .zeno-pip-ancestor::after {
        visibility: hidden !important;
        display: none !important;
      }
      video.zeno-pip-active-video {
        visibility: visible !important;
        opacity: 1 !important;
        position: fixed !important;
        top: 0 !important;
        left: 0 !important;
        right: 0 !important;
        bottom: 0 !important;
        inset: 0 !important;
        width: 100vw !important;
        height: 100vh !important;
        max-width: 100vw !important;
        max-height: 100vh !important;
        min-width: 100vw !important;
        min-height: 100vh !important;
        margin: 0 !important;
        padding: 0 !important;
        object-fit: contain !important;
        background: #000 !important;
        z-index: 2147483647 !important;
        transform: none !important;
        pointer-events: none !important;
      }
    \`;
    return { ok: true, enabled: true };
  })();`;
}

function applyPipVideoModeToActiveTab(enabled) {
  browser.tabs.query({ active: true }).then((tabs) => {
    if (!Array.isArray(tabs) || tabs.length === 0) return;
    const code = buildPipVideoModeScript(enabled);
    for (const tab of tabs) {
      if (typeof tab.id === "number") {
        browser.tabs.executeScript(tab.id, {
          allFrames: true,
          matchAboutBlank: true,
          code,
        }).catch(() => {});
      }
    }
  }).catch(() => {});
}

function applySpeedToActiveTab(speed, userInitiated) {
  browser.tabs.query({ active: true }).then((tabs) => {
    if (!Array.isArray(tabs) || tabs.length === 0) return;
    for (const tab of tabs) {
      if (typeof tab.id === "number") {
        applySpeedToTab(tab.id, speed, userInitiated);
      }
    }
  }).catch(() => {});
}

function applySpeedToAllTabs(speed, userInitiated) {
  browser.tabs.query({}).then((tabs) => {
    const sorted = tabs.slice().sort((a, b) => Number(Boolean(b.active)) - Number(Boolean(a.active)));
    for (const tab of sorted) {
      if (typeof tab.id === "number") {
        applySpeedToTab(tab.id, speed, userInitiated && Boolean(tab.active));
      }
    }
  }).catch(() => {});
}

browser.tabs.onUpdated.addListener((tabId, changeInfo) => {
  if (changeInfo.status === "complete" || changeInfo.status === "loading" || Boolean(changeInfo.url)) {
    const speed = getSpeedForTab(tabId);
    if (isCustomSpeed(speed)) {
      applySpeedToTab(tabId, speed, false);
    }
  }
});

browser.tabs.onActivated.addListener((activeInfo) => {
  if (activeInfo && typeof activeInfo.tabId === "number") {
    bestStatusByTab.delete(activeInfo.tabId);
    const speed = getSpeedForTab(activeInfo.tabId);
    if (isCustomSpeed(speed)) {
      applySpeedToTab(activeInfo.tabId, speed, false);
    }
  }
});

browser.tabs.onRemoved.addListener((tabId) => {
  tabSpeeds.delete(tabId);
  bestStatusByTab.delete(tabId);
});

browser.runtime.onMessage.addListener((msg, sender, sendResponse) => {
  if (!msg) return;
  const senderTabId = sender && sender.tab ? sender.tab.id : undefined;

  if (msg.type === "getPlaybackSpeed") {
    const speed = getSpeedForTab(senderTabId);
    sendResponse({ speed, locked: isCustomSpeed(speed) });
    return;
  }

  if (msg.type === "playbackStatus") {
    const isActiveTab = sender && sender.tab ? Boolean(sender.tab.active) : false;
    if (isActiveTab || senderTabId === undefined) {
      if (shouldForwardStatus(senderTabId, msg.score, msg.isFullscreen)) {
        postNativeMessage({
          type: "playbackStatus",
          tabId: senderTabId,
          requestedSpeed: msg.requestedSpeed,
          actualSpeed: msg.actualSpeed,
          applied: msg.applied,
          totalMedia: msg.totalMedia || msg.totalVideos || 0,
          supported: Boolean(msg.supported),
          isDrm: Boolean(msg.isDrm),
          userInitiated: Boolean(msg.userInitiated),
          locked: Boolean(msg.locked),
          reason: typeof msg.reason === "string" ? msg.reason : "",
        });
      }
    }
  }
});

connectNativePort();
