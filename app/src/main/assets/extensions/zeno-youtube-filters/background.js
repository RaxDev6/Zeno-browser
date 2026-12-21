let filters = {
  blockShorts: false,
  blockPlayables: false,
  blockRecommended: false,
  blockDistracting: false,
  blockThumbnails: false,
  blockAutoDubbed: false,
  blockMembersOnly: false,
};

const port = browser.runtime.connectNative("zenoYoutubeFilters");

function broadcastToTabs(nextFilters) {
  browser.tabs.query({}).then((tabs) => {
    for (const tab of tabs) {
      if (tab.id !== undefined) {
        browser.tabs.sendMessage(tab.id, { type: "setYoutubeFilters", filters: nextFilters }).catch(() => {});
      }
    }
  }).catch(() => {});
}

port.onMessage.addListener((msg) => {
  if (msg && typeof msg === "object") {
    filters = {
      blockShorts: Boolean(msg.blockShorts),
      blockPlayables: Boolean(msg.blockPlayables),
      blockRecommended: Boolean(msg.blockRecommended),
      blockDistracting: Boolean(msg.blockDistracting),
      blockThumbnails: Boolean(msg.blockThumbnails),
      blockAutoDubbed: Boolean(msg.blockAutoDubbed),
      blockMembersOnly: Boolean(msg.blockMembersOnly),
    };
    broadcastToTabs(filters);
  }
});

browser.runtime.onMessage.addListener((msg, _sender, sendResponse) => {
  if (msg && msg.type === "getYoutubeFilters") {
    sendResponse({ filters });
  }
});
