(() => {
  if (globalThis.__zenoMediaControlsLoaded) return;
  globalThis.__zenoMediaControlsLoaded = true;

  let targetSpeed = 1.0;
  let applying = false;
  const hookedVideos = new WeakSet();
  const rateRetryCounts = new WeakMap();
  const MAX_RATE_RETRIES = 6;

  function applyToVideo(video) {
    if (!video || typeof video.playbackRate !== "number") return;
    if (applying) return;
    try {
      if ("preservesPitch" in video) {
        video.preservesPitch = true;
      } else if ("mozPreservesPitch" in video) {
        video.mozPreservesPitch = true;
      }
      if (Math.abs(video.playbackRate - targetSpeed) > 0.001) {
        applying = true;
        // Preserve current playback position when changing rate.
        const savedTime = video.currentTime;
        video.defaultPlaybackRate = targetSpeed;
        video.playbackRate = targetSpeed;
        if (Math.abs(video.currentTime - savedTime) > 1.5 && video.seekable && video.seekable.length > 0) {
          video.currentTime = savedTime;
        }
      }
    } catch (_err) {
      // Some site players or restricted media pipelines may reject programmatic rate changes.
    } finally {
      applying = false;
    }
  }

  function hookVideo(video) {
    if (!video || hookedVideos.has(video)) return;
    hookedVideos.add(video);

    const enforce = () => {
      if (Math.abs(targetSpeed - 1.0) > 0.001) {
        applyToVideo(video);
      }
    };

    video.addEventListener("loadedmetadata", enforce, { passive: true });
    video.addEventListener("play", enforce, { passive: true });
    video.addEventListener("playing", enforce, { passive: true });
    // Re-apply if a site player (e.g., Shaka / Dash.js / Video.js / ZEE5) resets playbackRate.
    video.addEventListener("ratechange", () => {
      if (applying) return;
      if (Math.abs(targetSpeed - 1.0) > 0.001 && Math.abs(video.playbackRate - targetSpeed) > 0.001) {
        const retries = rateRetryCounts.get(video) || 0;
        if (retries < MAX_RATE_RETRIES) {
          rateRetryCounts.set(video, retries + 1);
          setTimeout(() => applyToVideo(video), 0);
        }
      } else {
        rateRetryCounts.delete(video);
      }
    }, { passive: true });

    applyToVideo(video);
  }

  function collectVideos(root, out) {
    if (!root || !root.querySelectorAll) return;
    const direct = root.querySelectorAll("video");
    for (const v of direct) out.push(v);

    const all = root.querySelectorAll("*");
    for (const el of all) {
      if (el.shadowRoot) {
        collectVideos(el.shadowRoot, out);
      }
    }
  }

  function applyAll() {
    const videos = [];
    collectVideos(document, videos);
    for (const v of videos) {
      hookVideo(v);
      applyToVideo(v);
    }
  }

  let scheduled = false;
  function scheduleApplyAll() {
    if (scheduled) return;
    scheduled = true;
    requestAnimationFrame(() => {
      scheduled = false;
      applyAll();
    });
  }

  const observer = new MutationObserver(() => {
    if (Math.abs(targetSpeed - 1.0) > 0.001) {
      scheduleApplyAll();
    }
  });

  let observing = false;
  function startObserver() {
    if (observing || !document.documentElement) return;
    observer.observe(document.documentElement, { childList: true, subtree: true });
    observing = true;
  }

  function stopObserver() {
    if (!observing) return;
    observer.disconnect();
    observing = false;
  }

  function setSpeed(nextSpeed) {
    if (typeof nextSpeed !== "number" || !Number.isFinite(nextSpeed) || nextSpeed <= 0) return;
    targetSpeed = Math.min(2.0, Math.max(0.25, nextSpeed));
    const videos = [];
    collectVideos(document, videos);
    for (const v of videos) {
      rateRetryCounts.delete(v);
    }
    if (Math.abs(targetSpeed - 1.0) > 0.001) {
      applyAll();
      startObserver();
    } else {
      stopObserver();
      for (const v of videos) {
        applyToVideo(v);
      }
    }
  }

  browser.runtime.onMessage.addListener((msg) => {
    if (msg && msg.type === "setPlaybackSpeed") {
      setSpeed(msg.speed);
    }
  });

  browser.runtime.sendMessage({ type: "getPlaybackSpeed" }).then((resp) => {
    if (resp && typeof resp.speed === "number") {
      setSpeed(resp.speed);
    }
  }).catch(() => {});

  function initForCurrentSpeed() {
    if (Math.abs(targetSpeed - 1.0) > 0.001) {
      applyAll();
      startObserver();
    }
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", initForCurrentSpeed, { once: true });
  } else {
    initForCurrentSpeed();
  }
})();
