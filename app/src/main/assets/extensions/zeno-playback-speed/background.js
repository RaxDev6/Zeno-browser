let selected = false;
let speed = 1;
const port = browser.runtime.connectNative("zenoPlaybackSpeed");

async function sendToFrames(message) {
  try {
    const tabs = await browser.tabs.query({});
    for (const tab of tabs) {
      if (tab.id === undefined) continue;
      try {
        const frames = await browser.webNavigation.getAllFrames({ tabId: tab.id });
        for (const frame of frames || []) {
          browser.tabs.sendMessage(tab.id, message, { frameId: frame.frameId }).catch(() => {});
        }
      } catch (_) {}
    }
  } catch (_) {}
}

port.onMessage.addListener((message) => {
  if (!message || typeof message !== "object") return;
  if (message.type === "setPlaybackSpeed") {
    selected = Boolean(message.selected);
    speed = Math.max(0.1, Math.min(16, Number(message.speed) || 1));
    sendToFrames({ type: "setPlaybackSpeed", selected, speed });
  }
});

browser.runtime.onMessage.addListener((message, _sender, respond) => {
  if (message && message.type === "getPlaybackSpeed") respond({ selected, speed });
});
