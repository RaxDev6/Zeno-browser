let zenoSerifEnabled = true;

const port = browser.runtime.connectNative("zenoSerif");

function broadcastToTabs(enabled) {
  browser.tabs.query({}).then((tabs) => {
    for (const tab of tabs) {
      if (tab.id !== undefined) {
        browser.tabs.sendMessage(tab.id, { type: "setZenoSerif", enabled }).catch(() => {});
      }
    }
  }).catch(() => {});
}

port.onMessage.addListener((msg) => {
  if (msg && typeof msg.enabled === "boolean") {
    zenoSerifEnabled = msg.enabled;
    broadcastToTabs(zenoSerifEnabled);
  }
});

browser.runtime.onMessage.addListener((msg, _sender, sendResponse) => {
  if (msg && msg.type === "getZenoSerif") {
    sendResponse({ enabled: zenoSerifEnabled });
  }
});
