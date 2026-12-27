(() => {
  "use strict";
  let selected = false;
  let speed = 1;
  const applied = new WeakSet();

  function apply(media) {
    if (!selected || !(media instanceof HTMLMediaElement)) return;
    try {
      media.playbackRate = speed;
      if ("defaultPlaybackRate" in media) media.defaultPlaybackRate = speed;
      if ("preservesPitch" in media) media.preservesPitch = true;
      else if ("mozPreservesPitch" in media) media.mozPreservesPitch = true;
      applied.add(media);
    } catch (_) {}
  }

  function scan(root) {
    if (!root || !root.querySelectorAll) return;
    if (root instanceof HTMLMediaElement) apply(root);
    root.querySelectorAll("video,audio").forEach(apply);
    root.querySelectorAll("*").forEach((element) => {
      if (element.shadowRoot) scan(element.shadowRoot);
    });
  }

  function setSpeed(message) {
    selected = Boolean(message.selected);
    speed = Math.max(0.1, Math.min(16, Number(message.speed) || 1));
    if (selected) scan(document);
  }

  browser.runtime.onMessage.addListener((message) => {
    if (message && message.type === "setPlaybackSpeed") setSpeed(message);
  });
  browser.runtime.sendMessage({ type: "getPlaybackSpeed" }).then((state) => {
    if (state) setSpeed(state);
  }).catch(() => {});

  const observer = new MutationObserver((records) => {
    for (const record of records) {
      for (const node of record.addedNodes) scan(node);
    }
  });
  const beginObserving = () => {
    if (document.documentElement) observer.observe(document.documentElement, { childList: true, subtree: true });
    scan(document);
  };
  if (document.documentElement) beginObserving();
  else document.addEventListener("DOMContentLoaded", beginObserving, { once: true });

  // Re-scan open shadow roots for SPA player replacements. Content scripts run in
  // Gecko's isolated world, so patching the page's attachShadow prototype is not reliable.
  setInterval(() => { if (selected) scan(document); }, 1000);
  document.addEventListener("loadedmetadata", (event) => apply(event.target), true);
  document.addEventListener("ratechange", (event) => {
    const media = event.target;
    if (selected && media instanceof HTMLMediaElement && applied.has(media) && media.playbackRate !== speed) apply(media);
  }, true);
})();
