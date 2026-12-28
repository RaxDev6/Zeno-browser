const RECONNECT_DELAYS_MS = [200, 600, 1500, 3000, 5000];
const NATIVE_APP_NAME = "zenoPipFullscreen";

let port = null;
let reconnectAttempt = 0;
let reconnectTimer = null;

/** Browser tab ID that Zeno put into fullscreen solely for the current PiP session. */
let activePipBrowserTabId = null;

/** Tracks the strongest videoState per browserTabId to avoid low-score iframe overrides. */
const tabBestState = new Map();

function scheduleReconnect() {
  if (reconnectTimer !== null || reconnectAttempt >= RECONNECT_DELAYS_MS.length) {
    return;
  }
  const delay = RECONNECT_DELAYS_MS[reconnectAttempt];
  reconnectAttempt += 1;
  reconnectTimer = setTimeout(() => {
    reconnectTimer = null;
    connectNativePort();
  }, delay);
}

function connectNativePort() {
  if (port) return;
  try {
    port = browser.runtime.connectNative(NATIVE_APP_NAME);
    reconnectAttempt = 0;
    if (reconnectTimer !== null) {
      clearTimeout(reconnectTimer);
      reconnectTimer = null;
    }
    port.onMessage.addListener(handleNativeMessage);
    port.onDisconnect.addListener(() => {
      port = null;
      scheduleReconnect();
    });
  } catch (_err) {
    port = null;
    scheduleReconnect();
  }
}

function postNativeMessage(payload) {
  if (!port) {
    connectNativePort();
  }
  if (!port) return;
  try {
    port.postMessage(payload);
  } catch (_err) {
    port = null;
    scheduleReconnect();
  }
}

function handleNativeMessage(msg) {
  if (!msg || typeof msg !== "object") return;
  const requestId = Number(msg.requestId) || 0;
  const preferredUrl = typeof msg.tabUrl === "string" ? msg.tabUrl : "";
  switch (msg.type) {
    case "enterVideoFullscreen":
      enterVideoFullscreen(requestId, preferredUrl);
      break;
    case "exitVideoFullscreen":
      exitVideoFullscreen(requestId, preferredUrl);
      break;
    case "probeVideo":
      probeVideo(requestId, preferredUrl);
      break;
    case "observeVideo":
      observeVideo(preferredUrl);
      break;
    default:
      break;
  }
}

function urlRoughlyMatches(candidateUrl, preferredUrl) {
  if (!preferredUrl || !candidateUrl) return false;
  if (candidateUrl === preferredUrl) return true;
  try {
    const a = new URL(candidateUrl);
    const b = new URL(preferredUrl);
    if (a.origin !== b.origin) return false;
    // Match YouTube watch URLs by video ID (`v`) even if query params like `t=` differ.
    if (a.hostname.includes("youtube.com") && a.pathname === "/watch" && b.pathname === "/watch") {
      const av = a.searchParams.get("v");
      const bv = b.searchParams.get("v");
      if (av && bv) return av === bv;
    }
    return a.pathname === b.pathname;
  } catch (_err) {
    return false;
  }
}

async function resolveTargetTab(preferredUrl) {
  try {
    const activeTabs = await browser.tabs.query({ active: true });
    if (!Array.isArray(activeTabs) || activeTabs.length === 0) return null;
    if (preferredUrl) {
      const exact = activeTabs.find((t) => typeof t.id === "number" && t.url === preferredUrl);
      if (exact) return exact;
      const fuzzy = activeTabs.find((t) => typeof t.id === "number" && urlRoughlyMatches(t.url, preferredUrl));
      if (fuzzy) return fuzzy;
    }
    const focused = activeTabs.find((t) => typeof t.id === "number" && t.lastAccessed);
    if (focused) {
      // Pick the most recently accessed active tab when multiple windows exist.
      const sorted = activeTabs
        .filter((t) => typeof t.id === "number")
        .sort((a, b) => (b.lastAccessed || 0) - (a.lastAccessed || 0));
      return sorted[0] || null;
    }
    return activeTabs.find((t) => typeof t.id === "number") || null;
  } catch (_err) {
    return null;
  }
}

/** Shared DOM helper embedded inside injected scripts. Zero polling, Shadow-DOM aware. */
const SHARED_VIDEO_HELPERS = `
  function getFsElement() {
    return document.fullscreenElement || document.mozFullScreenElement || document.webkitFullscreenElement || null;
  }

  function isFullscreenSupported() {
    return Boolean(document.fullscreenEnabled || document.mozFullScreenEnabled || document.webkitFullscreenEnabled);
  }

  function getShadow(el) {
    try { if (el.openOrClosedShadowRoot) return el.openOrClosedShadowRoot; } catch (_err) {}
    try { if (el.shadowRoot) return el.shadowRoot; } catch (_err) {}
    return null;
  }

  function collectVideos(root, out, seen, depth) {
    if (!root || !root.querySelectorAll || depth > 5) return;
    try {
      const list = root.querySelectorAll("video");
      for (let i = 0; i < list.length; i++) {
        const v = list[i];
        if (!seen.has(v)) {
          seen.add(v);
          out.push(v);
        }
      }
    } catch (_err) {}
    if (depth >= 4) return;
    try {
      const all = root.querySelectorAll("*");
      const limit = Math.min(all.length, 400);
      for (let i = 0; i < limit; i++) {
        const sr = getShadow(all[i]);
        if (sr) collectVideos(sr, out, seen, depth + 1);
      }
    } catch (_err) {}
  }

  function isElementVisible(el) {
    try {
      const style = window.getComputedStyle(el);
      if (style.display === "none" || style.visibility === "hidden") return false;
      const opacity = parseFloat(style.opacity || "1");
      if (!Number.isNaN(opacity) && opacity <= 0.01) return false;
      return true;
    } catch (_err) {
      return true;
    }
  }

  function computeVisibleArea(rect) {
    const vw = window.innerWidth || document.documentElement.clientWidth || 0;
    const vh = window.innerHeight || document.documentElement.clientHeight || 0;
    if (vw <= 0 || vh <= 0 || rect.width <= 0 || rect.height <= 0) return 0;
    const left = Math.max(0, rect.left);
    const top = Math.max(0, rect.top);
    const right = Math.min(vw, rect.right);
    const bottom = Math.min(vh, rect.bottom);
    return Math.max(0, right - left) * Math.max(0, bottom - top);
  }

  function isYoutubeHost() {
    const h = (location.hostname || "").toLowerCase();
    return h === "youtube.com" || h.endsWith(".youtube.com") || h === "youtu.be" || h.endsWith(".youtu.be") || h.endsWith(".youtube-nocookie.com");
  }

  function isShortsPage() {
    const p = (location.pathname || "").toLowerCase();
    return (isYoutubeHost() && p.startsWith("/shorts/")) || p.includes("/reel/") || p.includes("/reels/") || (location.hostname || "").toLowerCase().includes("tiktok.com");
  }

  function readBestTitle() {
    try {
      if (navigator.mediaSession && navigator.mediaSession.metadata && navigator.mediaSession.metadata.title) {
        const mt = String(navigator.mediaSession.metadata.title).trim();
        if (mt) return mt;
      }
    } catch (_err) {}
    if (isYoutubeHost()) {
      const ytSelectors = [
        "h2.slim-video-information-title",
        "ytd-watch-metadata h1 yt-formatted-string",
        ".ytp-title-link",
        "ytm-reel-player-header-renderer h2",
        "ytd-reel-player-header-renderer h2",
      ];
      for (const sel of ytSelectors) {
        const el = document.querySelector(sel);
        if (el && el.textContent && el.textContent.trim()) {
          return el.textContent.trim();
        }
      }
    }
    const raw = (document.title || "").trim();
    return raw.replace(/\\s*-\\s*YouTube$/i, "").trim();
  }

  function scoreVideo(v, fsEl) {
    const rect = v.getBoundingClientRect ? v.getBoundingClientRect() : { left: 0, top: 0, right: 0, bottom: 0, width: 0, height: 0 };
    const area = Math.max(0, rect.width) * Math.max(0, rect.height);
    const visibleArea = computeVisibleArea(rect);
    const visible = isElementVisible(v);

    let score = 0;

    if (fsEl && (fsEl === v || (fsEl.contains && fsEl.contains(v)))) {
      score += 10000000;
    }

    if (!visible || rect.width < 64 || rect.height < 64) {
      score -= 1000000;
    }

    if (visibleArea <= 0) {
      score -= 1000000;
    } else {
      score += Math.min(50000, Math.round(visibleArea / 25));
    }

    const playing = !v.paused && !v.ended && v.readyState >= 2;
    if (playing) {
      score += 500000;
    } else if (v.readyState >= 1 && !v.ended) {
      score += 5000;
    }

    const hasDimensions = v.videoWidth > 0 && v.videoHeight > 0;
    if (hasDimensions) score += 25000;

    const validDuration = (Number.isFinite(v.duration) && v.duration > 1) || v.duration === Infinity;
    if (validDuration) score += 10000;

    if (!v.muted && v.volume > 0) {
      score += 40000;
    } else if (v.paused && area < 30000) {
      // Deprioritize muted hover/thumbnail preview videos.
      score -= 200000;
    }

    // YouTube Shorts & active player priority (prevents picking preloaded adjacent Shorts).
    try {
      if (isYoutubeHost()) {
        const activeShort = v.closest && (
          v.closest("ytd-reel-video-renderer[is-active]") ||
          v.closest("ytm-shorts-player-view-model") ||
          v.closest("ytd-shorts[is-active]")
        );
        if (activeShort && visibleArea > 0) {
          score += 300000;
        }
        const inactiveShort = v.closest && v.closest("ytd-reel-video-renderer:not([is-active])");
        if (inactiveShort && visibleArea <= 0) {
          score -= 500000;
        }
        const inMainYtPlayer = (v.classList && v.classList.contains("html5-main-video")) ||
          (v.closest && (v.closest("#movie_player") || v.closest("ytm-player") || v.closest(".html5-video-player")));
        if (inMainYtPlayer) {
          score += 200000;
        }
        // Avoid picking short unskippable ad preview elements when main player is present.
        const inAdPreview = v.closest && (v.closest(".video-ads") && v.paused);
        if (inAdPreview) score -= 250000;
      } else {
        // Vimeo, Dailymotion, Twitch, TikTok, Instagram player containers.
        const inKnownPlayer = v.closest && (
          v.closest(".vp-video") ||
          v.closest(".dmp_VideoView") ||
          v.closest(".video-player__container") ||
          v.closest("[data-e2e='browse-video']") ||
          v.closest("[data-e2e='feed-video']") ||
          v.closest("article")
        );
        if (inKnownPlayer && visibleArea > 0) score += 150000;
      }
    } catch (_err) {}

    return {
      video: v,
      score,
      rect,
      visibleArea,
      playing,
      hasDimensions,
    };
  }

  function findBestVideo() {
    const fsEl = getFsElement();
    const videos = [];
    collectVideos(document, videos, new Set(), 0);
    if (videos.length === 0) return null;

    let best = null;
    for (let i = 0; i < videos.length; i++) {
      const candidate = scoreVideo(videos[i], fsEl);
      if (!best || candidate.score > best.score) {
        best = candidate;
      }
    }
    return best;
  }

  function isDrmVideo(v) {
    if (!v) return false;
    try {
      return Boolean(v.mediaKeys || v.dataset && v.dataset.zenoPipDrm === "1");
    } catch (_err) {
      return false;
    }
  }

  function buildStateFromCandidate(best) {
    const vw = window.innerWidth || document.documentElement.clientWidth || 0;
    const vh = window.innerHeight || document.documentElement.clientHeight || 0;
    const fsEl = getFsElement();
    if (!best || !best.video) {
      return {
        hasVideo: false,
        score: -1000000,
        isFullscreen: Boolean(fsEl),
        url: location.href,
        isShorts: isShortsPage(),
      };
    }
    const v = best.video;
    const width = v.videoWidth || 0;
    const height = v.videoHeight || 0;
    const isPortrait = width > 0 && height > 0 ? height > width : isShortsPage();
    return {
      hasVideo: true,
      score: best.score,
      url: location.href,
      title: readBestTitle(),
      videoWidth: width,
      videoHeight: height,
      isPortrait,
      isPlaying: !v.paused && !v.ended && v.readyState > 0,
      isMuted: Boolean(v.muted || v.volume === 0),
      isLive: v.duration === Infinity,
      isFullscreen: Boolean(fsEl && (fsEl === v || (fsEl.contains && fsEl.contains(v)))),
      isDrm: isDrmVideo(v),
      pipRestricted: Boolean(v.disablePictureInPicture),
      isShorts: isShortsPage(),
      isTopFrame: window === window.top,
      rectLeft: Math.round(best.rect.left),
      rectTop: Math.round(best.rect.top),
      rectRight: Math.round(best.rect.right),
      rectBottom: Math.round(best.rect.bottom),
      viewportWidth: Math.round(vw),
      viewportHeight: Math.round(vh),
    };
  }

  function applyContainFitForPip(v) {
    try {
      if (!v || !v.style) return;
      if (v.dataset && v.dataset.zenoPipFitApplied === "1") return;
      if (v.dataset) {
        v.dataset.zenoPipOrigFit = v.style.getPropertyValue("object-fit") || "";
        v.dataset.zenoPipOrigFitPrio = v.style.getPropertyPriority("object-fit") || "";
        v.dataset.zenoPipOrigPos = v.style.getPropertyValue("object-position") || "";
        v.dataset.zenoPipOrigPosPrio = v.style.getPropertyPriority("object-position") || "";
        v.dataset.zenoPipFitApplied = "1";
      }
      v.style.setProperty("object-fit", "contain", "important");
      v.style.setProperty("object-position", "center center", "important");
      const restore = () => {
        const currentFs = getFsElement();
        if (currentFs === v) return;
        document.removeEventListener("fullscreenchange", restore, true);
        document.removeEventListener("mozfullscreenchange", restore, true);
        document.removeEventListener("webkitfullscreenchange", restore, true);
        restoreContainFitForPip(v);
      };
      document.addEventListener("fullscreenchange", restore, true);
      document.addEventListener("mozfullscreenchange", restore, true);
      document.addEventListener("webkitfullscreenchange", restore, true);
    } catch (_err) {}
  }

  function restoreContainFitForPip(v) {
    try {
      if (!v || !v.style || !v.dataset || v.dataset.zenoPipFitApplied !== "1") return;
      const origFit = v.dataset.zenoPipOrigFit || "";
      const origFitPrio = v.dataset.zenoPipOrigFitPrio || "";
      const origPos = v.dataset.zenoPipOrigPos || "";
      const origPosPrio = v.dataset.zenoPipOrigPosPrio || "";
      if (origFit) v.style.setProperty("object-fit", origFit, origFitPrio);
      else v.style.removeProperty("object-fit");
      if (origPos) v.style.setProperty("object-position", origPos, origPosPrio);
      else v.style.removeProperty("object-position");
      delete v.dataset.zenoPipOrigFit;
      delete v.dataset.zenoPipOrigFitPrio;
      delete v.dataset.zenoPipOrigPos;
      delete v.dataset.zenoPipOrigPosPrio;
      delete v.dataset.zenoPipFitApplied;
    } catch (_err) {}
  }
`;

const PROBE_VIDEO_SCRIPT = `(() => {
  ${SHARED_VIDEO_HELPERS}
  const best = findBestVideo();
  return buildStateFromCandidate(best);
})();`;

const ENTER_FULLSCREEN_SCRIPT = `(async () => {
  ${SHARED_VIDEO_HELPERS}

  const existingFs = getFsElement();
  if (existingFs) {
    const v = existingFs.tagName === "VIDEO" ? existingFs : (existingFs.querySelector && existingFs.querySelector("video"));
    const state = v ? buildStateFromCandidate(scoreVideo(v, existingFs)) : buildStateFromCandidate(null);
    return Object.assign(state, { ok: true, alreadyFullscreen: true, reason: "already_fullscreen" });
  }

  const best = findBestVideo();
  if (!best || !best.video) {
    return { ok: false, reason: "no_video" };
  }

  const video = best.video;
  const state = buildStateFromCandidate(best);

  // Respect explicit site disablePictureInPicture restriction gracefully.
  if (video.disablePictureInPicture) {
    return Object.assign(state, { ok: false, reason: "pip_restricted" });
  }

  // In cross-origin iframes without allow="fullscreen", report restricted cleanly.
  if (window !== window.top && !isFullscreenSupported()) {
    return Object.assign(state, { ok: false, reason: "pip_restricted" });
  }

  // Track encrypted DRM event lazily for accurate fallback feedback.
  if (!video.__zenoDrmHooked) {
    video.__zenoDrmHooked = true;
    video.addEventListener("encrypted", () => {
      if (video.dataset) video.dataset.zenoPipDrm = "1";
    }, { once: true });
  }

  const req = video.requestFullscreen || video.mozRequestFullScreen || video.webkitRequestFullscreen;
  if (typeof req !== "function") {
    return Object.assign(state, { ok: false, reason: "pip_restricted" });
  }

  // Wait for fullscreenchange briefly after calling requestFullscreen so GeckoView sees the commit.
  async function waitForFullscreen(timeoutMs) {
    if (getFsElement()) return true;
    return await new Promise((resolve) => {
      let settled = false;
      const done = (val) => {
        if (settled) return;
        settled = true;
        clearTimeout(timer);
        document.removeEventListener("fullscreenchange", onChange, true);
        document.removeEventListener("mozfullscreenchange", onChange, true);
        document.removeEventListener("webkitfullscreenchange", onChange, true);
        resolve(val);
      };
      const onChange = () => {
        if (getFsElement()) done(true);
      };
      const timer = setTimeout(() => done(Boolean(getFsElement())), timeoutMs);
      document.addEventListener("fullscreenchange", onChange, true);
      document.addEventListener("mozfullscreenchange", onChange, true);
      document.addEventListener("webkitfullscreenchange", onChange, true);
    });
  }

  // Prevent Shorts/Reels/TikTok object-fit: cover from cropping inside PiP while fullscreened.
  applyContainFitForPip(video);

  try {
    const promise = video.requestFullscreen
      ? video.requestFullscreen({ navigationUI: "hide" })
      : req.call(video);
    if (promise && typeof promise.then === "function") {
      await promise;
    }
  } catch (_firstErr) {
    // Fallback without options bag for older fullscreen signatures.
    try {
      const p2 = req.call(video);
      if (p2 && typeof p2.then === "function") {
        await p2;
      }
    } catch (_secondErr) {
      restoreContainFitForPip(video);
      return Object.assign(state, {
        ok: false,
        reason: isDrmVideo(video) ? "drm_protected" : "fullscreen_denied",
      });
    }
  }

  const entered = await waitForFullscreen(240);
  if (!entered) {
    restoreContainFitForPip(video);
    return Object.assign(state, {
      ok: false,
      reason: isDrmVideo(video) ? "drm_protected" : "fullscreen_denied",
    });
  }

  // Refresh natural dimensions in case metadata updated during fullscreen entry.
  const finalState = buildStateFromCandidate(scoreVideo(video, getFsElement()));
  return Object.assign(finalState, {
    ok: true,
    alreadyFullscreen: false,
    reason: "entered",
  });
})();`;

const EXIT_FULLSCREEN_SCRIPT = `(async () => {
  ${SHARED_VIDEO_HELPERS}
  const fsEl = getFsElement();
  if (!fsEl) {
    // Restore any modified inline object-fit styles cleanly.
    const vids = document.querySelectorAll("video[data-zeno-pip-fit-applied='1']");
    for (let i = 0; i < vids.length; i++) restoreContainFitForPip(vids[i]);
    return { ok: true, exited: false };
  }
  const targetVideo = fsEl.tagName === "VIDEO" ? fsEl : (fsEl.querySelector && fsEl.querySelector("video"));
  const exit = document.exitFullscreen || document.mozCancelFullScreen || document.webkitExitFullscreen;
  if (typeof exit !== "function") {
    if (targetVideo) restoreContainFitForPip(targetVideo);
    return { ok: false, exited: false };
  }
  try {
    const p = exit.call(document);
    if (p && typeof p.then === "function") await p;
    if (targetVideo) restoreContainFitForPip(targetVideo);
    return { ok: true, exited: true };
  } catch (_err) {
    if (targetVideo) restoreContainFitForPip(targetVideo);
    return { ok: false, exited: false };
  }
})();`;

const OBSERVE_VIDEO_SCRIPT = `(() => {
  ${SHARED_VIDEO_HELPERS}

  if (window.__zenoPipWatcher) {
    window.__zenoPipWatcher.emit();
    return { ok: true, reused: true };
  }

  let emitTimer = null;
  let lastKey = "";

  function sendState() {
    emitTimer = null;
    try {
      const best = findBestVideo();
      const state = buildStateFromCandidate(best);
      const key = [
        state.hasVideo ? 1 : 0,
        state.videoWidth || 0,
        state.videoHeight || 0,
        state.isPlaying ? 1 : 0,
        state.isMuted ? 1 : 0,
        state.isFullscreen ? 1 : 0,
        state.isDrm ? 1 : 0,
        state.pipRestricted ? 1 : 0,
        state.url || "",
        state.title || "",
      ].join("|");
      if (key === lastKey) return;
      lastKey = key;
      browser.runtime.sendMessage({ type: "videoState", state }).catch(() => {});
    } catch (_err) {}
  }

  function scheduleEmit(delayMs) {
    if (emitTimer !== null) return;
    emitTimer = setTimeout(sendState, typeof delayMs === "number" ? delayMs : 120);
  }

  const onMediaEvent = (ev) => {
    const target = ev && ev.target;
    if (ev.type === "encrypted" && target && target.dataset) {
      target.dataset.zenoPipDrm = "1";
    }
    scheduleEmit(ev.type === "loadedmetadata" || ev.type === "resize" ? 60 : 120);
  };

  const mediaEvents = ["play", "pause", "loadedmetadata", "resize", "ended", "emptied", "volumechange", "encrypted"];
  for (const name of mediaEvents) {
    document.addEventListener(name, onMediaEvent, true);
  }

  const onFsChange = () => scheduleEmit(30);
  document.addEventListener("fullscreenchange", onFsChange, true);
  document.addEventListener("mozfullscreenchange", onFsChange, true);
  document.addEventListener("webkitfullscreenchange", onFsChange, true);

  // YouTube SPA navigation & History API updates.
  const onNav = () => {
    lastKey = "";
    scheduleEmit(180);
  };
  document.addEventListener("yt-navigate-finish", onNav, true);
  window.addEventListener("popstate", onNav, true);

  window.__zenoPipWatcher = {
    emit: () => {
      lastKey = "";
      scheduleEmit(0);
    },
  };

  sendState();
  return { ok: true, reused: false };
})();`;

function pickBestResult(results) {
  if (!Array.isArray(results)) return null;
  let best = null;
  for (const r of results) {
    if (!r || typeof r !== "object") continue;
    if (r.hasVideo === false && best) continue;
    if (!best || (Number(r.score) || -1000000) > (Number(best.score) || -1000000)) {
      best = r;
    }
  }
  return best;
}

async function pickBestFrameId(tabId) {
  if (!browser.webNavigation || typeof browser.webNavigation.getAllFrames !== "function") {
    return null;
  }
  try {
    const frames = await browser.webNavigation.getAllFrames({ tabId });
    if (!Array.isArray(frames) || frames.length <= 1) {
      return 0;
    }
    const probes = await Promise.all(
      frames.map(async (frame) => {
        try {
          const res = await browser.tabs.executeScript(tabId, {
            frameId: frame.frameId,
            matchAboutBlank: true,
            code: PROBE_VIDEO_SCRIPT,
          });
          const state = Array.isArray(res) ? res[0] : null;
          if (!state || !state.hasVideo) return null;
          return { frameId: frame.frameId, score: Number(state.score) || -1000000 };
        } catch (_err) {
          return null;
        }
      }),
    );
    let winner = null;
    for (const p of probes) {
      if (!p) continue;
      if (!winner || p.score > winner.score) {
        winner = p;
      }
    }
    return winner ? winner.frameId : null;
  } catch (_err) {
    return null;
  }
}

async function enterVideoFullscreen(requestId, preferredUrl) {
  const tab = await resolveTargetTab(preferredUrl);
  if (!tab || typeof tab.id !== "number") {
    postNativeMessage({
      type: "enterVideoFullscreenResult",
      requestId,
      ok: false,
      reason: "no_video",
    });
    return;
  }

  try {
    const bestFrameId = await pickBestFrameId(tab.id);
    const execOptions =
      bestFrameId !== null
        ? { frameId: bestFrameId, matchAboutBlank: true, code: ENTER_FULLSCREEN_SCRIPT }
        : { allFrames: true, matchAboutBlank: true, code: ENTER_FULLSCREEN_SCRIPT };

    const results = await browser.tabs.executeScript(tab.id, execOptions);
    const winner = Array.isArray(results) ? results.find((r) => r && r.ok) : null;
    if (winner) {
      if (!winner.alreadyFullscreen) {
        activePipBrowserTabId = tab.id;
      }
      postNativeMessage({
        type: "enterVideoFullscreenResult",
        requestId,
        browserTabId: tab.id,
        tabUrl: tab.url || winner.url || preferredUrl,
        ok: true,
        alreadyFullscreen: Boolean(winner.alreadyFullscreen),
        reason: winner.reason || "entered",
        videoWidth: Number(winner.videoWidth) || 0,
        videoHeight: Number(winner.videoHeight) || 0,
        isPortrait: Boolean(winner.isPortrait),
        isPlaying: Boolean(winner.isPlaying),
        isMuted: Boolean(winner.isMuted),
        isLive: Boolean(winner.isLive),
        isDrm: Boolean(winner.isDrm),
        pipRestricted: Boolean(winner.pipRestricted),
        isShorts: Boolean(winner.isShorts),
        title: typeof winner.title === "string" ? winner.title : "",
        rectLeft: Number(winner.rectLeft) || 0,
        rectTop: Number(winner.rectTop) || 0,
        rectRight: Number(winner.rectRight) || 0,
        rectBottom: Number(winner.rectBottom) || 0,
        viewportWidth: Number(winner.viewportWidth) || 0,
        viewportHeight: Number(winner.viewportHeight) || 0,
      });
      // Attach lightweight watcher so dynamic aspect ratio & navigation changes keep PiP synced.
      observeTab(tab.id, bestFrameId);
      return;
    }

    // No frame entered fullscreen — pick the most informative failure reason.
    const bestFailure = Array.isArray(results)
      ? results.find((r) => r && r.reason === "pip_restricted") ||
        results.find((r) => r && r.reason === "drm_protected") ||
        results.find((r) => r && r.reason === "fullscreen_denied") ||
        results.find((r) => r && r.reason)
      : null;

    postNativeMessage({
      type: "enterVideoFullscreenResult",
      requestId,
      browserTabId: tab.id,
      tabUrl: tab.url || preferredUrl,
      ok: false,
      reason: (bestFailure && bestFailure.reason) || "no_video",
      isDrm: Boolean(bestFailure && bestFailure.isDrm),
      pipRestricted: Boolean(bestFailure && bestFailure.pipRestricted),
      videoWidth: Number(bestFailure && bestFailure.videoWidth) || 0,
      videoHeight: Number(bestFailure && bestFailure.videoHeight) || 0,
    });
  } catch (_err) {
    postNativeMessage({
      type: "enterVideoFullscreenResult",
      requestId,
      tabUrl: tab.url || preferredUrl,
      ok: false,
      reason: "fullscreen_denied",
    });
  }
}

async function exitVideoFullscreen(requestId, preferredUrl) {
  let targetTabId = activePipBrowserTabId;
  activePipBrowserTabId = null;

  if (typeof targetTabId !== "number") {
    const tab = await resolveTargetTab(preferredUrl);
    if (tab && typeof tab.id === "number") {
      targetTabId = tab.id;
    }
  }
  if (typeof targetTabId !== "number") {
    postNativeMessage({ type: "exitVideoFullscreenResult", requestId, ok: true, exited: false });
    return;
  }

  try {
    const results = await browser.tabs.executeScript(targetTabId, {
      allFrames: true,
      matchAboutBlank: true,
      code: EXIT_FULLSCREEN_SCRIPT,
    });
    const exited = Array.isArray(results) && results.some((r) => r && r.exited);
    postNativeMessage({ type: "exitVideoFullscreenResult", requestId, ok: true, exited });
  } catch (_err) {
    postNativeMessage({ type: "exitVideoFullscreenResult", requestId, ok: false, exited: false });
  }
}

async function probeVideo(requestId, preferredUrl) {
  const tab = await resolveTargetTab(preferredUrl);
  if (!tab || typeof tab.id !== "number") {
    postNativeMessage({ type: "probeVideoResult", requestId, hasVideo: false });
    return;
  }
  try {
    const results = await browser.tabs.executeScript(tab.id, {
      allFrames: true,
      matchAboutBlank: true,
      code: PROBE_VIDEO_SCRIPT,
    });
    const best = pickBestResult(results);
    postNativeMessage({
      type: "probeVideoResult",
      requestId,
      browserTabId: tab.id,
      tabUrl: tab.url || preferredUrl,
      hasVideo: Boolean(best && best.hasVideo),
      videoWidth: Number(best && best.videoWidth) || 0,
      videoHeight: Number(best && best.videoHeight) || 0,
      isPortrait: Boolean(best && best.isPortrait),
      isPlaying: Boolean(best && best.isPlaying),
      isMuted: Boolean(best && best.isMuted),
      isLive: Boolean(best && best.isLive),
      isFullscreen: Boolean(best && best.isFullscreen),
      isDrm: Boolean(best && best.isDrm),
      pipRestricted: Boolean(best && best.pipRestricted),
      isShorts: Boolean(best && best.isShorts),
      title: best && typeof best.title === "string" ? best.title : "",
      rectLeft: Number(best && best.rectLeft) || 0,
      rectTop: Number(best && best.rectTop) || 0,
      rectRight: Number(best && best.rectRight) || 0,
      rectBottom: Number(best && best.rectBottom) || 0,
      viewportWidth: Number(best && best.viewportWidth) || 0,
      viewportHeight: Number(best && best.viewportHeight) || 0,
    });
  } catch (_err) {
    postNativeMessage({ type: "probeVideoResult", requestId, hasVideo: false });
  }
}

function observeTab(tabId, frameId) {
  const opts =
    typeof frameId === "number"
      ? { frameId, matchAboutBlank: true, code: OBSERVE_VIDEO_SCRIPT }
      : { allFrames: true, matchAboutBlank: true, code: OBSERVE_VIDEO_SCRIPT };
  browser.tabs.executeScript(tabId, opts).catch(() => {});
}

async function observeVideo(preferredUrl) {
  const tab = await resolveTargetTab(preferredUrl);
  if (!tab || typeof tab.id !== "number") return;
  observeTab(tab.id, null);
}

// Relay event-driven videoState reports from content scripts to native Kotlin.
browser.runtime.onMessage.addListener((msg, sender) => {
  if (!msg || msg.type !== "videoState" || !msg.state || typeof msg.state !== "object") return;
  const tabId = sender && sender.tab && typeof sender.tab.id === "number" ? sender.tab.id : -1;
  const frameId = sender && typeof sender.frameId === "number" ? sender.frameId : 0;
  const state = msg.state;

  // Avoid letting empty background frames overwrite a playing video in the same tab.
  if (tabId >= 0) {
    const prev = tabBestState.get(tabId);
    const now = Date.now();
    const score = Number(state.score) || -1000000;
    if (
      prev &&
      prev.frameId !== frameId &&
      now - prev.ts < 3000 &&
      prev.hasVideo &&
      !state.hasVideo
    ) {
      return;
    }
    if (
      prev &&
      prev.frameId !== frameId &&
      prev.isPlaying &&
      !state.isPlaying &&
      score < prev.score
    ) {
      return;
    }
    tabBestState.set(tabId, {
      frameId,
      score,
      hasVideo: Boolean(state.hasVideo),
      isPlaying: Boolean(state.isPlaying),
      ts: now,
    });
  }

  postNativeMessage({
    type: "videoState",
    browserTabId: tabId,
    tabUrl: (sender && sender.tab && sender.tab.url) || state.url || "",
    hasVideo: Boolean(state.hasVideo),
    videoWidth: Number(state.videoWidth) || 0,
    videoHeight: Number(state.videoHeight) || 0,
    isPortrait: Boolean(state.isPortrait),
    isPlaying: Boolean(state.isPlaying),
    isMuted: Boolean(state.isMuted),
    isLive: Boolean(state.isLive),
    isFullscreen: Boolean(state.isFullscreen),
    isDrm: Boolean(state.isDrm),
    pipRestricted: Boolean(state.pipRestricted),
    isShorts: Boolean(state.isShorts),
    title: typeof state.title === "string" ? state.title : "",
    rectLeft: Number(state.rectLeft) || 0,
    rectTop: Number(state.rectTop) || 0,
    rectRight: Number(state.rectRight) || 0,
    rectBottom: Number(state.rectBottom) || 0,
    viewportWidth: Number(state.viewportWidth) || 0,
    viewportHeight: Number(state.viewportHeight) || 0,
  });
});

if (browser.tabs && browser.tabs.onRemoved) {
  browser.tabs.onRemoved.addListener((tabId) => {
    tabBestState.delete(tabId);
    if (activePipBrowserTabId === tabId) {
      activePipBrowserTabId = null;
    }
  });
}

connectNativePort();
