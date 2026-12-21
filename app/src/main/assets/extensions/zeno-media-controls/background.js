let currentSpeed = 1.0;
let port = null;

const MIN_SPEED = 0.25;
const MAX_SPEED = 4.0;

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
    function setRate(video, rate) {
      try {
        if ("preservesPitch" in video) video.preservesPitch = true;
        else if ("mozPreservesPitch" in video) video.mozPreservesPitch = true;
        video.defaultPlaybackRate = rate;
        video.playbackRate = rate;
        if (Math.abs(video.playbackRate - rate) > 0.01 && protoDesc && typeof protoDesc.set === "function") {
          protoDesc.set.call(video, rate);
        }
        return Math.abs(video.playbackRate - rate) <= 0.05;
      } catch (_err) {
        return false;
      }
    }
    function collect(root, out) {
      if (!root || !root.querySelectorAll) return;
      for (const v of root.querySelectorAll("video")) out.push(v);
      for (const el of root.querySelectorAll("*")) {
        if (el.shadowRoot) collect(el.shadowRoot, out);
      }
    }
    const videos = [];
    collect(document, videos);
    let applied = 0;
    let isDrm = false;
    let actualSpeed = 1.0;
    for (const v of videos) {
      if (v.mediaKeys) isDrm = true;
      if (setRate(v, target)) applied++;
      actualSpeed = typeof v.playbackRate === "number" ? v.playbackRate : actualSpeed;
    }
    return {
      ok: true,
      applied,
      totalVideos: videos.length,
      actualSpeed,
      requestedSpeed: target,
      supported: videos.length === 0 || applied > 0,
      isDrm,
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
      if (!resp || !resp.ok) {
        return browser.tabs.executeScript(tabId, {
          allFrames: true,
          matchAboutBlank: true,
          code: buildFallbackScript(speed, userInitiated),
        }).then((results) => {
          if (userInitiated && Array.isArray(results)) {
            const best = results.find((r) => r && r.totalVideos > 0);
            if (best) {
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
  if (changeInfo.status === "complete" || Boolean(changeInfo.url)) {
    if (Math.abs(currentSpeed - 1.0) > 0.001) {
      applySpeedToTab(tabId, currentSpeed, false);
    }
  }
});

browser.tabs.onActivated.addListener((activeInfo) => {
  if (activeInfo && typeof activeInfo.tabId === "number" && Math.abs(currentSpeed - 1.0) > 0.001) {
    applySpeedToTab(activeInfo.tabId, currentSpeed, false);
  }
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
    // Only surface status updates from the active tab to avoid background tab noise.
    if (isActiveTab || senderTabId === undefined) {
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
});

connectNativePort();
