(function () {
  if (window.__zenoSerifInitialized) return;
  window.__zenoSerifInitialized = true;

  const STYLE_ID = "zeno-serif-style";
  let enabled = false;
  let fontKey = "swish";

  const BASE_SELECTOR =
    ":is(body, p, div, span, a, li, dt, dd, blockquote, td, th, label, button, select, option, h1, h2, h3, h4, h5, h6, input, textarea, [contenteditable='true'])" +
    ":not(code):not(pre):not(kbd):not(samp):not(var):not(tt):not(code *):not(pre *)" +
    ":not(.material-icons):not(.material-symbols-outlined):not(.material-symbols-rounded):not(.material-symbols-sharp)" +
    ":not(.fa):not(.fas):not(.far):not(.fab):not([class*='icon']):not([class*='Icon']):not([class*='glyphicon']):not([data-icon])";

  function buildSwishCss() {
    const swishUrl = browser.runtime.getURL("fonts/swish_regular.ttf");
    return (
      "@font-face {" +
      " font-family: 'ZenoSwish';" +
      " src: url('" + swishUrl + "') format('truetype');" +
      " font-weight: 400; font-style: normal; font-display: swap; }\n" +
      BASE_SELECTOR +
      " { font-family: 'ZenoSwish', sans-serif !important; }\n" +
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

  function buildSmallCapsCss() {
    return (
      ":is(h1, h2, h3, h4, h5, h6, label, button, nav a)" +
      ":not(code):not(pre):not(.material-icons):not([class*='icon']):not([class*='Icon']) {" +
      " font-variant-caps: small-caps; font-feature-settings: 'smcp'; }\n"
    );
  }

  function buildCss(font) {
    if (font === "system") return null;
    if (font === "anthropic" || font === "serif") return buildSerifCss();
    if (font === "small_caps") return buildSmallCapsCss();
    return buildSwishCss();
  }

  function removeStyle() {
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
  }

  function applyState() {
    if (!enabled || fontKey === "system") {
      removeStyle();
      return;
    }
    injectStyle();
  }

  function setState(nextEnabled, nextFont) {
    enabled = !!nextEnabled;
    if (typeof nextFont === "string" && nextFont.length > 0) {
      fontKey = nextFont;
    }
    applyState();
  }

  browser.runtime.onMessage.addListener((msg) => {
    if (msg && msg.type === "setZenoSerif") {
      setState(msg.enabled, msg.font);
    }
  });

  browser.runtime
    .sendMessage({ type: "getZenoSerif" })
    .then((res) => {
      if (res && typeof res.enabled === "boolean") {
        setState(res.enabled, res.font);
      } else {
        setState(true, "swish");
      }
    })
    .catch(() => {
      setState(true, "swish");
    });
})();
