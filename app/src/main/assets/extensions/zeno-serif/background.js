let zenoSerifEnabled = true;
let zenoSerifFont = "swish";

const port = browser.runtime.connectNative("zenoSerif");

function broadcastToTabs(enabled, font) {
  browser.tabs.query({}).then((tabs) => {
    for (const tab of tabs) {
      if (tab.id !== undefined) {
        browser.tabs.sendMessage(tab.id, { type: "setZenoSerif", enabled, font }).catch(() => {});
      }
    }
  }).catch(() => {});
}

port.onMessage.addListener((msg) => {
  if (!msg) return;
  let changed = false;
  if (typeof msg.enabled === "boolean") {
    zenoSerifEnabled = msg.enabled;
    changed = true;
  }
  if (typeof msg.font === "string" && msg.font.length > 0) {
    zenoSerifFont = msg.font;
    changed = true;
  }
  if (changed) {
    broadcastToTabs(zenoSerifEnabled, zenoSerifFont);
  }
});

browser.runtime.onMessage.addListener((msg, _sender, sendResponse) => {
  if (msg && msg.type === "getZenoSerif") {
    sendResponse({ enabled: zenoSerifEnabled, font: zenoSerifFont });
  }
});
