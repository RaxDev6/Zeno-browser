(function () {
  if (window.__zenoSerifInitialized) return;

  try {
    const host = (window.location && window.location.hostname || "").toLowerCase();
    const path = (window.location && window.location.pathname || "").toLowerCase();
    if (host === "recaptcha.net" || host.endsWith(".recaptcha.net")) return;
    if ((host === "gstatic.com" || host.endsWith(".gstatic.com")) && path.startsWith("/recaptcha")) return;
    if (/^(?:www\.)?google\.[a-z.]{2,}$/.test(host) && (path.startsWith("/sorry") || path.startsWith("/recaptcha"))) {
      return;
    }
  } catch (_) {}

  window.__zenoSerifInitialized = true;

  const STYLE_ID = "zeno-serif-style";
  let enabled = false;
  let fontKey = "system";
  let customFontDataUrl = null;
  let customFontFormat = "truetype";
  let observer = null;

  const BASE_SELECTOR =
    ":is(body, p, div, span, a, li, dt, dd, blockquote, td, th, label, button, select, option, h1, h2, h3, h4, h5, h6, input, textarea, [contenteditable='true'])" +
    ":not(code):not(pre):not(kbd):not(samp):not(var):not(tt):not(code *):not(pre *)" +
    ":not(math):not(math *):not(.katex):not(.katex *):not(.MathJax):not(.MathJax *)" +
    ":not(.mjx-chtml):not(.mjx-chtml *):not(.mjx-math):not(.mjx-math *):not(mjx-container):not(mjx-container *)" +
    ":not(svg):not(svg *):not([role='img'])" +
    ":not(.material-icons):not(.material-symbols-outlined):not(.material-symbols-rounded):not(.material-symbols-sharp)" +
    ":not(.fa):not(.fas):not(.far):not(.fab):not(.fa-solid):not(.fa-regular):not(.fa-brands):not(.bi):not([class*='fa-'])" +
    ":not([class*='icon']):not([class*='Icon']):not([class*='glyphicon']):not([data-icon])";

  function buildSwishCss() {
    const swishUrl = browser.runtime.getURL("fonts/swish_bold.ttf");
    return (
      "@font-face {" +
      " font-family: 'ZenoSwish';" +
      " src: url('" + swishUrl + "') format('truetype');" +
      " font-weight: 400; font-style: normal; font-display: swap; }\n" +
      "@font-face {" +
      " font-family: 'ZenoSwish';" +
      " src: url('" + swishUrl + "') format('truetype');" +
      " font-weight: 500; font-style: normal; font-display: swap; }\n" +
      "@font-face {" +
      " font-family: 'ZenoSwish';" +
      " src: url('" + swishUrl + "') format('truetype');" +
      " font-weight: 600; font-style: normal; font-display: swap; }\n" +
      "@font-face {" +
      " font-family: 'ZenoSwish';" +
      " src: url('" + swishUrl + "') format('truetype');" +
      " font-weight: 700; font-style: normal; font-display: swap; }\n" +
      BASE_SELECTOR +
      " { font-family: 'ZenoSwish', sans-serif !important; }\n" +
      "input, textarea, [contenteditable='true'] { letter-spacing: 0.01em; }\n"
    );
  }

  function buildSwishRegularCss() {
    const swishUrl = browser.runtime.getURL("fonts/swish_regular.ttf");
    return (
      "@font-face {" +
      " font-family: 'ZenoSwishRegular';" +
      " src: url('" + swishUrl + "') format('truetype');" +
      " font-weight: 400; font-style: normal; font-display: swap; }\n" +
      "@font-face {" +
      " font-family: 'ZenoSwishRegular';" +
      " src: url('" + swishUrl + "') format('truetype');" +
      " font-weight: 500; font-style: normal; font-display: swap; }\n" +
      "@font-face {" +
      " font-family: 'ZenoSwishRegular';" +
      " src: url('" + swishUrl + "') format('truetype');" +
      " font-weight: 600; font-style: normal; font-display: swap; }\n" +
      "@font-face {" +
      " font-family: 'ZenoSwishRegular';" +
      " src: url('" + swishUrl + "') format('truetype');" +
      " font-weight: 700; font-style: normal; font-display: swap; }\n" +
      BASE_SELECTOR +
      " { font-family: 'ZenoSwishRegular', sans-serif !important; }\n" +
      "input, textarea, [contenteditable='true'] { letter-spacing: 0.01em; }\n"
    );
  }

  function buildSerifCss() {
    const regularUrl = browser.runtime.getURL("fonts/newsreader_regular.ttf");
    const mediumUrl = browser.runtime.getURL("fonts/newsreader_medium.ttf");
    const semiboldUrl = browser.runtime.getURL("fonts/newsreader_semibold.ttf");
    const boldUrl = browser.runtime.getURL("fonts/newsreader_bold.ttf");
    const italicUrl = browser.runtime.getURL("fonts/newsreader_italic.ttf");
    const boldItalicUrl = browser.runtime.getURL("fonts/newsreader_bold_italic.ttf");

    return (
      "@font-face {" +
      " font-family: 'ZenoSerif';" +
      " src: url('" + regularUrl + "') format('truetype');" +
      " font-weight: 400; font-style: normal; font-display: swap; }\n" +
      "@font-face {" +
      " font-family: 'ZenoSerif';" +
      " src: url('" + italicUrl + "') format('truetype');" +
      " font-weight: 400; font-style: italic; font-display: swap; }\n" +
      "@font-face {" +
      " font-family: 'ZenoSerif';" +
      " src: url('" + mediumUrl + "') format('truetype');" +
      " font-weight: 500; font-style: normal; font-display: swap; }\n" +
      "@font-face {" +
      " font-family: 'ZenoSerif';" +
      " src: url('" + semiboldUrl + "') format('truetype');" +
      " font-weight: 600; font-style: normal; font-display: swap; }\n" +
      "@font-face {" +
      " font-family: 'ZenoSerif';" +
      " src: url('" + boldUrl + "') format('truetype');" +
      " font-weight: 700; font-style: normal; font-display: swap; }\n" +
      "@font-face {" +
      " font-family: 'ZenoSerif';" +
      " src: url('" + boldItalicUrl + "') format('truetype');" +
      " font-weight: 700; font-style: italic; font-display: swap; }\n" +
      BASE_SELECTOR +
      " { font-family: 'ZenoSerif', 'Source Serif 4', Georgia, serif !important; }\n" +
      "input, textarea, [contenteditable='true'] { letter-spacing: 0.01em; }\n"
    );
  }

  function buildCustomCss(dataUrl, format) {
    if (!dataUrl) return null;
    const fmt = format === "opentype" ? "opentype" : "truetype";
    return (
      "@font-face {" +
      " font-family: 'ZenoCustom';" +
      " src: url('" + dataUrl + "') format('" + fmt + "');" +
      " font-weight: 400; font-style: normal; font-display: swap; }\n" +
      "@font-face {" +
      " font-family: 'ZenoCustom';" +
      " src: url('" + dataUrl + "') format('" + fmt + "');" +
      " font-weight: 500; font-style: normal; font-display: swap; }\n" +
      "@font-face {" +
      " font-family: 'ZenoCustom';" +
      " src: url('" + dataUrl + "') format('" + fmt + "');" +
      " font-weight: 600; font-style: normal; font-display: swap; }\n" +
      "@font-face {" +
      " font-family: 'ZenoCustom';" +
      " src: url('" + dataUrl + "') format('" + fmt + "');" +
      " font-weight: 700; font-style: normal; font-display: swap; }\n" +
      BASE_SELECTOR +
      " { font-family: 'ZenoCustom', sans-serif !important; }\n" +
      "input, textarea, [contenteditable='true'] { letter-spacing: 0.01em; }\n"
    );
  }

  function buildCss(font) {
    if (!font || font === "system") return null;
    if (font.startsWith("custom_")) return buildCustomCss(customFontDataUrl, customFontFormat);
    if (font === "swish_regular") return buildSwishRegularCss();
    if (font === "anthropic" || font === "serif") return buildSerifCss();
    return buildSwishCss();
  }

  function stopObserver() {
    if (observer) {
      observer.disconnect();
      observer = null;
    }
  }

  function startObserver() {
    if (observer || !document.documentElement) return;
    observer = new MutationObserver(() => {
      if (!enabled || fontKey === "system") return;
      if (!document.getElementById(STYLE_ID)) {
        injectStyle();
      }
    });
    observer.observe(document.documentElement, { childList: true, subtree: false });
  }

  function removeStyle() {
    stopObserver();
    const existing = document.getElementById(STYLE_ID);
    if (existing && existing.parentNode) {
      existing.parentNode.removeChild(existing);
    }
  }

  function injectStyle() {
    const root = document.documentElement;
    if (!root) return;
    const css = buildCss(fontKey);
    if (!css) {
      removeStyle();
      return;
    }
    let style = document.getElementById(STYLE_ID);
    if (!style) {
      style = document.createElement("style");
      style.id = STYLE_ID;
      (document.head || root).appendChild(style);
    }
    if (style.textContent !== css) {
      style.textContent = css;
    }
    startObserver();
  }

  function applyState() {
    if (!enabled || fontKey === "system") {
      removeStyle();
      return;
    }
    injectStyle();
  }

  function setState(nextEnabled, nextFont, nextDataUrl, nextFormat) {
    if (typeof nextFont === "string" && nextFont.length > 0) {
      fontKey = nextFont;
    }
    if (typeof nextDataUrl === "string" && nextDataUrl.length > 0) {
      customFontDataUrl = nextDataUrl;
      customFontFormat = typeof nextFormat === "string" ? nextFormat : "truetype";
    } else if (!fontKey.startsWith("custom_")) {
      customFontDataUrl = null;
      customFontFormat = "truetype";
    }
    enabled = !!nextEnabled && fontKey !== "system";
    applyState();
  }

  browser.runtime.onMessage.addListener((msg) => {
    if (msg && msg.type === "setZenoSerif") {
      setState(msg.enabled, msg.font, msg.customFontDataUrl, msg.customFontFormat);
    }
  });

  browser.runtime
    .sendMessage({ type: "getZenoSerif" })
    .then((res) => {
      if (res && typeof res.font === "string") {
        setState(res.enabled, res.font, res.customFontDataUrl, res.customFontFormat);
      } else {
        setState(false, "system", null, null);
      }
    })
    .catch(() => {
      setState(false, "system", null, null);
    });
})();
