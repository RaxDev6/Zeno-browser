let currentSpeed = 1.0;
let port = null;

const MIN_SPEED = 0.25;
const MAX_SPEED = 4.0;
const STATUS_WINDOW_MS = 2500;

// Track best (highest-score) status per tab so idle/hidden/ad frames do not overwrite
// the active fullscreen or playing video's status.
const bestStatusByTab = new Map();

function clampSpeed(speed) {
  const num = Number(speed);
  if (!Number.isFinite(num) || num <= 0) return null;
  return Math.min(MAX_SPEED, Math.max(MIN_SPEED, num));
}

function connectNativePort() {
  try {
    port = browser.runtime.connectNative("zenoMediaControls");
    port.onMessage.addListener((msg) => {
      if (msg && typeof msg.speed === "number") {
        const next = clampSpeed(msg.speed);
        if (next !== null) {
          currentSpeed = next;
          // Clear cached frame scores on an explicit speed change so the new request reports cleanly.
          bestStatusByTab.clear();
          broadcastSpeed(currentSpeed, Boolean(msg.userInitiated));
        }
      }
    });
    port.onDisconnect.addListener(() => {
      port = null;
    });
  } catch (_err) {
    port = null;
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
    }
  }
}

function shouldForwardStatus(tabId, score, isFullscreen, userInitiated) {
  const key = tabId === undefined ? "__active__" : tabId;
  const now = Date.now();
  const prev = bestStatusByTab.get(key);
  const incomingScore = typeof score === "number" ? score : 0;

  if (!prev || now - prev.timestamp > STATUS_WINDOW_MS) {
    bestStatusByTab.set(key, { score: incomingScore, isFullscreen: Boolean(isFullscreen), timestamp: now });
    return true;
  }

  // Always allow fullscreen or strictly higher-priority video reports to replace older ones.
  if (Boolean(isFullscreen) && !prev.isFullscreen) {
    bestStatusByTab.set(key, { score: incomingScore, isFullscreen: true, timestamp: now });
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

  // Drop lower-priority idle/background frame reports within the active window,
  // even if userInitiated is true (another frame in the same tab has the real player).
  return false;
}

function buildFallbackScript(speed, userInitiated) {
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
    function setPitch(video, enabled) {
      try {
        if ("preservesPitch" in video) video.preservesPitch = enabled;
        else if ("mozPreservesPitch" in video) video.mozPreservesPitch = enabled;
      } catch (_err) {}
    }
    function setRate(video, rate) {
      try {
        setPitch(video, true);
        video.defaultPlaybackRate = rate;
        if (protoDesc && typeof protoDesc.set === "function") {
          protoDesc.set.call(video, rate);
        } else {
          video.playbackRate = rate;
        }
        if (Math.abs(video.playbackRate - rate) > 0.05 && Math.abs(rate - 1.0) > 0.001) {
          setPitch(video, false);
          if (protoDesc && typeof protoDesc.set === "function") {
            protoDesc.set.call(video, rate);
          } else {
            video.playbackRate = rate;
          }
        }
        return Math.abs(video.playbackRate - rate) <= 0.05;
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
      for (const v of root.querySelectorAll("video")) {
        if (!seen.has(v)) { seen.add(v); out.push(v); }
      }
      for (const el of root.querySelectorAll("*")) {
        const sr = getShadow(el);
        if (sr) collect(sr, out, seen);
      }
    }
    const videos = [];
    collect(document, videos, new Set());
    let applied = 0;
    let isDrm = false;
    let actualSpeed = 1.0;
    let score = -1;
    const fsEl = document.fullscreenElement || document.webkitFullscreenElement || document.mozFullScreenElement;
    for (const v of videos) {
      if (v.mediaKeys) isDrm = true;
      if (setRate(v, target)) applied++;
      let s = 0;
      if (fsEl && (fsEl === v || (fsEl.contains && fsEl.contains(v)))) s += 10000;
      if (!v.paused && !v.ended && v.readyState > 0) s += 1000;
      if (v.mediaKeys) s += 200;
      if (s > score) {
        score = s;
        actualSpeed = typeof v.playbackRate === "number" ? v.playbackRate : actualSpeed;
      }
    }
    return {
      ok: true,
      applied,
      totalVideos: videos.length,
      actualSpeed,
      requestedSpeed: target,
      supported: videos.length === 0 || applied > 0,
      isDrm,
      score,
      isFullscreen: score >= 10000,
    };
  })();`;
}

function applySpeedToTab(tabId, speed, userInitiated) {
  if (tabId === undefined) return;
  const message = {
    type: "setPlaybackSpeed",
    speed,
    userInitiated: Boolean(userInitiated),
  };
  browser.tabs.sendMessage(tabId, message)
    .then((resp) => {
      // sendMessage resolves with the first frame that responds. If a wrapper top frame has
      // 0 videos or failed, also run executeScript across all frames so nested/iframe players get the rate.
      if (!resp || !resp.ok || resp.totalVideos === 0) {
        return browser.tabs.executeScript(tabId, {
          allFrames: true,
          matchAboutBlank: true,
          code: buildFallbackScript(speed, userInitiated),
        }).then((results) => {
          if (userInitiated && Array.isArray(results)) {
            const withVideos = results.filter((r) => r && r.totalVideos > 0);
            if (withVideos.length > 0) {
              withVideos.sort((a, b) => (b.score || 0) - (a.score || 0));
              const best = withVideos[0];
              if (shouldForwardStatus(tabId, best.score, best.isFullscreen, true)) {
                postNativeMessage({
                  type: "playbackStatus",
                  tabId,
                  requestedSpeed: best.requestedSpeed,
                  actualSpeed: best.actualSpeed,
                  applied: best.applied,
                  totalVideos: best.totalVideos,
                  supported: best.supported,
                  isDrm: best.isDrm,
                  userInitiated: true,
                  reason: best.supported ? "" : (best.isDrm ? "drm_rejected" : "rate_rejected"),
                });
              }
            }
          }
        });
      }
    })
    .catch(() => {
      browser.tabs.executeScript(tabId, {
        allFrames: true,
        matchAboutBlank: true,
        code: buildFallbackScript(speed, userInitiated),
      }).catch(() => {});
    });
}

function broadcastSpeed(speed, userInitiated) {
  browser.tabs.query({}).then((tabs) => {
    // Apply to active tab(s) first so the visible video responds immediately.
    const sorted = tabs.slice().sort((a, b) => Number(Boolean(b.active)) - Number(Boolean(a.active)));
    for (const tab of sorted) {
      applySpeedToTab(tab.id, speed, userInitiated && Boolean(tab.active));
    }
  }).catch(() => {});
}

browser.tabs.onUpdated.addListener((tabId, changeInfo) => {
  if (changeInfo.status === "complete" || changeInfo.status === "loading" || Boolean(changeInfo.url)) {
    if (Math.abs(currentSpeed - 1.0) > 0.001) {
      applySpeedToTab(tabId, currentSpeed, false);
    }
  }
});

browser.tabs.onActivated.addListener((activeInfo) => {
  if (activeInfo && typeof activeInfo.tabId === "number") {
    bestStatusByTab.delete(activeInfo.tabId);
    if (Math.abs(currentSpeed - 1.0) > 0.001) {
      applySpeedToTab(activeInfo.tabId, currentSpeed, false);
    }
  }
});

browser.tabs.onRemoved.addListener((tabId) => {
  bestStatusByTab.delete(tabId);
});

browser.runtime.onMessage.addListener((msg, sender, sendResponse) => {
  if (!msg) return;
  if (msg.type === "getPlaybackSpeed") {
    sendResponse({ speed: currentSpeed });
    return;
  }
  if (msg.type === "playbackStatus") {
    const senderTabId = sender && sender.tab ? sender.tab.id : undefined;
    const isActiveTab = sender && sender.tab ? Boolean(sender.tab.active) : false;
    // Only surface status updates from the active tab and prioritize fullscreen/playing frames.
    if (isActiveTab || senderTabId === undefined) {
      if (shouldForwardStatus(senderTabId, msg.score, msg.isFullscreen, Boolean(msg.userInitiated))) {
        postNativeMessage({
          type: "playbackStatus",
          tabId: senderTabId,
          requestedSpeed: msg.requestedSpeed,
          actualSpeed: msg.actualSpeed,
          applied: msg.applied,
          totalVideos: msg.totalVideos,
          supported: Boolean(msg.supported),
          isDrm: Boolean(msg.isDrm),
          userInitiated: Boolean(msg.userInitiated),
          reason: typeof msg.reason === "string" ? msg.reason : "",
        });
      }
    }
  }
});

connectNativePort();
