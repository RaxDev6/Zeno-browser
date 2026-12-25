let zenoSerifEnabled = false;
let zenoSerifFont = "system";
let zenoCustomFontDataUrl = null;
let zenoCustomFontFormat = null;

const port = browser.runtime.connectNative("zenoSerif");

function broadcastToTabs(enabled, font, customFontDataUrl, customFontFormat) {
  browser.tabs.query({}).then((tabs) => {
    for (const tab of tabs) {
      if (tab.id !== undefined) {
        browser.tabs
          .sendMessage(tab.id, {
            type: "setZenoSerif",
            enabled,
            font,
            customFontDataUrl,
            customFontFormat,
          })
          .catch(() => {});
      }
    }
  }).catch(() => {});
}

port.onMessage.addListener((msg) => {
  if (!msg) return;
  let changed = false;
  if (typeof msg.font === "string" && msg.font.length > 0) {
    zenoSerifFont = msg.font;
    zenoSerifEnabled = msg.font !== "system";
    changed = true;
  } else if (typeof msg.enabled === "boolean") {
    zenoSerifEnabled = msg.enabled;
    changed = true;
  }
  if (typeof msg.customFontDataUrl === "string" && msg.customFontDataUrl.length > 0) {
    zenoCustomFontDataUrl = msg.customFontDataUrl;
    zenoCustomFontFormat = typeof msg.customFontFormat === "string" ? msg.customFontFormat : "truetype";
    changed = true;
  } else if (changed && !zenoSerifFont.startsWith("custom_")) {
    zenoCustomFontDataUrl = null;
    zenoCustomFontFormat = null;
  }
  if (changed) {
    broadcastToTabs(zenoSerifEnabled, zenoSerifFont, zenoCustomFontDataUrl, zenoCustomFontFormat);
  }
});

browser.runtime.onMessage.addListener((msg, _sender, sendResponse) => {
  if (msg && msg.type === "getZenoSerif") {
    sendResponse({
      enabled: zenoSerifEnabled,
      font: zenoSerifFont,
      customFontDataUrl: zenoCustomFontDataUrl,
      customFontFormat: zenoCustomFontFormat,
    });
  }
});
