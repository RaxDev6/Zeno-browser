(() => {
  if (window.__zenoMediaControlsInitialized) return;
  window.__zenoMediaControlsInitialized = true;

  const MIN_SPEED = 0.25;
  const MAX_SPEED = 4.0;
  const RATE_EPSILON = 0.02;
  const PROGRAMMATIC_GUARD_MS = 250;
  const SETTLE_VERIFY_MS = 220;
  const MAX_RATE_RETRIES = 4;

  let targetSpeed = 1.0;
  let verifyTimer = null;

  const hookedVideos = new WeakSet();
  const lastProgrammaticSetAt = new WeakMap();
  const rateRetryCounts = new WeakMap();
  const videoSpeedMap = new WeakMap();

  const protoRateDescriptor =
    typeof HTMLMediaElement !== "undefined"
      ? Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, "playbackRate")
      : null;

  function clampSpeed(speed) {
    const num = Number(speed);
    if (!Number.isFinite(num) || num <= 0) return null;
    return Math.min(MAX_SPEED, Math.max(MIN_SPEED, num));
  }

  function isVideoDrmProtected(video) {
    try {
      return Boolean(video && video.mediaKeys);
    } catch (_err) {
      return false;
    }
  }

  function enablePreservePitch(video) {
    try {
      if ("preservesPitch" in video) {
        video.preservesPitch = true;
      } else if ("mozPreservesPitch" in video) {
        video.mozPreservesPitch = true;
      } else if ("webkitPreservesPitch" in video) {
        video.webkitPreservesPitch = true;
      }
    } catch (_err) {}
  }

  function isWithinGuardWindow(video) {
    const ts = lastProgrammaticSetAt.get(video) || 0;
    return Date.now() - ts < PROGRAMMATIC_GUARD_MS;
  }

  function applyToVideo(video, desiredRate) {
    if (!video || typeof video.playbackRate !== "number") return false;
    const rate = clampSpeed(desiredRate !== undefined ? desiredRate : targetSpeed);
    if (rate === null) return false;

    enablePreservePitch(video);
    videoSpeedMap.set(video, rate);

    if (Math.abs(video.playbackRate - rate) <= RATE_EPSILON) {
      return true;
    }

    try {
      lastProgrammaticSetAt.set(video, Date.now());
      try {
        video.defaultPlaybackRate = rate;
      } catch (_err) {}
      video.playbackRate = rate;

      if (
        Math.abs(video.playbackRate - rate) > RATE_EPSILON &&
        protoRateDescriptor &&
        typeof protoRateDescriptor.set === "function"
      ) {
        protoRateDescriptor.set.call(video, rate);
      }

      return Math.abs(video.playbackRate - rate) <= 0.05;
    } catch (_err) {
      // Respect DRM / site player restrictions instead of throwing.
      return false;
    }
  }

  function collectVideos(root, out, seen) {
    if (!root || !root.querySelectorAll) return;
    const direct = root.querySelectorAll("video");
    for (const v of direct) {
      if (!seen.has(v)) {
        seen.add(v);
        out.push(v);
      }
    }
    const all = root.querySelectorAll("*");
    for (const el of all) {
      if (el.shadowRoot) {
        collectVideos(el.shadowRoot, out, seen);
      }
    }
  }

  function getAllVideos() {
    const videos = [];
    collectVideos(document, videos, new Set());
    return videos;
  }

  function pickPrimaryVideo(videos) {
    if (!videos || videos.length === 0) return null;
    // Prefer fullscreen element's video if present.
    const fsEl = document.fullscreenElement || document.webkitFullscreenElement;
    if (fsEl) {
      if (fsEl.tagName === "VIDEO") return fsEl;
      const fsVideo = fsEl.querySelector && fsEl.querySelector("video");
      if (fsVideo) return fsVideo;
    }
    // Prefer actively playing video with largest visible area.
    let bestPlaying = null;
    let bestPlayingArea = -1;
    let bestAny = null;
    let bestAnyArea = -1;

    for (const v of videos) {
      const rect = v.getBoundingClientRect ? v.getBoundingClientRect() : { width: 0, height: 0 };
      const area = Math.max(0, rect.width) * Math.max(0, rect.height);
      const ready = v.readyState > 0 || Boolean(v.currentSrc) || Boolean(v.src);
      if (!v.paused && !v.ended && ready) {
        if (area > bestPlayingArea) {
          bestPlayingArea = area;
          bestPlaying = v;
        }
      }
      if (ready && area > bestAnyArea) {
        bestAnyArea = area;
        bestAny = v;
      }
    }
    return bestPlaying || bestAny || videos[0];
  }

  function sendStatus(payload) {
    try {
      browser.runtime.sendMessage(Object.assign({ type: "playbackStatus" }, payload)).catch(() => {});
    } catch (_err) {}
  }

  function reportCurrentStatus(requestedSpeed, userInitiated) {
    const videos = getAllVideos();
    if (videos.length === 0) return;

    const primary = pickPrimaryVideo(videos);
    if (!primary) return;

    const actualSpeed = typeof primary.playbackRate === "number" ? primary.playbackRate : 1.0;
    const isDrm = isVideoDrmProtected(primary);
    const matched = Math.abs(actualSpeed - requestedSpeed) <= 0.05;
    let applied = 0;
    for (const v of videos) {
      if (Math.abs((v.playbackRate || 1.0) - requestedSpeed) <= 0.05) {
        applied++;
      }
    }

    let reason = "";
    if (!matched) {
      if (isDrm) {
        reason = "drm_rejected";
      } else if (primary.error) {
        reason = "media_error";
      } else {
        reason = "rate_rejected";
      }
    }

    sendStatus({
      requestedSpeed,
      actualSpeed,
      applied,
      totalVideos: videos.length,
      supported: matched,
      isDrm,
      userInitiated: Boolean(userInitiated),
      reason,
    });
  }

  function hookVideo(video) {
    if (!video || hookedVideos.has(video)) return;
    hookedVideos.add(video);

    const enforce = () => {
      const desired = videoSpeedMap.has(video) ? videoSpeedMap.get(video) : targetSpeed;
      if (Math.abs(desired - 1.0) > 0.001) {
        applyToVideo(video, desired);
      } else {
        enablePreservePitch(video);
      }
    };

    video.addEventListener("loadedmetadata", enforce, { passive: true });
    video.addEventListener("play", enforce, { passive: true });
    video.addEventListener("playing", enforce, { passive: true });

    video.addEventListener("ratechange", () => {
      if (isWithinGuardWindow(video)) return;

      const actual = typeof video.playbackRate === "number" ? video.playbackRate : 1.0;
      const desired = videoSpeedMap.has(video) ? videoSpeedMap.get(video) : targetSpeed;

      if (Math.abs(desired - 1.0) > 0.001 && Math.abs(actual - desired) > RATE_EPSILON) {
        const retries = rateRetryCounts.get(video) || 0;
        if (retries < MAX_RATE_RETRIES) {
          rateRetryCounts.set(video, retries + 1);
          setTimeout(() => {
            applyToVideo(video, desired);
          }, 0);
        } else {
          // Player or DRM pipeline repeatedly rejected/reverted our target rate; sync UI with reality.
          videoSpeedMap.set(video, actual);
          const videos = getAllVideos();
          if (pickPrimaryVideo(videos) === video) {
            sendStatus({
              requestedSpeed: desired,
              actualSpeed: actual,
              applied: 0,
              totalVideos: videos.length,
              supported: false,
              isDrm: isVideoDrmProtected(video),
              userInitiated: false,
              reason: isVideoDrmProtected(video) ? "drm_rejected" : "rate_rejected",
            });
          }
        }
      } else {
        rateRetryCounts.delete(video);
        // Sync UI when user changes speed via the website's own controls.
        const videos = getAllVideos();
        if (pickPrimaryVideo(videos) === video) {
          videoSpeedMap.set(video, actual);
          targetSpeed = actual;
          sendStatus({
            requestedSpeed: actual,
            actualSpeed: actual,
            applied: 1,
            totalVideos: videos.length,
            supported: true,
            isDrm: isVideoDrmProtected(video),
            userInitiated: false,
            reason: "",
          });
        }
      }
    }, { passive: true });

    // Apply immediately if a non-default speed is already active.
    if (Math.abs(targetSpeed - 1.0) > 0.001) {
      applyToVideo(video, targetSpeed);
    } else {
      enablePreservePitch(video);
    }
  }

  function applyAll(overrideSpeed) {
    const rate = overrideSpeed !== undefined ? clampSpeed(overrideSpeed) : targetSpeed;
    if (rate === null) return { applied: 0, totalVideos: 0, actualSpeed: 1.0, isDrm: false };

    const videos = getAllVideos();
    let applied = 0;
    let isDrm = false;

    for (const v of videos) {
      hookVideo(v);
      if (isVideoDrmProtected(v)) isDrm = true;
      if (applyToVideo(v, rate)) applied++;
    }

    const primary = pickPrimaryVideo(videos);
    const actualSpeed = primary && typeof primary.playbackRate === "number" ? primary.playbackRate : rate;
    return { applied, totalVideos: videos.length, actualSpeed, isDrm };
  }

  const OBSERVER_DEBOUNCE_MS = 350;
  let scanTimer = null;
  function scheduleApplyAll() {
    if (scanTimer !== null) return;
    scanTimer = setTimeout(() => {
      scanTimer = null;
      const videos = getAllVideos();
      for (const v of videos) {
        hookVideo(v);
      }
    }, OBSERVER_DEBOUNCE_MS);
  }

  // Capture-phase listeners detect dynamically loaded videos immediately before MutationObserver runs.
  function onMediaEventCapture(event) {
    const target = event && event.target;
    if (target && target.tagName === "VIDEO") {
      hookVideo(target);
    }
  }

  document.addEventListener("loadedmetadata", onMediaEventCapture, true);
  document.addEventListener("play", onMediaEventCapture, true);
  document.addEventListener("playing", onMediaEventCapture, true);

  const observer = new MutationObserver((mutations) => {
    for (let i = 0; i < mutations.length; i++) {
      const added = mutations[i].addedNodes;
      if (!added || added.length === 0) continue;
      for (let j = 0; j < added.length; j++) {
        if (added[j].nodeType === 1) {
          scheduleApplyAll();
          return;
        }
      }
    }
  });

  function startObserver() {
    if (document.documentElement) {
      observer.observe(document.documentElement, { childList: true, subtree: true });
    }
  }

  function setSpeed(nextSpeed, userInitiated) {
    const clamped = clampSpeed(nextSpeed);
    if (clamped === null) {
      return { ok: false, applied: 0, totalVideos: 0, actualSpeed: targetSpeed, supported: false, isDrm: false };
    }
    targetSpeed = clamped;
    const videos = getAllVideos();
    for (const v of videos) {
      rateRetryCounts.delete(v);
      videoSpeedMap.set(v, targetSpeed);
    }

    const result = applyAll(targetSpeed);

    if (verifyTimer) {
      clearTimeout(verifyTimer);
      verifyTimer = null;
    }
    // Verify after a short settle delay to catch async resets by site players or DRM pipelines.
    if (result.totalVideos > 0) {
      verifyTimer = setTimeout(() => {
        verifyTimer = null;
        reportCurrentStatus(targetSpeed, Boolean(userInitiated));
      }, SETTLE_VERIFY_MS);
    }

    return {
      ok: true,
      applied: result.applied,
      totalVideos: result.totalVideos,
      actualSpeed: result.actualSpeed,
      requestedSpeed: targetSpeed,
      supported: result.totalVideos === 0 || result.applied > 0,
      isDrm: result.isDrm,
    };
  }

  window.__zenoMediaControlsSetSpeed = setSpeed;

  browser.runtime.onMessage.addListener((msg, _sender, sendResponse) => {
    if (msg && msg.type === "setPlaybackSpeed") {
      const result = setSpeed(msg.speed, Boolean(msg.userInitiated));
      sendResponse(result);
    }
  });

  browser.runtime.sendMessage({ type: "getPlaybackSpeed" }).then((resp) => {
    if (resp && typeof resp.speed === "number") {
      const clamped = clampSpeed(resp.speed);
      if (clamped !== null) {
        targetSpeed = clamped;
        if (Math.abs(targetSpeed - 1.0) > 0.001) {
          setSpeed(targetSpeed, false);
        } else {
          applyAll(1.0);
        }
      }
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
