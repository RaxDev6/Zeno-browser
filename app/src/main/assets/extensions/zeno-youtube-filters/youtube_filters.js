(() => {
  const STYLE_ID = "zeno-youtube-filters-style";
  const HIDDEN_ATTR = "data-zeno-yt-hidden";

  let currentFilters = {
    blockShorts: false,
    blockPlayables: false,
    blockRecommended: false,
    blockDistracting: false,
    blockThumbnails: false,
    blockAutoDubbed: false,
    blockMembersOnly: false,
  };

  function buildCss(f) {
    const rules = [];

    if (f.blockShorts) {
      rules.push(`
        ytm-reel-shelf-renderer,
        ytd-reel-shelf-renderer,
        ytm-pivot-bar-item-renderer:has(a[href*="/shorts"]),
        ytd-guide-entry-renderer:has(a[href*="/shorts"]),
        ytd-mini-guide-entry-renderer:has(a[href*="/shorts"]),
        ytm-shorts-lockup-view-model,
        ytd-rich-section-renderer:has(ytd-rich-shelf-renderer[is-shorts]),
        ytm-rich-section-renderer:has(a[href*="/shorts/"]),
        ytm-video-with-context-renderer:has(a[href*="/shorts/"]),
        ytd-video-renderer:has(a[href*="/shorts/"]),
        ytd-grid-video-renderer:has(a[href*="/shorts/"]),
        ytm-compact-video-renderer:has(a[href*="/shorts/"]),
        ytd-rich-item-renderer:has(a[href*="/shorts/"]),
        grid-shelf-view-model:has(a[href*="/shorts/"]),
        yt-tab-shape[tab-title="Shorts"] {
          display: none !important;
        }
      `);
    }

    if (f.blockPlayables) {
      rules.push(`
        ytm-rich-section-renderer:has(a[href*="/playables"]),
        ytd-rich-section-renderer:has(a[href*="/playables"]),
        ytm-item-section-renderer:has(a[href*="/playables"]),
        ytd-mini-game-card-view-model,
        ytm-mini-game-card-view-model,
        ytd-guide-entry-renderer:has(a[href*="/playables"]),
        a[href^="/playables"] {
          display: none !important;
        }
      `);
    }

    if (f.blockRecommended) {
      rules.push(`
        ytm-related-items-renderer,
        ytm-item-section-renderer[section-identifier="related-items"],
        #related,
        ytd-watch-next-secondary-results-renderer,
        .ytp-endscreen-content,
        .ytp-ce-element,
        .ytm-endscreen-overlay-renderer,
        .ytp-autonav-endscreen-countdown-overlay,
        .ytm-autonav-bar {
          display: none !important;
        }
      `);
    }

    if (f.blockDistracting) {
      rules.push(`
        ytm-comments-entry-point-header-renderer,
        ytm-engagement-panel-section-list-renderer[target-id*="comments"],
        #comments,
        ytd-comments,
        ytm-single-column-watch-next-results-renderer .slim-video-information-content,
        ytm-slim-video-metadata-section-renderer,
        ytd-watch-metadata,
        #top-menu-button,
        ytm-mobile-topbar-renderer .mobile-topbar-header-endpoint,
        ytd-topbar-menu-button-renderer,
        ytm-pivot-bar-renderer,
        ytd-masthead #buttons ytd-button-renderer,
        ytm-upsell-dialog-renderer,
        ytd-popup-container tp-yt-paper-dialog:has(a[href*="accounts.google.com"]) {
          display: none !important;
        }
      `);
    }

    if (f.blockThumbnails) {
      rules.push(`
        ytm-thumbnail-cover,
        .media-item-thumbnail-container,
        .video-thumbnail-container-large,
        .video-thumbnail-container-compact,
        ytd-thumbnail,
        ytm-media-item .media-item-thumbnail-container,
        .yt-thumbnail-view-model,
        .shortsLockupViewModelHostThumbnailContainer {
          display: none !important;
        }
      `);
    }

    rules.push(`[${HIDDEN_ATTR}="1"] { display: none !important; }`);
    return rules.join("\n");
  }

  function applyStyle() {
    let style = document.getElementById(STYLE_ID);
    const anyEnabled = Object.values(currentFilters).some(Boolean);
    if (!anyEnabled) {
      if (style) style.remove();
      clearDynamicHides();
      return;
    }
    if (!style) {
      style = document.createElement("style");
      style.id = STYLE_ID;
      (document.head || document.documentElement).appendChild(style);
    }
    style.textContent = buildCss(currentFilters);
    applyDynamicFilters();
  }

  function clearDynamicHides() {
    document.querySelectorAll(`[${HIDDEN_ATTR}="1"]`).forEach((el) => {
      el.removeAttribute(HIDDEN_ATTR);
    });
  }

  const CARD_SELECTORS = [
    "ytm-video-with-context-renderer",
    "ytm-compact-video-renderer",
    "ytm-media-item",
    "ytd-video-renderer",
    "ytd-rich-item-renderer",
    "ytd-grid-video-renderer",
    "ytd-compact-video-renderer",
  ].join(",");

  function hasTextMatch(el, pattern) {
    const text = (el.textContent || "").toLowerCase();
    return pattern.test(text);
  }

  const AUTO_DUBBED_RE = /\bauto[\s-]?dubbed\b/i;
  const MEMBERS_ONLY_RE = /\bmembers?\s+only\b/i;

  function applyDynamicFilters() {
    const checkAutoDubbed = currentFilters.blockAutoDubbed;
    const checkMembersOnly = currentFilters.blockMembersOnly;
    if (!checkAutoDubbed && !checkMembersOnly) {
      clearDynamicHides();
      return;
    }

    const cards = document.querySelectorAll(CARD_SELECTORS);
    for (const card of cards) {
      let hide = false;
      if (checkAutoDubbed && hasTextMatch(card, AUTO_DUBBED_RE)) {
        hide = true;
      }
      if (!hide && checkMembersOnly && hasTextMatch(card, MEMBERS_ONLY_RE)) {
        hide = true;
      }
      if (hide) {
        card.setAttribute(HIDDEN_ATTR, "1");
      } else if (card.getAttribute(HIDDEN_ATTR) === "1") {
        card.removeAttribute(HIDDEN_ATTR);
      }
    }
  }

  let observerScheduled = false;
  function scheduleDynamicFilters() {
    if (observerScheduled) return;
    if (!currentFilters.blockAutoDubbed && !currentFilters.blockMembersOnly) return;
    observerScheduled = true;
    requestAnimationFrame(() => {
      observerScheduled = false;
      applyDynamicFilters();
    });
  }

  const observer = new MutationObserver(() => {
    if (currentFilters.blockAutoDubbed || currentFilters.blockMembersOnly) {
      scheduleDynamicFilters();
    }
  });

  function startObserver() {
    if (document.documentElement) {
      observer.observe(document.documentElement, { childList: true, subtree: true });
    }
  }

  function setFilters(next) {
    if (!next || typeof next !== "object") return;
    currentFilters = {
      blockShorts: Boolean(next.blockShorts),
      blockPlayables: Boolean(next.blockPlayables),
      blockRecommended: Boolean(next.blockRecommended),
      blockDistracting: Boolean(next.blockDistracting),
      blockThumbnails: Boolean(next.blockThumbnails),
      blockAutoDubbed: Boolean(next.blockAutoDubbed),
      blockMembersOnly: Boolean(next.blockMembersOnly),
    };
    applyStyle();
  }

  browser.runtime.onMessage.addListener((msg) => {
    if (msg && msg.type === "setYoutubeFilters") {
      setFilters(msg.filters);
    }
  });

  browser.runtime.sendMessage({ type: "getYoutubeFilters" }).then((resp) => {
    if (resp && resp.filters) {
      setFilters(resp.filters);
    }
  }).catch(() => {});

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", () => {
      applyStyle();
      startObserver();
    }, { once: true });
  } else {
    applyStyle();
    startObserver();
  }

  window.addEventListener("yt-navigate-finish", () => {
    applyStyle();
  });
})();
