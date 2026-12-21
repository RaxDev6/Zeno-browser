let currentSpeed = 1.0;

const port = browser.runtime.connectNative("zenoMediaControls");

function buildFallbackScript(speed) {
  const safeSpeed = Number(speed);
  return `(() => {
    const target = Math.min(2.0, Math.max(0.25, ${safeSpeed}));
    if (typeof window.__zenoMediaControlsSetSpeed === "function") {
      window.__zenoMediaControlsSetSpeed(target);
      return;
    }
    const protoDesc = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, "playbackRate");
    function setRate(video, rate) {
      try {
        if ("preservesPitch" in video) video.preservesPitch = true;
        else if ("mozPreservesPitch" in video) video.mozPreservesPitch = true;
        video.defaultPlaybackRate = rate;
        video.playbackRate = rate;
        if (Math.abs(video.playbackRate - rate) > 0.001 && protoDesc && typeof protoDesc.set === "function") {
          protoDesc.set.call(video, rate);
        }
      } catch (_err) {}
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
    for (const v of videos) {
      setRate(v, target);
    }
  })();`;
}

function applySpeedToTab(tabId, speed) {
  if (tabId === undefined) return;
  browser.tabs.sendMessage(tabId, { type: "setPlaybackSpeed", speed })
    .then((resp) => {
      if (!resp || !resp.ok) {
        return browser.tabs.executeScript(tabId, {
          allFrames: true,
          matchAboutBlank: false,
          code: buildFallbackScript(speed),
        });
      }
    })
    .catch(() => {
      browser.tabs.executeScript(tabId, {
        allFrames: true,
        matchAboutBlank: false,
        code: buildFallbackScript(speed),
      }).catch(() => {});
    });
}

function broadcastSpeed(speed) {
  browser.tabs.query({}).then((tabs) => {
    for (const tab of tabs) {
      applySpeedToTab(tab.id, speed);
    }
  }).catch(() => {});
}

port.onMessage.addListener((msg) => {
  if (msg && typeof msg.speed === "number" && Number.isFinite(msg.speed) && msg.speed > 0) {
    currentSpeed = msg.speed;
    broadcastSpeed(currentSpeed);
  }
});

browser.tabs.onUpdated.addListener((tabId, changeInfo) => {
  if (changeInfo.status === "complete" && Math.abs(currentSpeed - 1.0) > 0.001) {
    applySpeedToTab(tabId, currentSpeed);
  }
});

browser.runtime.onMessage.addListener((msg, _sender, sendResponse) => {
  if (msg && msg.type === "getPlaybackSpeed") {
    sendResponse({ speed: currentSpeed });
  }
});
