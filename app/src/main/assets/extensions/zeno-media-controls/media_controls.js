(() => {
  if (window.__zenoMediaControlsInitialized) return;

  function isVerificationOrAuthFrame() {
    try {
      const host = (window.location && window.location.hostname || "").toLowerCase();
      const path = (window.location && window.location.pathname || "").toLowerCase();
      if (!host) return false;
      if (host === "recaptcha.net" || host.endsWith(".recaptcha.net")) return true;
      if (host === "hcaptcha.com" || host.endsWith(".hcaptcha.com")) return true;
      if (host === "challenges.cloudflare.com") return true;
      if (host === "accounts.google.com") return true;
      if ((host === "gstatic.com" || host.endsWith(".gstatic.com")) && path.startsWith("/recaptcha")) {
        return true;
      }
      if (/^(?:www\.)?google\.[a-z.]{2,}$/.test(host) && (path.startsWith("/sorry") || path.startsWith("/recaptcha"))) {
        return true;
      }
    } catch (_err) {}
    return false;
  }

  if (isVerificationOrAuthFrame()) return;
  window.__zenoMediaControlsInitialized = true;

  const MIN_SPEED = 0.25;
  const MAX_SPEED = 4.0;
  const RATE_EPSILON = 0.02;
  const GUARD_WINDOW_MS = 180;
  const SETTLE_VERIFY_MS = 280;
  const WATCHDOG_INTERVAL_MS = 800;
  const OBSERVER_DEBOUNCE_MS = 160;
  const TRANSITION_DELAYS_MS = [0, 160, 450, 1000];

  let targetSpeed = 1.0;
  let lockActive = false;
  let isZenoWriting = false;
  let verifyTimer = null;
  let scanTimer = null;
  let watchdogTimer = null;
  let transitionTimers = [];
  let pageHookInstalled = false;
  let observerActive = false;

  const hookedMedia = new WeakSet();
  const lastWriteAt = new WeakMap();
  const pitchFallbackMedia = new WeakSet();
  const rejectCounts = new WeakMap();

  const hasWeakRef = typeof WeakRef === "function";
  const trackedMediaRefs = new Set();
  const trackedShadowRefs = new Set();
  const pendingRoots = new Set();

  // Xray-backed native descriptors from the isolated content-script world.
  // Bypass any JS wrappers installed by page scripts or streaming players.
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

  function clampSpeed(speed) {
    const num = Number(speed);
    if (!Number.isFinite(num) || num <= 0) return null;
    return Math.min(MAX_SPEED, Math.max(MIN_SPEED, Math.round(num * 100) / 100));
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
      if (set.size > 96) {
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
    if (el && typeof el === "object") addTrackedRef(trackedMediaRefs, el);
  }

  function trackShadowRoot(root) {
    if (root && typeof root === "object") addTrackedRef(trackedShadowRefs, root);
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

  function withinGuard(el) {
    return Date.now() - (lastWriteAt.get(el) || 0) < GUARD_WINDOW_MS;
  }

  function applyToMedia(el, desiredRate) {
    if (!el) return false;
    const rate = clampSpeed(desiredRate !== undefined ? desiredRate : targetSpeed);
    if (rate === null) return false;

    const useNoPitch = pitchFallbackMedia.has(el) && isCustomSpeed(rate);
    setPreservePitch(el, !useNoPitch);

    const before = nativeGetRate(el);
    if (typeof before === "number" && Math.abs(before - rate) <= RATE_EPSILON) {
      rejectCounts.delete(el);
      return true;
    }

    isZenoWriting = true;
    try {
      lastWriteAt.set(el, Date.now());
      nativeSetRate(el, rate);
      let after = nativeGetRate(el);

      // Some Widevine/MSE audio pipelines on Android reject pitch-corrected rates;
      // retry once with preservesPitch disabled before marking unsupported.
      if (isCustomSpeed(rate) && Math.abs(after - rate) > 0.05 && !pitchFallbackMedia.has(el)) {
        pitchFallbackMedia.add(el);
        setPreservePitch(el, false);
        nativeSetRate(el, rate);
        after = nativeGetRate(el);
        if (Math.abs(after - rate) > 0.05) {
          pitchFallbackMedia.delete(el);
          setPreservePitch(el, true);
        }
      }

      const ok = Math.abs(after - rate) <= 0.05;
      if (ok) {
        rejectCounts.delete(el);
      } else if (isCustomSpeed(rate)) {
        rejectCounts.set(el, (rejectCounts.get(el) || 0) + 1);
      }
      return ok;
    } catch (_err) {
      if (isCustomSpeed(rate)) {
        rejectCounts.set(el, (rejectCounts.get(el) || 0) + 1);
      }
      return false;
    } finally {
      isZenoWriting = false;
    }
  }

  function collectMediaInRoot(root, out, seen, visitedRoots, walkAll) {
    if (!root || !root.querySelectorAll || visitedRoots.has(root)) return;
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
        } catch (_err) {}
      }
    }
  }

  function getAllMedia(deepShadowScan) {
    const media = [];
    const seen = new Set();
    const visited = new Set();

    collectMediaInRoot(document, media, seen, visited, Boolean(deepShadowScan));

    const extraShadows = [];
    collectTrackedRefs(trackedShadowRefs, extraShadows);
    for (const sr of extraShadows) {
      collectMediaInRoot(sr, media, seen, visited, Boolean(deepShadowScan));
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
      if (Math.abs(nativeGetRate(m) - requestedSpeed) <= 0.05) applied++;
    }

    let reason = "";
    if (!matched) {
      reason = isDrm ? "drm_rejected" : (primary.error ? "media_error" : "rate_rejected");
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
      locked: lockActive,
      score,
      isFullscreen: score >= 10000,
      reason,
    });
  }

  function hookMedia(el) {
    if (!el || typeof el.addEventListener !== "function") return;
    trackMedia(el);
    if (hookedMedia.has(el)) return;
    hookedMedia.add(el);

    const enforce = () => {
      if (lockActive && isCustomSpeed(targetSpeed)) {
        applyToMedia(el, targetSpeed);
      } else {
        setPreservePitch(el, !pitchFallbackMedia.has(el));
      }
    };

    const events = [
      "loadedmetadata",
      "loadeddata",
      "canplay",
      "canplaythrough",
      "durationchange",
      "play",
      "playing",
      "seeking",
      "seeked",
      "waiting",
      "stalled",
    ];
    for (const ev of events) {
      el.addEventListener(ev, enforce, { passive: true });
    }

    el.addEventListener("emptied", () => {
      rejectCounts.delete(el);
      pitchFallbackMedia.delete(el);
      enforce();
    }, { passive: true });

    el.addEventListener("ratechange", () => {
      if (isZenoWriting || withinGuard(el)) return;

      const actual = nativeGetRate(el);
      if (lockActive && isCustomSpeed(targetSpeed)) {
        if (Math.abs(actual - targetSpeed) > RATE_EPSILON) {
          applyToMedia(el, targetSpeed);
          const after = nativeGetRate(el);
          const hardRejected = (rejectCounts.get(el) || 0) >= 4;
          if (Math.abs(after - targetSpeed) > 0.05 && hardRejected && !el.paused && el.readyState >= 2) {
            const media = getAllMedia(false);
            if (pickPrimaryMedia(media) === el) {
              const isDrm = isMediaDrmProtected(el);
              const score = scoreMedia(el);
              sendStatus({
                requestedSpeed: targetSpeed,
                actualSpeed: after,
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
        }
        return;
      }

      // Unlocked: mirror website's own speed control change back to Zeno UI.
      const media = getAllMedia(false);
      if (pickPrimaryMedia(media) === el) {
        const score = scoreMedia(el);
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

    if (lockActive && isCustomSpeed(targetSpeed)) {
      applyToMedia(el, targetSpeed);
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

  /**
   * Installed eagerly at document_start using Gecko's wrappedJSObject + exportFunction
   * so streaming players (Zee5, Shaka, Dash.js, YouTube) cannot bypass or overwrite our
   * playbackRate lock by caching native descriptors early.
   */
  function installPageWorldInterceptor() {
    if (pageHookInstalled) return;
    if (typeof exportFunction !== "function") return;
    const pageWin = window.wrappedJSObject;
    if (!pageWin) return;

    try {
      if (pageWin.__zenoMediaPageHookInstalled) {
        pageHookInstalled = true;
        return;
      }
      pageWin.__zenoMediaPageHookInstalled = true;
      pageHookInstalled = true;
    } catch (_err) {
      return;
    }

    const hookRateProp = (propName, saveRefs, isDefault) => {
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
          if (!isZenoWriting && Number.isFinite(numeric) && numeric > 0) {
            trackMedia(this);
            if (lockActive && isCustomSpeed(targetSpeed)) {
              if (Math.abs(numeric - targetSpeed) > RATE_EPSILON) {
                try {
                  if (!isDefault) {
                    const actual = origDesc.get.call(this);
                    if (Math.abs(actual - targetSpeed) > RATE_EPSILON) {
                      origDesc.set.call(this, targetSpeed);
                    }
                  } else {
                    origDesc.set.call(this, targetSpeed);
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

        const descriptorObj =
          typeof cloneInto === "function"
            ? cloneInto(
                {
                  configurable: true,
                  enumerable: origDesc.enumerable !== false,
                },
                pageWin,
              )
            : new pageWin.Object();
        descriptorObj.configurable = true;
        descriptorObj.enumerable = origDesc.enumerable !== false;
        descriptorObj.get = wrappedGet;
        descriptorObj.set = wrappedSet;

        pageWin.Object.defineProperty(mediaProto, propName, descriptorObj);
      } catch (_err) {}
    };

    hookRateProp(
      "playbackRate",
      (g, s) => {
        pageRateGet = g;
        pageRateSet = s;
      },
      false,
    );
    hookRateProp(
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
              if (lockActive && isCustomSpeed(targetSpeed)) {
                applyToMedia(this, targetSpeed);
              }
            }
          } catch (_err) {}
          const result = origPlay.apply(this, arguments);
          try {
            if (result && typeof result.then === "function") {
              result.then(
                exportFunction(() => {
                  if (lockActive && isCustomSpeed(targetSpeed)) {
                    applyToMedia(this, targetSpeed);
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
    if (!lockActive || !isCustomSpeed(targetSpeed)) {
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
    if (!node || !lockActive || !isCustomSpeed(targetSpeed)) return;
    pendingRoots.add(node);
    if (scanTimer === null) {
      scanTimer = setTimeout(flushPendingRoots, OBSERVER_DEBOUNCE_MS);
    }
  }

  function onMediaEventCapture(event) {
    const target = event && event.target;
    if (isMediaElement(target)) {
      hookMedia(target);
      if (lockActive && isCustomSpeed(targetSpeed)) {
        applyToMedia(target, targetSpeed);
      }
    }
  }

  function clearTransitionTimers() {
    for (const id of transitionTimers) clearTimeout(id);
    transitionTimers = [];
  }

  function reapplyAfterTransition() {
    if (!lockActive || !isCustomSpeed(targetSpeed)) return;
    clearTransitionTimers();
    for (const delay of TRANSITION_DELAYS_MS) {
      const id = setTimeout(() => {
        if (!lockActive || !isCustomSpeed(targetSpeed)) return;
        const media = getAllMedia(delay === 0);
        for (const m of media) {
          rejectCounts.delete(m);
          hookMedia(m);
          applyToMedia(m, targetSpeed);
        }
      }, delay);
      transitionTimers.push(id);
    }
  }

  function startWatchdog() {
    if (watchdogTimer !== null) return;
    watchdogTimer = setInterval(() => {
      if (!lockActive || !isCustomSpeed(targetSpeed)) {
        stopWatchdog();
        return;
      }
      const media = getAllMedia(false);
      for (const m of media) {
        if (!m.paused && !m.ended) {
          const actual = nativeGetRate(m);
          if (Math.abs(actual - targetSpeed) > RATE_EPSILON) {
            applyToMedia(m, targetSpeed);
          }
        }
      }
    }, WATCHDOG_INTERVAL_MS);
  }

  function stopWatchdog() {
    if (watchdogTimer !== null) {
      clearInterval(watchdogTimer);
      watchdogTimer = null;
    }
  }

  const observer = new MutationObserver((mutations) => {
    if (!lockActive || !isCustomSpeed(targetSpeed)) return;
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
        if (node.firstElementChild) {
          schedulePendingRootScan(node);
        }
      }
    }
  });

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
    lockActive = isCustomSpeed(targetSpeed);

    if (lockActive) {
      installPageWorldInterceptor();
      startObserver();
      startWatchdog();
    } else {
      stopObserver();
      stopWatchdog();
    }

    const media = getAllMedia(true);
    for (const m of media) {
      rejectCounts.delete(m);
      if (!lockActive) {
        pitchFallbackMedia.delete(m);
        setPreservePitch(m, true);
      }
    }

    const result = applyAll(targetSpeed, false);

    if (lockActive) {
      clearTransitionTimers();
      for (const delay of [150, 450]) {
        const id = setTimeout(() => {
          if (!lockActive || !isCustomSpeed(targetSpeed)) return;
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

  // Only install page-world prototype hooks when a custom playback speed is actually active
  // (see setSpeed), so normal 1.0x browsing and anti-bot/verification frames see native descriptors.

  document.addEventListener("loadedmetadata", onMediaEventCapture, true);
  document.addEventListener("loadeddata", onMediaEventCapture, true);
  document.addEventListener("canplay", onMediaEventCapture, true);
  document.addEventListener("play", onMediaEventCapture, true);
  document.addEventListener("playing", onMediaEventCapture, true);
  document.addEventListener("fullscreenchange", reapplyAfterTransition, true);
  document.addEventListener("webkitfullscreenchange", reapplyAfterTransition, true);
  document.addEventListener("mozfullscreenchange", reapplyAfterTransition, true);
  document.addEventListener("yt-navigate-finish", reapplyAfterTransition, true);
  window.addEventListener("popstate", reapplyAfterTransition, true);
  window.addEventListener("hashchange", reapplyAfterTransition, true);

  window.__zenoMediaControlsSetSpeed = setSpeed;

  browser.runtime.onMessage.addListener((msg, _sender, sendResponse) => {
    if (msg && msg.type === "setPlaybackSpeed") {
      sendResponse(setSpeed(msg.speed, Boolean(msg.userInitiated)));
    }
  });

  browser.runtime.sendMessage({ type: "getPlaybackSpeed" }).then((resp) => {
    if (resp && typeof resp.speed === "number") {
      const clamped = clampSpeed(resp.speed);
      if (clamped !== null && isCustomSpeed(clamped)) {
        setSpeed(clamped, false);
      }
    }
  }).catch(() => {});

  function initOnDomReady() {
    if (lockActive && isCustomSpeed(targetSpeed)) {
      applyAll(targetSpeed, true);
      startObserver();
      startWatchdog();
    }
  }

  function cleanupOnUnload() {
    stopObserver();
    stopWatchdog();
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
    window.removeEventListener("hashchange", reapplyAfterTransition, true);
    trackedMediaRefs.clear();
    trackedShadowRefs.clear();
    pendingRoots.clear();
  }

  window.addEventListener("pagehide", cleanupOnUnload, { passive: true });
  window.addEventListener("beforeunload", cleanupOnUnload, { passive: true });

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", initOnDomReady, { once: true });
  } else {
    initOnDomReady();
  }
})();
