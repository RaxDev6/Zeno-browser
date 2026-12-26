(() => {
  if (window.__zenoMediaControlsInitialized) return;
  window.__zenoMediaControlsInitialized = true;

  const MIN_SPEED = 0.25;
  const MAX_SPEED = 4.0;
  const RATE_EPSILON = 0.02;
  const PROGRAMMATIC_GUARD_MS = 220;
  const SETTLE_VERIFY_MS = 280;
  const MAX_RATE_RETRIES = 12;
  const RETRY_COOLDOWN_MS = 1200;
  const OBSERVER_DEBOUNCE_MS = 200;
  const TRANSITION_REAPPLY_DELAYS_MS = [0, 180, 500, 1200];

  let targetSpeed = 1.0;
  let userLockActive = false;
  let verifyTimer = null;
  let scanTimer = null;
  let transitionTimers = [];
  let isZenoApplying = false;

  const hookedMedia = new WeakSet();
  const lastProgrammaticSetAt = new WeakMap();
  const rateRetryState = new WeakMap();
  const mediaSpeedMap = new WeakMap();
  const pitchFallbackMedia = new WeakSet();
  const directRejectCounts = new WeakMap();

  const hasWeakRef = typeof WeakRef === "function";
  const trackedMediaRefs = new Set();
  const trackedShadowRefs = new Set();
  const pendingRoots = new Set();

  // Xray-backed native descriptors from the isolated content-script world.
  // Bypass any JS wrapper installed by page scripts on HTMLMediaElement.
  const xrayRateDesc =
    typeof HTMLMediaElement !== "undefined"
      ? Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, "playbackRate")
      : null;
  const xrayDefaultRateDesc =
    typeof HTMLMediaElement !== "undefined"
      ? Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, "defaultPlaybackRate")
      : null;

  let pageRateGet = null;
  let pageRateSet = null;
  let pageDefaultRateSet = null;
  let pageHookInstalled = false;

  function clampSpeed(speed) {
    const num = Number(speed);
    if (!Number.isFinite(num) || num <= 0) return null;
    return Math.min(MAX_SPEED, Math.max(MIN_SPEED, num));
  }

  function isCustomSpeed(speed) {
    return Math.abs(speed - 1.0) > 0.001;
  }

  function isMediaElement(el) {
    if (!el || typeof el !== "object") return false;
    const tag = el.tagName;
    return tag === "VIDEO" || tag === "AUDIO" || tag === "video" || tag === "audio";
  }

  function addTrackedRef(set, item) {
    if (!item || typeof item !== "object") return;
    if (hasWeakRef) {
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

  function trackMedia(el) {
    if (el && typeof el === "object") {
      addTrackedRef(trackedMediaRefs, el);
    }
  }

  function trackShadowRoot(root) {
    if (root && typeof root === "object") {
      addTrackedRef(trackedShadowRefs, root);
    }
  }

  function isMediaDrmProtected(el) {
    try {
      return Boolean(el && el.mediaKeys);
    } catch (_err) {
      return false;
    }
  }

  function setPreservePitch(el, enabled) {
    try {
      if ("preservesPitch" in el) {
        el.preservesPitch = enabled;
      } else if ("mozPreservesPitch" in el) {
        el.mozPreservesPitch = enabled;
      } else if ("webkitPreservesPitch" in el) {
        el.webkitPreservesPitch = enabled;
      }
    } catch (_err) {}
  }

  function nativeGetRate(el) {
    try {
      if (xrayRateDesc && typeof xrayRateDesc.get === "function") {
        return xrayRateDesc.get.call(el);
      }
    } catch (_err) {}
    try {
      if (pageRateGet) {
        return pageRateGet.call(el);
      }
    } catch (_err) {}
    try {
      return el.playbackRate;
    } catch (_err) {
      return 1.0;
    }
  }

  function nativeSetRate(el, rate) {
    try {
      if (xrayDefaultRateDesc && typeof xrayDefaultRateDesc.set === "function") {
        xrayDefaultRateDesc.set.call(el, rate);
      } else if (pageDefaultRateSet) {
        pageDefaultRateSet.call(el, rate);
      }
    } catch (_err) {}

    try {
      if (xrayRateDesc && typeof xrayRateDesc.set === "function") {
        xrayRateDesc.set.call(el, rate);
        return true;
      }
    } catch (_err) {}

    if (pageRateSet) {
      try {
        pageRateSet.call(el, rate);
        return true;
      } catch (_err) {}
    }

    try {
      el.defaultPlaybackRate = rate;
      el.playbackRate = rate;
      return true;
    } catch (_err) {
      return false;
    }
  }

  function isWithinGuardWindow(el) {
    const ts = lastProgrammaticSetAt.get(el) || 0;
    return Date.now() - ts < PROGRAMMATIC_GUARD_MS;
  }

  function isLockActiveFor(el) {
    if (!userLockActive) return false;
    const desired = mediaSpeedMap.has(el) ? mediaSpeedMap.get(el) : targetSpeed;
    return isCustomSpeed(desired);
  }

  function desiredRateFor(el) {
    return mediaSpeedMap.has(el) ? mediaSpeedMap.get(el) : targetSpeed;
  }

  function applyToMedia(el, desiredRate) {
    if (!el) return false;
    const rate = clampSpeed(desiredRate !== undefined ? desiredRate : targetSpeed);
    if (rate === null) return false;

    const useNoPitch = pitchFallbackMedia.has(el) && isCustomSpeed(rate);
    setPreservePitch(el, !useNoPitch);
    mediaSpeedMap.set(el, rate);

    const beforeRate = nativeGetRate(el);
    if (typeof beforeRate !== "number") return false;
    if (Math.abs(beforeRate - rate) <= RATE_EPSILON) {
      directRejectCounts.delete(el);
      return true;
    }

    isZenoApplying = true;
    try {
      lastProgrammaticSetAt.set(el, Date.now());
      nativeSetRate(el, rate);
      let afterRate = nativeGetRate(el);

      if (
        isCustomSpeed(rate) &&
        Math.abs(afterRate - rate) > 0.05 &&
        !pitchFallbackMedia.has(el)
      ) {
        pitchFallbackMedia.add(el);
        setPreservePitch(el, false);
        nativeSetRate(el, rate);
        afterRate = nativeGetRate(el);
        if (Math.abs(afterRate - rate) > 0.05) {
          pitchFallbackMedia.delete(el);
          setPreservePitch(el, true);
        }
      }

      const ok = Math.abs(afterRate - rate) <= 0.05;
      if (ok) {
        directRejectCounts.delete(el);
      } else if (isCustomSpeed(rate)) {
        directRejectCounts.set(el, (directRejectCounts.get(el) || 0) + 1);
      }
      return ok;
    } catch (_err) {
      if (isCustomSpeed(rate)) {
        directRejectCounts.set(el, (directRejectCounts.get(el) || 0) + 1);
      }
      return false;
    } finally {
      isZenoApplying = false;
    }
  }

  function getShadowRoot(el) {
    if (!el) return null;
    try {
      if (el.openOrClosedShadowRoot) return el.openOrClosedShadowRoot;
    } catch (_err) {}
    try {
      if (el.shadowRoot) return el.shadowRoot;
    } catch (_err) {}
    return null;
  }

  function collectMediaInRoot(root, out, seen, visitedRoots, walkAll) {
    if (!root || !root.querySelectorAll) return;
    if (visitedRoots.has(root)) return;
    visitedRoots.add(root);

    if (isMediaElement(root) && !seen.has(root)) {
      seen.add(root);
      out.push(root);
      trackMedia(root);
    }

    try {
      const direct = root.querySelectorAll("video, audio");
      for (const m of direct) {
        if (!seen.has(m)) {
          seen.add(m);
          out.push(m);
          trackMedia(m);
        }
      }
    } catch (_err) {}

    if (!walkAll) return;

    let all;
    try {
      all = root.querySelectorAll("*");
    } catch (_err) {
      return;
    }
    for (const el of all) {
      const sr = getShadowRoot(el);
      if (sr) {
        trackShadowRoot(sr);
        collectMediaInRoot(sr, out, seen, visitedRoots, true);
      }
      if (el.tagName === "IFRAME") {
        try {
          if (el.contentDocument) {
            collectMediaInRoot(el.contentDocument, out, seen, visitedRoots, true);
          }
        } catch (_err) {
          // Cross-origin iframes are handled by their own content script instance.
        }
      }
    }
  }

  function getAllMedia(deepShadowScan) {
    const media = [];
    const seen = new Set();
    const visitedRoots = new Set();

    collectMediaInRoot(document, media, seen, visitedRoots, Boolean(deepShadowScan));

    const extraShadows = [];
    collectTrackedRefs(trackedShadowRefs, extraShadows);
    for (const sr of extraShadows) {
      collectMediaInRoot(sr, media, seen, visitedRoots, Boolean(deepShadowScan));
    }

    const extraMedia = [];
    collectTrackedRefs(trackedMediaRefs, extraMedia);
    for (const m of extraMedia) {
      if (!seen.has(m)) {
        seen.add(m);
        media.push(m);
      }
    }

    return media;
  }

  function getFullscreenElement() {
    return (
      document.fullscreenElement ||
      document.webkitFullscreenElement ||
      document.mozFullScreenElement ||
      null
    );
  }

  function scoreMedia(el) {
    if (!el) return -1;
    let score = 0;
    const fsEl = getFullscreenElement();
    if (fsEl) {
      try {
        if (fsEl === el || (typeof fsEl.contains === "function" && fsEl.contains(el))) {
          score += 10000;
        }
      } catch (_err) {}
    }

    const isVideo = el.tagName === "VIDEO" || el.tagName === "video";
    const rect = isVideo && el.getBoundingClientRect ? el.getBoundingClientRect() : { width: 0, height: 0 };
    const area = Math.max(0, rect.width) * Math.max(0, rect.height);
    const hasSource = Boolean(el.currentSrc || el.src);
    const readyState = Number(el.readyState) || 0;
    const isPlaying = !el.paused && !el.ended;

    if (isPlaying && (readyState > 0 || hasSource)) score += 1000;
    if (isPlaying && readyState >= 2) score += 500;
    if (isMediaDrmProtected(el)) score += 200;
    if (isVideo) score += 120;
    if (hasSource) score += 100;
    if (readyState > 0) score += 50;
    if (el.isConnected) score += 25;
    if (area > 0) score += Math.min(400, Math.round(area / 2000));
    return score;
  }

  function pickPrimaryMedia(mediaList) {
    if (!mediaList || mediaList.length === 0) return null;
    let best = mediaList[0];
    let bestScore = scoreMedia(best);
    for (let i = 1; i < mediaList.length; i++) {
      const s = scoreMedia(mediaList[i]);
      if (s > bestScore) {
        bestScore = s;
        best = mediaList[i];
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
    const media = getAllMedia(false);
    if (media.length === 0) return;

    const primary = pickPrimaryMedia(media);
    if (!primary) return;

    const score = scoreMedia(primary);
    const actualSpeed = nativeGetRate(primary);
    const isDrm = isMediaDrmProtected(primary);
    const matched = Math.abs(actualSpeed - requestedSpeed) <= 0.05;
    let applied = 0;
    for (const m of media) {
      if (Math.abs(nativeGetRate(m) - requestedSpeed) <= 0.05) {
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
      totalVideos: media.length,
      totalMedia: media.length,
      supported: matched,
      isDrm,
      userInitiated: Boolean(userInitiated),
      locked: userLockActive,
      score,
      isFullscreen: score >= 10000,
      reason,
    });
  }

  function resetRetryState(el) {
    rateRetryState.delete(el);
  }

  function scheduleEnforcementRetry(el, desired) {
    const now = Date.now();
    const state = rateRetryState.get(el) || { count: 0, cooldownUntil: 0 };
    if (now < state.cooldownUntil) return false;

    if (state.count < MAX_RATE_RETRIES) {
      state.count += 1;
      rateRetryState.set(el, state);
      const delay = state.count <= 2 ? 0 : Math.min(200, state.count * 25);
      setTimeout(() => {
        if (isLockActiveFor(el)) {
          applyToMedia(el, desired);
        }
      }, delay);
      return true;
    }

    state.count = 0;
    state.cooldownUntil = now + RETRY_COOLDOWN_MS;
    rateRetryState.set(el, state);
    return false;
  }

  function hookMedia(el) {
    if (!el || typeof el.addEventListener !== "function") return;
    trackMedia(el);
    if (hookedMedia.has(el)) return;
    hookedMedia.add(el);

    const enforceAndReset = () => {
      resetRetryState(el);
      directRejectCounts.delete(el);
      if (userLockActive && isCustomSpeed(targetSpeed)) {
        mediaSpeedMap.set(el, targetSpeed);
        applyToMedia(el, targetSpeed);
      } else {
        setPreservePitch(el, !pitchFallbackMedia.has(el));
      }
    };

    const enforce = () => {
      if (!isLockActiveFor(el)) {
        setPreservePitch(el, !pitchFallbackMedia.has(el));
        return;
      }
      applyToMedia(el, desiredRateFor(el));
    };

    el.addEventListener("loadedmetadata", enforceAndReset, { passive: true });
    el.addEventListener("loadeddata", enforceAndReset, { passive: true });
    el.addEventListener("canplay", enforceAndReset, { passive: true });
    el.addEventListener("durationchange", enforce, { passive: true });
    el.addEventListener("seeked", enforceAndReset, { passive: true });
    el.addEventListener("emptied", () => {
      resetRetryState(el);
      directRejectCounts.delete(el);
      pitchFallbackMedia.delete(el);
      if (userLockActive && isCustomSpeed(targetSpeed)) {
        mediaSpeedMap.set(el, targetSpeed);
      }
    }, { passive: true });
    el.addEventListener("play", enforceAndReset, { passive: true });
    el.addEventListener("playing", enforceAndReset, { passive: true });

    el.addEventListener("ratechange", () => {
      if (isZenoApplying || isWithinGuardWindow(el)) return;

      const actual = nativeGetRate(el);
      if (isLockActiveFor(el)) {
        const desired = desiredRateFor(el);
        if (Math.abs(actual - desired) > RATE_EPSILON) {
          const retried = scheduleEnforcementRetry(el, desired);
          const hardRejected = (directRejectCounts.get(el) || 0) >= 3;
          if ((!retried || hardRejected) && !el.paused && el.readyState >= 2) {
            const media = getAllMedia(false);
            if (pickPrimaryMedia(media) === el) {
              const isDrm = isMediaDrmProtected(el);
              const score = scoreMedia(el);
              sendStatus({
                requestedSpeed: desired,
                actualSpeed: actual,
                applied: 0,
                totalVideos: media.length,
                totalMedia: media.length,
                supported: false,
                isDrm,
                userInitiated: false,
                locked: true,
                score,
                isFullscreen: score >= 10000,
                reason: isDrm ? "drm_rejected" : "rate_rejected",
              });
            }
          }
        } else {
          resetRetryState(el);
        }
        return;
      }

      // No Zeno lock is active: respect and mirror the website's own player control changes.
      const media = getAllMedia(false);
      if (pickPrimaryMedia(media) === el) {
        const score = scoreMedia(el);
        mediaSpeedMap.set(el, actual);
        sendStatus({
          requestedSpeed: actual,
          actualSpeed: actual,
          applied: 1,
          totalVideos: media.length,
          totalMedia: media.length,
          supported: true,
          isDrm: isMediaDrmProtected(el),
          userInitiated: false,
          locked: false,
          score,
          isFullscreen: score >= 10000,
          reason: "",
        });
      }
    }, { passive: true });

    if (userLockActive && isCustomSpeed(targetSpeed)) {
      applyToMedia(el, targetSpeed);
    } else {
      setPreservePitch(el, !pitchFallbackMedia.has(el));
    }
  }

  function applyAll(overrideSpeed, deepShadowScan) {
    const rate = overrideSpeed !== undefined ? clampSpeed(overrideSpeed) : targetSpeed;
    if (rate === null) {
      return { applied: 0, totalMedia: 0, actualSpeed: 1.0, isDrm: false, score: -1 };
    }

    const media = getAllMedia(Boolean(deepShadowScan));
    let applied = 0;
    let isDrm = false;

    for (const m of media) {
      hookMedia(m);
      if (isMediaDrmProtected(m)) isDrm = true;
      if (applyToMedia(m, rate)) applied++;
    }

    const primary = pickPrimaryMedia(media);
    const actualSpeed = primary ? nativeGetRate(primary) : rate;
    const score = primary ? scoreMedia(primary) : -1;
    return { applied, totalMedia: media.length, actualSpeed, isDrm, score };
  }

  // CSP-safe page-world prototype interceptor using Gecko's wrappedJSObject + exportFunction.
  // Installed lazily only when a user selects a non-1x speed on this tab.
  function installPageWorldInterceptor() {
    if (pageHookInstalled) return;
    if (typeof exportFunction !== "function") return;
    const pageWin = window.wrappedJSObject;
    if (!pageWin || pageWin.__zenoMediaPageHookInstalled) return;

    try {
      pageWin.__zenoMediaPageHookInstalled = true;
      pageHookInstalled = true;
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
            trackMedia(this);
            if (userLockActive && isCustomSpeed(targetSpeed)) {
              const locked = clampSpeed(desiredRateFor(this)) || targetSpeed;
              if (isCustomSpeed(locked) && Math.abs(numeric - locked) > RATE_EPSILON) {
                try {
                  if (!isDefaultRate) {
                    const currentActual = origDesc.get.call(this);
                    if (Math.abs(currentActual - locked) > RATE_EPSILON) {
                      origDesc.set.call(this, locked);
                    }
                  } else {
                    origDesc.set.call(this, locked);
                  }
                } catch (_err) {}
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
      (_g, s) => {
        pageDefaultRateSet = s;
      },
      true,
    );

    try {
      const mediaProto = pageWin.HTMLMediaElement && pageWin.HTMLMediaElement.prototype;
      const origPlay = mediaProto && mediaProto.play;
      if (typeof origPlay === "function") {
        mediaProto.play = exportFunction(function () {
          try {
            if (isMediaElement(this)) {
              hookMedia(this);
              if (userLockActive && isCustomSpeed(targetSpeed)) {
                applyToMedia(this, desiredRateFor(this));
              }
            }
          } catch (_err) {}
          const result = origPlay.apply(this, arguments);
          try {
            if (result && typeof result.then === "function") {
              result.then(
                exportFunction(() => {
                  if (userLockActive && isCustomSpeed(targetSpeed)) {
                    applyToMedia(this, desiredRateFor(this));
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

    try {
      const docProto = pageWin.Document && pageWin.Document.prototype;
      const origCreateElement = docProto && docProto.createElement;
      if (typeof origCreateElement === "function") {
        docProto.createElement = exportFunction(function (tagName) {
          const el = origCreateElement.apply(this, arguments);
          try {
            if (el && typeof tagName === "string") {
              const lower = tagName.toLowerCase();
              if (lower === "video" || lower === "audio") {
                hookMedia(el);
              }
            }
          } catch (_err) {}
          return el;
        }, pageWin);
      }
    } catch (_err) {}

    try {
      const elProto = pageWin.Element && pageWin.Element.prototype;
      const origAttachShadow = elProto && elProto.attachShadow;
      if (typeof origAttachShadow === "function") {
        elProto.attachShadow = exportFunction(function () {
          const shadow = origAttachShadow.apply(this, arguments);
          try {
            if (shadow) {
              trackShadowRoot(shadow);
              schedulePendingRootScan(shadow);
            }
          } catch (_err) {}
          return shadow;
        }, pageWin);
      }
    } catch (_err) {}
  }

  function flushPendingRoots() {
    scanTimer = null;
    if (!userLockActive || !isCustomSpeed(targetSpeed)) {
      pendingRoots.clear();
      return;
    }
    const found = [];
    const seen = new Set();
    const visited = new Set();
    for (const root of pendingRoots) {
      collectMediaInRoot(root, found, seen, visited, false);
    }
    pendingRoots.clear();
    for (const m of found) {
      hookMedia(m);
      applyToMedia(m, targetSpeed);
    }
  }

  function schedulePendingRootScan(node) {
    if (!node || !userLockActive || !isCustomSpeed(targetSpeed)) return;
    pendingRoots.add(node);
    if (scanTimer === null) {
      scanTimer = setTimeout(flushPendingRoots, OBSERVER_DEBOUNCE_MS);
    }
  }

  function onMediaEventCapture(event) {
    const target = event && event.target;
    if (isMediaElement(target)) {
      hookMedia(target);
      if (userLockActive && isCustomSpeed(targetSpeed)) {
        applyToMedia(target, desiredRateFor(target));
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
        const media = getAllMedia(delay === 0);
        for (const m of media) {
          resetRetryState(m);
          directRejectCounts.delete(m);
          mediaSpeedMap.set(m, targetSpeed);
          hookMedia(m);
          applyToMedia(m, targetSpeed);
        }
      }, delay);
      transitionTimers.push(id);
    }
  }

  document.addEventListener("loadedmetadata", onMediaEventCapture, true);
  document.addEventListener("loadeddata", onMediaEventCapture, true);
  document.addEventListener("canplay", onMediaEventCapture, true);
  document.addEventListener("play", onMediaEventCapture, true);
  document.addEventListener("playing", onMediaEventCapture, true);
  document.addEventListener("fullscreenchange", reapplyAfterTransition, true);
  document.addEventListener("webkitfullscreenchange", reapplyAfterTransition, true);
  document.addEventListener("mozfullscreenchange", reapplyAfterTransition, true);
  // Handle YouTube and general SPA navigation events cleanly with zero polling.
  document.addEventListener("yt-navigate-finish", reapplyAfterTransition, true);
  window.addEventListener("popstate", reapplyAfterTransition, true);

  const observer = new MutationObserver((mutations) => {
    if (!userLockActive || !isCustomSpeed(targetSpeed)) return;
    for (let i = 0; i < mutations.length; i++) {
      const added = mutations[i].addedNodes;
      if (!added || added.length === 0) continue;
      for (let j = 0; j < added.length; j++) {
        const node = added[j];
        if (!node || node.nodeType !== 1) continue;
        if (isMediaElement(node)) {
          hookMedia(node);
          applyToMedia(node, targetSpeed);
          continue;
        }
        const sr = getShadowRoot(node);
        if (sr) {
          trackShadowRoot(sr);
          schedulePendingRootScan(sr);
        }
        // Only queue elements that actually have child elements (avoid leaf text/span churn).
        if (node.firstElementChild) {
          schedulePendingRootScan(node);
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
    pendingRoots.clear();
    if (scanTimer !== null) {
      clearTimeout(scanTimer);
      scanTimer = null;
    }
  }

  function setSpeed(nextSpeed, userInitiated) {
    const clamped = clampSpeed(nextSpeed);
    if (clamped === null) {
      return {
        ok: false,
        applied: 0,
        totalVideos: 0,
        totalMedia: 0,
        actualSpeed: targetSpeed,
        requestedSpeed: targetSpeed,
        supported: false,
        isDrm: false,
        score: -1,
      };
    }

    targetSpeed = clamped;
    userLockActive = isCustomSpeed(targetSpeed);

    if (userLockActive) {
      installPageWorldInterceptor();
      startObserver();
    } else {
      stopObserver();
    }

    const media = getAllMedia(true);
    for (const m of media) {
      resetRetryState(m);
      directRejectCounts.delete(m);
      if (!userLockActive) {
        pitchFallbackMedia.delete(m);
        setPreservePitch(m, true);
      }
      mediaSpeedMap.set(m, targetSpeed);
    }

    const result = applyAll(targetSpeed, false);

    if (userLockActive) {
      clearTransitionTimers();
      for (const delay of [150, 450]) {
        const id = setTimeout(() => {
          if (!userLockActive || !isCustomSpeed(targetSpeed)) return;
          applyAll(targetSpeed, false);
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
    if (result.totalMedia > 0) {
      verifyTimer = setTimeout(() => {
        verifyTimer = null;
        reportCurrentStatus(targetSpeed, Boolean(userInitiated));
      }, SETTLE_VERIFY_MS);
    }

    return {
      ok: true,
      applied: result.applied,
      totalVideos: result.totalMedia,
      totalMedia: result.totalMedia,
      actualSpeed: result.actualSpeed,
      requestedSpeed: targetSpeed,
      supported: result.totalMedia === 0 || result.applied > 0,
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
      if (clamped !== null && isCustomSpeed(clamped)) {
        targetSpeed = clamped;
        userLockActive = Boolean(resp.locked);
        if (userLockActive) {
          setSpeed(targetSpeed, false);
        }
      }
    }
  }).catch(() => {});

  function initForCurrentSpeed() {
    if (userLockActive && isCustomSpeed(targetSpeed)) {
      installPageWorldInterceptor();
      applyAll(targetSpeed, true);
      startObserver();
    }
  }

  function cleanupOnUnload() {
    stopObserver();
    clearTransitionTimers();
    if (verifyTimer) {
      clearTimeout(verifyTimer);
      verifyTimer = null;
    }
    if (scanTimer) {
      clearTimeout(scanTimer);
      scanTimer = null;
    }
    document.removeEventListener("loadedmetadata", onMediaEventCapture, true);
    document.removeEventListener("loadeddata", onMediaEventCapture, true);
    document.removeEventListener("canplay", onMediaEventCapture, true);
    document.removeEventListener("play", onMediaEventCapture, true);
    document.removeEventListener("playing", onMediaEventCapture, true);
    document.removeEventListener("fullscreenchange", reapplyAfterTransition, true);
    document.removeEventListener("webkitfullscreenchange", reapplyAfterTransition, true);
    document.removeEventListener("mozfullscreenchange", reapplyAfterTransition, true);
    document.removeEventListener("yt-navigate-finish", reapplyAfterTransition, true);
    window.removeEventListener("popstate", reapplyAfterTransition, true);
    trackedMediaRefs.clear();
    trackedShadowRefs.clear();
    pendingRoots.clear();
  }

  window.addEventListener("pagehide", cleanupOnUnload, { passive: true });
  window.addEventListener("beforeunload", cleanupOnUnload, { passive: true });

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", initForCurrentSpeed, { once: true });
  } else {
    initForCurrentSpeed();
  }
})();
