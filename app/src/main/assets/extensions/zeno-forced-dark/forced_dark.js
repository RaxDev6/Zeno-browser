(function () {
  if (window !== window.top || window.__zenoNightModeInitialized) return;
  try {
    const host = (window.location && window.location.hostname || "").toLowerCase();
    const path = (window.location && window.location.pathname || "").toLowerCase();
    if (host === "recaptcha.net" || host.endsWith(".recaptcha.net")) return;
    if ((host === "gstatic.com" || host.endsWith(".gstatic.com")) && path.startsWith("/recaptcha")) return;
    if (/^(?:www\.)?google\.[a-z.]{2,}$/.test(host) && (path.startsWith("/sorry") || path.startsWith("/recaptcha"))) {
      return;
    }
  } catch (_) {}
  window.__zenoNightModeInitialized = true;

  const STYLE_ID = "zeno-forced-dark-style";
  let enabled = false;
  let observer = null;
  let evalTimer = null;
  let listenersAttached = false;

  function parseRgbLuminance(colorStr) {
    if (!colorStr || colorStr.indexOf("rgb") !== 0) return null;
    const m = colorStr.match(/[\d.]+/g);
    if (!m || m.length < 3) return null;
    const r = parseFloat(m[0]);
    const g = parseFloat(m[1]);
    const b = parseFloat(m[2]);
    const a = m.length >= 4 ? parseFloat(m[3]) : 1;
    if (a <= 0.15) return null;
    return (0.299 * r + 0.587 * g + 0.114 * b) / 255;
  }

  function findSurfaceLuminance(el) {
    let cur = el;
    let steps = 0;
    while (cur && steps < 8) {
      try {
        const lum = parseRgbLuminance(window.getComputedStyle(cur).backgroundColor);
        if (lum !== null) return lum;
      } catch (_) {
        return null;
      }
      cur = cur.parentElement;
      steps++;
    }
    return null;
  }

  function pageIsAlreadyDark() {
    const root = document.documentElement;
    if (!root) return false;
    if (root.hasAttribute("dark")) return true;

    try {
      const rootStyle = window.getComputedStyle(root);
      const rootLum = parseRgbLuminance(rootStyle ? rootStyle.backgroundColor : "");
      const bodyLum = document.body
        ? parseRgbLuminance(window.getComputedStyle(document.body).backgroundColor)
        : null;

      let surfaceLum = bodyLum !== null ? bodyLum : rootLum;
      if (surfaceLum === null && document.body) {
        const appContainer = document.querySelector("ytd-app, ytm-app, shreddit-app, main, #app, #root");
        if (appContainer) {
          surfaceLum = findSurfaceLuminance(appContainer);
        }
        if (surfaceLum === null && window.innerWidth > 0 && window.innerHeight > 0) {
          const centerEl = document.elementFromPoint(
            Math.floor(window.innerWidth / 2),
            Math.floor(window.innerHeight / 2),
          );
          if (centerEl) {
            surfaceLum = findSurfaceLuminance(centerEl);
          }
        }
      }

      if (surfaceLum !== null) {
        return surfaceLum < 0.38;
      }

      const scheme = (rootStyle && rootStyle.colorScheme ? rootStyle.colorScheme : "").toLowerCase();
      const prefersDark =
        typeof window.matchMedia === "function" &&
        window.matchMedia("(prefers-color-scheme: dark)").matches;
      if (scheme.indexOf("dark") !== -1 && (scheme.indexOf("light") === -1 || prefersDark)) {
        return true;
      }
    } catch (_) {}
    return false;
  }

  function removeStyle() {
    const existing = document.getElementById(STYLE_ID);
    if (existing && existing.parentNode) {
      existing.parentNode.removeChild(existing);
    }
  }

  function injectStyle() {
    const root = document.documentElement;
    if (!root || document.getElementById(STYLE_ID)) return;

    let needsRootBg = true;
    try {
      const rootLum = parseRgbLuminance(window.getComputedStyle(root).backgroundColor);
      if (rootLum !== null) {
        needsRootBg = false;
      }
    } catch (_) {}

    const style = document.createElement("style");
    style.id = STYLE_ID;
    style.textContent =
      "html { color-scheme: dark !important; " +
      (needsRootBg ? "background-color: #ffffff !important; color: #111111 !important; " : "") +
      "filter: invert(0.92) hue-rotate(180deg) !important; }\n" +
      "img, video, picture, canvas, body [style*='background-image'][style*='url('] { filter: invert(1) hue-rotate(180deg) !important; }\n" +
      "picture img, [style*='background-image'][style*='url('] img, [style*='background-image'][style*='url('] video, [style*='background-image'][style*='url('] canvas, [style*='background-image'][style*='url('] picture, [style*='background-image'][style*='url('] [style*='background-image'][style*='url('] { filter: none !important; }\n" +
      "html:has(:fullscreen), html:has(:-moz-full-screen) { filter: none !important; }\n" +
      ":fullscreen, :-moz-full-screen, :fullscreen video, :-moz-full-screen video { filter: none !important; }";
    (document.head || root).appendChild(style);
  }

  function evaluate() {
    if (!enabled) {
      removeStyle();
      return;
    }
    if (pageIsAlreadyDark()) {
      removeStyle();
    } else {
      injectStyle();
    }
  }

  function scheduleEvaluate() {
    if (!enabled || evalTimer !== null) return;
    evalTimer = setTimeout(() => {
      evalTimer = null;
      evaluate();
    }, 100);
  }

  function startObserver() {
    if (!document.documentElement) return;
    if (!observer) {
      observer = new MutationObserver(scheduleEvaluate);
      observer.observe(document.documentElement, {
        attributes: true,
        attributeFilter: ["style", "class", "data-theme", "data-color-mode", "dark"],
      });
      if (document.body) {
        observer.observe(document.body, {
          attributes: true,
          attributeFilter: ["style", "class", "data-theme", "data-color-mode"],
        });
      }
    }
    if (!listenersAttached) {
      listenersAttached = true;
      window.addEventListener("load", scheduleEvaluate);
      window.addEventListener("pageshow", scheduleEvaluate);
      window.addEventListener("popstate", scheduleEvaluate);
      window.addEventListener("hashchange", scheduleEvaluate);
    }
  }

  function stopObserver() {
    if (observer) {
      observer.disconnect();
      observer = null;
    }
    if (listenersAttached) {
      listenersAttached = false;
      window.removeEventListener("load", scheduleEvaluate);
      window.removeEventListener("pageshow", scheduleEvaluate);
      window.removeEventListener("popstate", scheduleEvaluate);
      window.removeEventListener("hashchange", scheduleEvaluate);
    }
    if (evalTimer !== null) {
      clearTimeout(evalTimer);
      evalTimer = null;
    }
  }

  function setEnabled(next) {
    enabled = !!next;
    if (!enabled) {
      stopObserver();
      removeStyle();
      return;
    }
    if (document.readyState === "loading") {
      document.addEventListener(
        "DOMContentLoaded",
        () => {
          evaluate();
          startObserver();
        },
        { once: true },
      );
    } else {
      evaluate();
      startObserver();
    }
  }

  browser.runtime.onMessage.addListener((msg) => {
    if (msg && msg.type === "setNightMode") {
      setEnabled(msg.enabled);
    }
  });

  browser.runtime
    .sendMessage({ type: "getNightMode" })
    .then((res) => {
      if (res && res.enabled) {
        setEnabled(true);
      }
    })
    .catch(() => {});
})();
