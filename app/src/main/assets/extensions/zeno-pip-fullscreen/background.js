const RECONNECT_DELAYS_MS = [250, 750, 1500, 3000];

let port = null;
let reconnectAttempt = 0;
let reconnectTimer = null;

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
  if (msg.type === "enterVideoFullscreen") {
    enterVideoFullscreen(msg.requestId || 0);
  } else if (msg.type === "exitVideoFullscreen") {
    exitVideoFullscreen();
  }
}

function connectNativePort() {
  if (port) return;
  try {
    port = browser.runtime.connectNative("zenoPipFullscreen");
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

const ENTER_FULLSCREEN_SCRIPT = `(async () => {
  const existingFs = document.fullscreenElement || document.webkitFullscreenElement || document.mozFullScreenElement;
  if (existingFs) {
    const v = existingFs.tagName === "VIDEO" ? existingFs : (existingFs.querySelector && existingFs.querySelector("video"));
    const w = v ? (v.videoWidth || 0) : 0;
    const h = v ? (v.videoHeight || 0) : 0;
    return { ok: true, alreadyFullscreen: true, videoWidth: w, videoHeight: h };
  }

  function getShadow(el) {
    try { if (el.openOrClosedShadowRoot) return el.openOrClosedShadowRoot; } catch (_err) {}
    try { if (el.shadowRoot) return el.shadowRoot; } catch (_err) {}
    return null;
  }

  function collectVideos(root, out, seen) {
    if (!root || !root.querySelectorAll) return;
    try {
      for (const v of root.querySelectorAll("video")) {
        if (!seen.has(v)) { seen.add(v); out.push(v); }
      }
    } catch (_err) {}
    try {
      for (const el of root.querySelectorAll("*")) {
        const sr = getShadow(el);
        if (sr) collectVideos(sr, out, seen);
      }
    } catch (_err) {}
  }

  const videos = [];
  collectVideos(document, videos, new Set());
  if (videos.length === 0) return { ok: false, reason: "no_video" };

  let best = null;
  let bestScore = -1;
  for (const v of videos) {
    const rect = v.getBoundingClientRect ? v.getBoundingClientRect() : { width: 0, height: 0 };
    const area = Math.max(0, rect.width) * Math.max(0, rect.height);
    let score = 0;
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

  const req = best.requestFullscreen || best.webkitRequestFullscreen || best.mozRequestFullScreen;
  if (typeof req !== "function") {
    return { ok: false, reason: "no_fullscreen_api" };
  }
  try {
    await req.call(best);
    const activeFs = document.fullscreenElement || document.webkitFullscreenElement || document.mozFullScreenElement;
    if (!activeFs) {
      return { ok: false, reason: "not_entered" };
    }
    return {
      ok: true,
      alreadyFullscreen: false,
      videoWidth: best.videoWidth || 0,
      videoHeight: best.videoHeight || 0,
    };
  } catch (_err) {
    return { ok: false, reason: "request_denied" };
  }
})();`;

const EXIT_FULLSCREEN_SCRIPT = `(async () => {
  const fsEl = document.fullscreenElement || document.webkitFullscreenElement || document.mozFullScreenElement;
  if (!fsEl) return { ok: true, exited: false };
  const exit = document.exitFullscreen || document.webkitExitFullscreen || document.mozCancelFullScreen;
  if (typeof exit !== "function") return { ok: false };
  try {
    await exit.call(document);
    return { ok: true, exited: true };
  } catch (_err) {
    return { ok: false };
  }
})();`;

function enterVideoFullscreen(requestId) {
  browser.tabs.query({ active: true }).then((tabs) => {
    const tab = Array.isArray(tabs) ? tabs.find((t) => typeof t.id === "number") : null;
    if (!tab) {
      postNativeMessage({ type: "enterVideoFullscreenResult", requestId, ok: false });
      return;
    }
    browser.tabs.executeScript(tab.id, {
      allFrames: true,
      matchAboutBlank: true,
      code: ENTER_FULLSCREEN_SCRIPT,
    }).then((results) => {
      const winner = Array.isArray(results) ? results.find((r) => r && r.ok) : null;
      postNativeMessage({
        type: "enterVideoFullscreenResult",
        requestId,
        ok: Boolean(winner),
        alreadyFullscreen: Boolean(winner && winner.alreadyFullscreen),
        videoWidth: winner ? (winner.videoWidth || 0) : 0,
        videoHeight: winner ? (winner.videoHeight || 0) : 0,
      });
    }).catch(() => {
      postNativeMessage({ type: "enterVideoFullscreenResult", requestId, ok: false });
    });
  }).catch(() => {
    postNativeMessage({ type: "enterVideoFullscreenResult", requestId, ok: false });
  });
}

function exitVideoFullscreen() {
  browser.tabs.query({ active: true }).then((tabs) => {
    if (!Array.isArray(tabs)) return;
    for (const tab of tabs) {
      if (typeof tab.id === "number") {
        browser.tabs.executeScript(tab.id, {
          allFrames: true,
          matchAboutBlank: true,
          code: EXIT_FULLSCREEN_SCRIPT,
        }).catch(() => {});
      }
    }
  }).catch(() => {});
}

connectNativePort();
