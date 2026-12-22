(() => {
  if (window.__zenoMediaControlsInitialized) return;
  window.__zenoMediaControlsInitialized = true;

  const MIN_SPEED = 0.25;
  const MAX_SPEED = 4.0;
  const RATE_EPSILON = 0.02;
  const PROGRAMMATIC_GUARD_MS = 220;
  const SETTLE_VERIFY_MS = 320;
  const WATCHDOG_INTERVAL_MS = 500;
  const MAX_RATE_RETRIES = 20;
  const RETRY_COOLDOWN_MS = 1200;
  const OBSERVER_DEBOUNCE_MS = 300;
  const TRANSITION_REAPPLY_DELAYS_MS = [0, 150, 450, 1000, 2000];

  let targetSpeed = 1.0;
  let userLockActive = false;
  let verifyTimer = null;
  let scanTimer = null;
  let watchdogTimer = null;
  let transitionTimers = [];
  let isZenoApplying = false;

  const hookedVideos = new WeakSet();
  const lastProgrammaticSetAt = new WeakMap();
  const rateRetryState = new WeakMap(); // video -> { count, cooldownUntil }
  const videoSpeedMap = new WeakMap(); // video -> desired speed
  const siteRequestedSpeed = new WeakMap(); // video -> last site-written speed
  const pitchFallbackVideos = new WeakSet(); // videos where preservesPitch=false was needed
  const directRejectCounts = new WeakMap(); // video -> consecutive immediate native rejections

  const hasWeakRef = typeof WeakRef === "function";
  const trackedVideoRefs = new Set();
  const trackedShadowRefs = new Set();

  // Xray-backed native descriptors from the isolated content-script world.
  // In Gecko/Firefox these bypass any JS wrapper installed on `video` or page prototypes.
  const xrayRateDesc =
    typeof HTMLMediaElement !== "undefined"
      ? Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, "playbackRate")
      : null;
  const xrayDefaultRateDesc =
    typeof HTMLMediaElement !== "undefined"
      ? Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, "defaultPlaybackRate")
      : null;

  // Fallback page-world native descriptors (populated when wrappedJSObject is available).
  let pageRateGet = null;
  let pageRateSet = null;
  let pageDefaultRateGet = null;
  let pageDefaultRateSet = null;

  function clampSpeed(speed) {
    const num = Number(speed);
    if (!Number.isFinite(num) || num <= 0) return null;
    return Math.min(MAX_SPEED, Math.max(MIN_SPEED, num));
  }

  function isCustomSpeed(speed) {
    return Math.abs(speed - 1.0) > 0.001;
  }

  function addTrackedRef(set, item) {
    if (!item || typeof item !== "object") return;
    if (hasWeakRef) {
      // Avoid unbounded duplicates by checking existing refs only when set grows.
      if (set.size > 64) {
        for (const ref of set) {
          if (!ref.deref()) set.delete(ref);
        }
      }
      for (const ref of set) {
        if (ref.deref() === item) return;
      }
      set.add(new WeakRef(item));
    } else {
      set.add(item);
    }
  }

  function collectTrackedRefs(set, out) {
    for (const entry of set) {
      const item = hasWeakRef ? entry.deref() : entry;
      if (!item) {
        set.delete(entry);
        continue;
      }
      out.push(item);
    }
  }

  function trackVideo(video) {
    if (!video || typeof video !== "object") return;
    addTrackedRef(trackedVideoRefs, video);
  }

  function trackShadowRoot(root) {
    if (!root || typeof root !== "object") return;
    addTrackedRef(trackedShadowRefs, root);
  }

  function isVideoDrmProtected(video) {
    try {
      return Boolean(video && video.mediaKeys);
    } catch (_err) {
      return false;
    }
  }

  function setPreservePitch(video, enabled) {
    try {
      if ("preservesPitch" in video) {
        video.preservesPitch = enabled;
      } else if ("mozPreservesPitch" in video) {
        video.mozPreservesPitch = enabled;
      } else if ("webkitPreservesPitch" in video) {
        video.webkitPreservesPitch = enabled;
      }
    } catch (_err) {}
  }

  function nativeGetRate(video) {
    try {
      if (xrayRateDesc && typeof xrayRateDesc.get === "function") {
        return xrayRateDesc.get.call(video);
      }
    } catch (_err) {}
    try {
      if (pageRateGet) {
        return pageRateGet.call(video);
      }
    } catch (_err) {}
    try {
      return video.playbackRate;
    } catch (_err) {
      return 1.0;
    }
  }

  function nativeSetRate(video, rate) {
    let threw = false;
    try {
      if (xrayDefaultRateDesc && typeof xrayDefaultRateDesc.set === "function") {
        xrayDefaultRateDesc.set.call(video, rate);
      } else if (pageDefaultRateSet) {
        pageDefaultRateSet.call(video, rate);
      }
    } catch (_err) {}

    try {
      if (xrayRateDesc && typeof xrayRateDesc.set === "function") {
        xrayRateDesc.set.call(video, rate);
        return true;
      }
      threw = true;
    } catch (_err) {
      threw = true;
    }

    if (pageRateSet) {
      try {
        pageRateSet.call(video, rate);
        return true;
      } catch (_err) {
        threw = true;
      }
    }

    if (!threw) return false;
    try {
      isZenoApplying = true;
      video.defaultPlaybackRate = rate;
      video.playbackRate = rate;
      return true;
    } catch (_err) {
      return false;
    } finally {
      isZenoApplying = false;
    }
  }

  function isWithinGuardWindow(video) {
    const ts = lastProgrammaticSetAt.get(video) || 0;
    return Date.now() - ts < PROGRAMMATIC_GUARD_MS;
  }

  function isLockActiveFor(video) {
    if (!userLockActive) return false;
    const desired = videoSpeedMap.has(video) ? videoSpeedMap.get(video) : targetSpeed;
    return isCustomSpeed(desired);
  }

  function desiredRateFor(video) {
    return videoSpeedMap.has(video) ? videoSpeedMap.get(video) : targetSpeed;
  }

  function applyToVideo(video, desiredRate) {
    if (!video) return false;
    const rate = clampSpeed(desiredRate !== undefined ? desiredRate : targetSpeed);
    if (rate === null) return false;

    const useNoPitch = pitchFallbackVideos.has(video) && isCustomSpeed(rate);
    setPreservePitch(video, !useNoPitch);
    videoSpeedMap.set(video, rate);

    const beforeRate = nativeGetRate(video);
    if (typeof beforeRate !== "number") return false;
    if (Math.abs(beforeRate - rate) <= RATE_EPSILON) {
      directRejectCounts.delete(video);
      return true;
    }

    isZenoApplying = true;
    try {
      lastProgrammaticSetAt.set(video, Date.now());
      nativeSetRate(video, rate);
      let afterRate = nativeGetRate(video);

      // Last-resort DRM/Android AudioTrack compatibility fallback:
      // if pitch-preserving time-stretch was immediately rejected on this stream,
      // retry once without preservesPitch before reporting unsupported.
      if (
        isCustomSpeed(rate) &&
        Math.abs(afterRate - rate) > 0.05 &&
        !pitchFallbackVideos.has(video)
      ) {
        pitchFallbackVideos.add(video);
        setPreservePitch(video, false);
        nativeSetRate(video, rate);
        afterRate = nativeGetRate(video);
        if (Math.abs(afterRate - rate) > 0.05) {
          // Neither mode stuck; restore natural pitch flag so audio isn't altered unexpectedly.
          pitchFallbackVideos.delete(video);
          setPreservePitch(video, true);
        }
      }

      const ok = Math.abs(afterRate - rate) <= 0.05;
      if (ok) {
        directRejectCounts.delete(video);
      } else if (isCustomSpeed(rate)) {
        directRejectCounts.set(video, (directRejectCounts.get(video) || 0) + 1);
      }
      return ok;
    } catch (_err) {
      if (isCustomSpeed(rate)) {
        directRejectCounts.set(video, (directRejectCounts.get(video) || 0) + 1);
      }
      return false;
    } finally {
      isZenoApplying = false;
    }
  }

  function getClosedOrOpenShadowRoot(el) {
    if (!el) return null;
    try {
      if (el.openOrClosedShadowRoot) return el.openOrClosedShadowRoot;
    } catch (_err) {}
    try {
      if (el.shadowRoot) return el.shadowRoot;
    } catch (_err) {}
    return null;
  }

  function collectVideos(root, out, seen, visitedDocs) {
    if (!root || !root.querySelectorAll) return;
    if (visitedDocs) {
      if (visitedDocs.has(root)) return;
      visitedDocs.add(root);
    }
    try {
      const direct = root.querySelectorAll("video");
      for (const v of direct) {
        if (!seen.has(v)) {
          seen.add(v);
          out.push(v);
          trackVideo(v);
        }
      }
    } catch (_err) {}

    let all;
    try {
      all = root.querySelectorAll("*");
    } catch (_err) {
      return;
    }
    for (const el of all) {
      const sr = getClosedOrOpenShadowRoot(el);
      if (sr) {
        trackShadowRoot(sr);
        collectVideos(sr, out, seen, visitedDocs);
      }
      if (el.tagName === "IFRAME") {
        try {
          if (el.contentDocument) {
            collectVideos(el.contentDocument, out, seen, visitedDocs);
          }
        } catch (_err) {
          // Cross-origin iframe is handled by the content script instance inside that frame.
        }
      }
    }
  }

  function getAllVideos() {
    const videos = [];
    const seen = new Set();
    const visitedDocs = new Set();

    collectVideos(document, videos, seen, visitedDocs);

    const extraShadows = [];
    collectTrackedRefs(trackedShadowRefs, extraShadows);
    for (const sr of extraShadows) {
      collectVideos(sr, videos, seen, visitedDocs);
    }

    const extraVideos = [];
    collectTrackedRefs(trackedVideoRefs, extraVideos);
    for (const v of extraVideos) {
      if (!seen.has(v)) {
        seen.add(v);
        videos.push(v);
      }
    }

    return videos;
  }

  function getFullscreenElement() {
    return document.fullscreenElement || document.webkitFullscreenElement || document.mozFullScreenElement || null;
  }

  function scoreVideo(video) {
    if (!video) return -1;
    let score = 0;
    const fsEl = getFullscreenElement();
    if (fsEl) {
      try {
        if (fsEl === video || (typeof fsEl.contains === "function" && fsEl.contains(video))) {
          score += 10000;
        }
      } catch (_err) {}
    }

    const rect = video.getBoundingClientRect ? video.getBoundingClientRect() : { width: 0, height: 0 };
    const area = Math.max(0, rect.width) * Math.max(0, rect.height);
    const hasSource = Boolean(video.currentSrc || video.src);
    const readyState = Number(video.readyState) || 0;
    const isPlaying = !video.paused && !video.ended;

    if (isPlaying && (readyState > 0 || hasSource)) score += 1000;
    if (isPlaying && readyState >= 2) score += 500;
    if (isVideoDrmProtected(video)) score += 200;
    if (hasSource) score += 100;
    if (readyState > 0) score += 50;
    if (video.isConnected) score += 25;
    if (area > 0) score += Math.min(400, Math.round(area / 2000));
    return score;
  }

  function pickPrimaryVideo(videos) {
    if (!videos || videos.length === 0) return null;
    let best = videos[0];
    let bestScore = scoreVideo(best);
    for (let i = 1; i < videos.length; i++) {
      const s = scoreVideo(videos[i]);
      if (s > bestScore) {
        bestScore = s;
        best = videos[i];
      }
    }
    return best;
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

    const score = scoreVideo(primary);
    const actualSpeed = nativeGetRate(primary);
    const isDrm = isVideoDrmProtected(primary);
    const matched = Math.abs(actualSpeed - requestedSpeed) <= 0.05;
    let applied = 0;
    for (const v of videos) {
      if (Math.abs(nativeGetRate(v) - requestedSpeed) <= 0.05) {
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
      score,
      isFullscreen: score >= 10000,
      reason,
    });
  }

  function resetRetryState(video) {
    rateRetryState.delete(video);
  }

  function scheduleEnforcementRetry(video, desired) {
    const now = Date.now();
    const state = rateRetryState.get(video) || { count: 0, cooldownUntil: 0 };
    if (now < state.cooldownUntil) return false;

    if (state.count < MAX_RATE_RETRIES) {
      state.count += 1;
      rateRetryState.set(video, state);
      const delay = state.count <= 2 ? 0 : Math.min(200, state.count * 25);
      setTimeout(() => {
        if (isLockActiveFor(video)) {
          applyToVideo(video, desired);
        }
      }, delay);
      return true;
    }

    // Enter a brief cooldown instead of permanently giving up, so late player resets
    // (after pre-roll ads, buffering, or fullscreen transitions) are still recovered.
    state.count = 0;
    state.cooldownUntil = now + RETRY_COOLDOWN_MS;
    rateRetryState.set(video, state);
    return false;
  }

  function hookVideo(video) {
    if (!video || typeof video.addEventListener !== "function") return;
    trackVideo(video);
    if (hookedVideos.has(video)) return;
    hookedVideos.add(video);

    const enforceAndReset = () => {
      resetRetryState(video);
      directRejectCounts.delete(video);
      if (userLockActive && isCustomSpeed(targetSpeed)) {
        videoSpeedMap.set(video, targetSpeed);
        applyToVideo(video, targetSpeed);
      } else {
        setPreservePitch(video, !pitchFallbackVideos.has(video));
      }
    };

    const enforce = () => {
      if (!isLockActiveFor(video)) {
        setPreservePitch(video, !pitchFallbackVideos.has(video));
        return;
      }
      applyToVideo(video, desiredRateFor(video));
    };

    let lastTimeUpdateCheck = 0;
    const onTimeUpdate = () => {
      if (!isLockActiveFor(video)) return;
      const now = Date.now();
      if (now - lastTimeUpdateCheck < 400) return;
      lastTimeUpdateCheck = now;
      const desired = desiredRateFor(video);
      if (Math.abs(nativeGetRate(video) - desired) > RATE_EPSILON) {
        applyToVideo(video, desired);
      }
    };

    video.addEventListener("loadedmetadata", enforceAndReset, { passive: true });
    video.addEventListener("loadeddata", enforceAndReset, { passive: true });
    video.addEventListener("canplay", enforceAndReset, { passive: true });
    video.addEventListener("canplaythrough", enforce, { passive: true });
    video.addEventListener("durationchange", enforce, { passive: true });
    video.addEventListener("seeking", enforce, { passive: true });
    video.addEventListener("seeked", enforceAndReset, { passive: true });
    video.addEventListener("waiting", enforce, { passive: true });
    video.addEventListener("emptied", () => {
      resetRetryState(video);
      directRejectCounts.delete(video);
      pitchFallbackVideos.delete(video);
      if (userLockActive && isCustomSpeed(targetSpeed)) {
        videoSpeedMap.set(video, targetSpeed);
      }
    }, { passive: true });
    video.addEventListener("play", enforceAndReset, { passive: true });
    video.addEventListener("playing", enforceAndReset, { passive: true });
    video.addEventListener("timeupdate", onTimeUpdate, { passive: true });
    video.addEventListener("enterpictureinpicture", enforceAndReset, { passive: true });
    video.addEventListener("leavepictureinpicture", enforceAndReset, { passive: true });

    video.addEventListener("ratechange", () => {
      if (isZenoApplying || isWithinGuardWindow(video)) return;

      const actual = nativeGetRate(video);
      if (isLockActiveFor(video)) {
        const desired = desiredRateFor(video);
        if (Math.abs(actual - desired) > RATE_EPSILON) {
          const retried = scheduleEnforcementRetry(video, desired);
          const hardRejected = (directRejectCounts.get(video) || 0) >= 3;
          if ((!retried || hardRejected) && !video.paused && video.readyState >= 2) {
            const videos = getAllVideos();
            if (pickPrimaryVideo(videos) === video) {
              const isDrm = isVideoDrmProtected(video);
              sendStatus({
                requestedSpeed: desired,
                actualSpeed: actual,
                applied: 0,
                totalVideos: videos.length,
                supported: false,
                isDrm,
                userInitiated: false,
                score: scoreVideo(video),
                isFullscreen: scoreVideo(video) >= 10000,
                reason: isDrm ? "drm_rejected" : "rate_rejected",
              });
            }
          }
          return;
        }
        resetRetryState(video);
        return;
      }

      // When no Zeno lock is active, mirror site-player speed changes honestly.
      const videos = getAllVideos();
      if (pickPrimaryVideo(videos) === video) {
        videoSpeedMap.set(video, actual);
        sendStatus({
          requestedSpeed: actual,
          actualSpeed: actual,
          applied: 1,
          totalVideos: videos.length,
          supported: true,
          isDrm: isVideoDrmProtected(video),
          userInitiated: false,
          score: scoreVideo(video),
          isFullscreen: scoreVideo(video) >= 10000,
          reason: "",
        });
      }
    }, { passive: true });

    if (userLockActive && isCustomSpeed(targetSpeed)) {
      applyToVideo(video, targetSpeed);
    } else {
      setPreservePitch(video, !pitchFallbackVideos.has(video));
    }
  }

  function applyAll(overrideSpeed) {
    const rate = overrideSpeed !== undefined ? clampSpeed(overrideSpeed) : targetSpeed;
    if (rate === null) return { applied: 0, totalVideos: 0, actualSpeed: 1.0, isDrm: false, score: -1 };

    const videos = getAllVideos();
    let applied = 0;
    let isDrm = false;

    for (const v of videos) {
      hookVideo(v);
      if (isVideoDrmProtected(v)) isDrm = true;
      if (applyToVideo(v, rate)) applied++;
    }

    const primary = pickPrimaryVideo(videos);
    const actualSpeed = primary ? nativeGetRate(primary) : rate;
    const score = primary ? scoreVideo(primary) : -1;
    return { applied, totalVideos: videos.length, actualSpeed, isDrm, score };
  }

  function ensureWatchdog() {
    if (userLockActive && isCustomSpeed(targetSpeed)) {
      if (watchdogTimer !== null) return;
      watchdogTimer = setInterval(() => {
        if (!userLockActive || !isCustomSpeed(targetSpeed)) {
          clearInterval(watchdogTimer);
          watchdogTimer = null;
          return;
        }
        const videos = getAllVideos();
        for (const v of videos) {
          hookVideo(v);
          if (!v.paused && !v.ended) {
            const desired = desiredRateFor(v);
            if (isCustomSpeed(desired) && Math.abs(nativeGetRate(v) - desired) > RATE_EPSILON) {
              if ((directRejectCounts.get(v) || 0) < 4) {
                applyToVideo(v, desired);
              }
            }
          }
        }
      }, WATCHDOG_INTERVAL_MS);
    } else if (watchdogTimer !== null) {
      clearInterval(watchdogTimer);
      watchdogTimer = null;
    }
  }

  // CSP-safe page-world prototype interceptor using Gecko's wrappedJSObject + exportFunction.
  // Prevents ZEE5 / Shaka / dash.js / video.js scripts from resetting playbackRate back to 1.0
  // and captures dynamically created <video> elements and closed ShadowRoots before DOM insertion.
  function installPageWorldInterceptor() {
    if (typeof exportFunction !== "function") return;
    const pageWin = window.wrappedJSObject;
    if (!pageWin || pageWin.__zenoMediaPageHookInstalled) return;

    try {
      pageWin.__zenoMediaPageHookInstalled = true;
    } catch (_err) {
      return;
    }

    const hookRateProperty = (propName, saveRefs, isDefaultRate) => {
      try {
        const mediaProto = pageWin.HTMLMediaElement && pageWin.HTMLMediaElement.prototype;
        if (!mediaProto) return;
        const origDesc = pageWin.Object.getOwnPropertyDescriptor(mediaProto, propName);
        if (!origDesc || typeof origDesc.get !== "function" || typeof origDesc.set !== "function") return;

        saveRefs(origDesc.get, origDesc.set);

        const wrappedGet = exportFunction(function () {
          try {
            return origDesc.get.call(this);
          } catch (_err) {
            return 1.0;
          }
        }, pageWin);

        const wrappedSet = exportFunction(function (value) {
          const numeric = Number(value);
          if (!isZenoApplying && Number.isFinite(numeric) && numeric > 0) {
            trackVideo(this);
            siteRequestedSpeed.set(this, numeric);
            if (userLockActive && isCustomSpeed(targetSpeed)) {
              const locked = clampSpeed(desiredRateFor(this)) || targetSpeed;
              if (isCustomSpeed(locked) && Math.abs(numeric - locked) > RATE_EPSILON) {
                // Keep Zeno's locked rate enforced instead of letting the site player reset it.
                if (!isDefaultRate) {
                  try {
                    const currentActual = origDesc.get.call(this);
                    if (Math.abs(currentActual - locked) > RATE_EPSILON) {
                      origDesc.set.call(this, locked);
                    }
                  } catch (_err) {}
                } else {
                  try {
                    origDesc.set.call(this, locked);
                  } catch (_err) {}
                }
                return;
              }
            }
          }
          try {
            origDesc.set.call(this, value);
          } catch (_err) {}
        }, pageWin);

        const newDesc = new pageWin.Object();
        newDesc.configurable = true;
        newDesc.enumerable = origDesc.enumerable !== false;
        newDesc.get = wrappedGet;
        newDesc.set = wrappedSet;
        pageWin.Object.defineProperty(mediaProto, propName, newDesc);
      } catch (_err) {}
    };

    hookRateProperty(
      "playbackRate",
      (g, s) => {
        pageRateGet = g;
        pageRateSet = s;
      },
      false,
    );
    hookRateProperty(
      "defaultPlaybackRate",
      (g, s) => {
        pageDefaultRateGet = g;
        pageDefaultRateSet = s;
      },
      true,
    );

    // Hook HTMLMediaElement.prototype.play to catch players right as playback begins.
    try {
      const mediaProto = pageWin.HTMLMediaElement && pageWin.HTMLMediaElement.prototype;
      const origPlay = mediaProto && mediaProto.play;
      if (typeof origPlay === "function") {
        mediaProto.play = exportFunction(function () {
          try {
            if (this && String(this.tagName).toUpperCase() === "VIDEO") {
              hookVideo(this);
              if (userLockActive && isCustomSpeed(targetSpeed)) {
                applyToVideo(this, desiredRateFor(this));
              }
            }
          } catch (_err) {}
          const result = origPlay.apply(this, arguments);
          try {
            if (result && typeof result.then === "function") {
              result.then(
                exportFunction(() => {
                  if (userLockActive && isCustomSpeed(targetSpeed)) {
                    applyToVideo(this, desiredRateFor(this));
                  }
                }, pageWin),
                exportFunction(() => {}, pageWin),
              );
            }
          } catch (_err) {}
          return result;
        }, pageWin);
      }
    } catch (_err) {}

    // Capture dynamically created <video> elements (even detached ones used by OTT players).
    try {
      const docProto = pageWin.Document && pageWin.Document.prototype;
      const origCreateElement = docProto && docProto.createElement;
      if (typeof origCreateElement === "function") {
        docProto.createElement = exportFunction(function (tagName) {
          const el = origCreateElement.apply(this, arguments);
          try {
            if (el && typeof tagName === "string" && tagName.toLowerCase() === "video") {
              hookVideo(el);
            }
          } catch (_err) {}
          return el;
        }, pageWin);
      }
    } catch (_err) {}

    // Capture closed ShadowRoots so custom player web components cannot hide <video> elements.
    try {
      const elProto = pageWin.Element && pageWin.Element.prototype;
      const origAttachShadow = elProto && elProto.attachShadow;
      if (typeof origAttachShadow === "function") {
        elProto.attachShadow = exportFunction(function () {
          const shadow = origAttachShadow.apply(this, arguments);
          try {
            if (shadow) {
              trackShadowRoot(shadow);
              scheduleApplyAll();
            }
          } catch (_err) {}
          return shadow;
        }, pageWin);
      }
    } catch (_err) {}
  }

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

  function onMediaEventCapture(event) {
    const target = event && event.target;
    if (target && target.tagName === "VIDEO") {
      hookVideo(target);
      if (userLockActive && isCustomSpeed(targetSpeed)) {
        applyToVideo(target, desiredRateFor(target));
      }
    }
  }

  function clearTransitionTimers() {
    for (const id of transitionTimers) {
      clearTimeout(id);
    }
    transitionTimers = [];
  }

  function reapplyAfterTransition() {
    if (!userLockActive || !isCustomSpeed(targetSpeed)) return;
    clearTransitionTimers();
    for (const delay of TRANSITION_REAPPLY_DELAYS_MS) {
      const id = setTimeout(() => {
        if (!userLockActive || !isCustomSpeed(targetSpeed)) return;
        const videos = getAllVideos();
        for (const v of videos) {
          resetRetryState(v);
          directRejectCounts.delete(v);
          videoSpeedMap.set(v, targetSpeed);
          hookVideo(v);
          applyToVideo(v, targetSpeed);
        }
      }, delay);
      transitionTimers.push(id);
    }
    ensureWatchdog();
  }

  document.addEventListener("loadedmetadata", onMediaEventCapture, true);
  document.addEventListener("loadeddata", onMediaEventCapture, true);
  document.addEventListener("canplay", onMediaEventCapture, true);
  document.addEventListener("play", onMediaEventCapture, true);
  document.addEventListener("playing", onMediaEventCapture, true);
  document.addEventListener("fullscreenchange", reapplyAfterTransition, true);
  document.addEventListener("webkitfullscreenchange", reapplyAfterTransition, true);
  document.addEventListener("mozfullscreenchange", reapplyAfterTransition, true);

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

  let observerActive = false;
  function startObserver() {
    if (observerActive || !document.documentElement) return;
    observer.observe(document.documentElement, { childList: true, subtree: true });
    observerActive = true;
  }

  function stopObserver() {
    if (!observerActive) return;
    observer.disconnect();
    observerActive = false;
  }

  function setSpeed(nextSpeed, userInitiated) {
    const clamped = clampSpeed(nextSpeed);
    if (clamped === null) {
      return {
        ok: false,
        applied: 0,
        totalVideos: 0,
        actualSpeed: targetSpeed,
        requestedSpeed: targetSpeed,
        supported: false,
        isDrm: false,
        score: -1,
      };
    }

    targetSpeed = clamped;
    userLockActive = isCustomSpeed(targetSpeed);

    // Lazily install the page-world prototype interceptor and DOM observer only when
    // a custom playback speed is active, avoiding unnecessary tampering with page
    // prototypes (e.g. Document.prototype.createElement / attachShadow) at 1.0x.
    if (userLockActive) {
      installPageWorldInterceptor();
      startObserver();
    } else {
      stopObserver();
    }

    const videos = getAllVideos();
    for (const v of videos) {
      resetRetryState(v);
      directRejectCounts.delete(v);
      if (!userLockActive) {
        pitchFallbackVideos.delete(v);
        setPreservePitch(v, true);
      }
      videoSpeedMap.set(v, targetSpeed);
    }

    const result = applyAll(targetSpeed);
    ensureWatchdog();

    // If entering a custom speed (e.g. from fullscreen overlay on ZEE5), follow up
    // across short delays to defeat async resets during ad/DRM/player transitions.
    if (userLockActive) {
      clearTransitionTimers();
      for (const delay of [150, 450, 1000]) {
        const id = setTimeout(() => {
          if (!userLockActive || !isCustomSpeed(targetSpeed)) return;
          applyAll(targetSpeed);
        }, delay);
        transitionTimers.push(id);
      }
    } else {
      clearTransitionTimers();
    }

    if (verifyTimer) {
      clearTimeout(verifyTimer);
      verifyTimer = null;
    }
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
      score: result.score,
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
        userLockActive = isCustomSpeed(targetSpeed);
        if (userLockActive) {
          setSpeed(targetSpeed, false);
        }
      }
    }
  }).catch(() => {});

  function initForCurrentSpeed() {
    if (userLockActive && isCustomSpeed(targetSpeed)) {
      installPageWorldInterceptor();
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
