let nightModeEnabled = false;

const port = browser.runtime.connectNative("zenoForcedDark");

function broadcastToTabs(enabled) {
  browser.tabs.query({}).then((tabs) => {
    for (const tab of tabs) {
      if (tab.id !== undefined) {
        browser.tabs.sendMessage(tab.id, { type: "setNightMode", enabled }).catch(() => {});
      }
    }
  }).catch(() => {});
}

port.onMessage.addListener((msg) => {
  if (msg && typeof msg.enabled === "boolean") {
    nightModeEnabled = msg.enabled;
    broadcastToTabs(nightModeEnabled);
  }
});

browser.runtime.onMessage.addListener((msg, _sender, sendResponse) => {
  if (msg && msg.type === "getNightMode") {
    sendResponse({ enabled: nightModeEnabled });
  }
});
