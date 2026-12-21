(() => {
  let targetSpeed = 1.0;
  let applying = false;
  const hookedVideos = new WeakSet();
  const rateRetryCounts = new WeakMap();
  const MAX_RATE_RETRIES = 6;
  const protoRateDescriptor =
    typeof HTMLMediaElement !== "undefined"
      ? Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, "playbackRate")
      : null;

  function applyToVideo(video) {
    if (!video || typeof video.playbackRate !== "number") return false;
    if (applying) return false;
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
        if (
          Math.abs(video.playbackRate - targetSpeed) > 0.001 &&
          protoRateDescriptor &&
          typeof protoRateDescriptor.set === "function"
        ) {
          protoRateDescriptor.set.call(video, targetSpeed);
        }
        if (Math.abs(video.currentTime - savedTime) > 1.5 && video.seekable && video.seekable.length > 0) {
          video.currentTime = savedTime;
        }
      }
      return true;
    } catch (_err) {
      // Some site players or DRM pipelines may reject programmatic rate changes.
      return false;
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
    let appliedCount = 0;
    for (const v of videos) {
      hookVideo(v);
      if (applyToVideo(v)) appliedCount++;
    }
    return appliedCount;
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

  function startObserver() {
    if (document.documentElement) {
      observer.observe(document.documentElement, { childList: true, subtree: true });
    }
  }

  function setSpeed(nextSpeed) {
    if (typeof nextSpeed !== "number" || !Number.isFinite(nextSpeed) || nextSpeed <= 0) return 0;
    targetSpeed = Math.min(2.0, Math.max(0.25, nextSpeed));
    const videos = [];
    collectVideos(document, videos);
    for (const v of videos) {
      rateRetryCounts.delete(v);
    }
    return applyAll();
  }

  window.__zenoMediaControlsSetSpeed = setSpeed;

  browser.runtime.onMessage.addListener((msg, _sender, sendResponse) => {
    if (msg && msg.type === "setPlaybackSpeed") {
      const applied = setSpeed(msg.speed);
      sendResponse({ ok: true, applied });
    }
  });

  browser.runtime.sendMessage({ type: "getPlaybackSpeed" }).then((resp) => {
    if (resp && typeof resp.speed === "number") {
      setSpeed(resp.speed);
    }
  }).catch(() => {});

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", () => {
      applyAll();
      startObserver();
    }, { once: true });
  } else {
    applyAll();
    startObserver();
  }
})();
