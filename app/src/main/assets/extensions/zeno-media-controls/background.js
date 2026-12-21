let currentSpeed = 1.0;

const port = browser.runtime.connectNative("zenoMediaControls");

function broadcastSpeed(speed) {
  const needsInjection = Math.abs(speed - 1.0) > 0.001;
  browser.tabs.query({}).then((tabs) => {
    for (const tab of tabs) {
      if (tab.id === undefined) continue;
      if (needsInjection) {
        browser.tabs.executeScript(tab.id, {
          file: "media_controls.js",
          allFrames: true,
        }).then(() => {
          browser.tabs.sendMessage(tab.id, { type: "setPlaybackSpeed", speed }).catch(() => {});
        }).catch(() => {
          browser.tabs.sendMessage(tab.id, { type: "setPlaybackSpeed", speed }).catch(() => {});
        });
      } else {
        browser.tabs.sendMessage(tab.id, { type: "setPlaybackSpeed", speed }).catch(() => {});
      }
    }
  }).catch(() => {});
}

port.onMessage.addListener((msg) => {
  if (msg && typeof msg.speed === "number" && msg.speed > 0) {
    currentSpeed = msg.speed;
    broadcastSpeed(currentSpeed);
  }
});

browser.runtime.onMessage.addListener((msg, _sender, sendResponse) => {
  if (msg && msg.type === "getPlaybackSpeed") {
    sendResponse({ speed: currentSpeed });
  }
});
