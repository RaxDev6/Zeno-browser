(function () {
  if (window.__zenoSerifInitialized) return;
  window.__zenoSerifInitialized = true;

  const STYLE_ID = "zeno-serif-style";
  let enabled = false;

  function buildCss() {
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
      ":is(body, p, div, span, a, li, dt, dd, blockquote, td, th, label, button, select, option, h1, h2, h3, h4, h5, h6, input, textarea, [contenteditable='true'])" +
      ":not(code):not(pre):not(kbd):not(samp):not(var):not(tt):not(code *):not(pre *)" +
      ":not(.material-icons):not(.material-symbols-outlined):not(.material-symbols-rounded):not(.material-symbols-sharp)" +
      ":not(.fa):not(.fas):not(.far):not(.fab):not([class*='icon']):not([class*='Icon']):not([class*='glyphicon']):not([data-icon]) {" +
      " font-family: 'ZenoSerif', 'Source Serif 4', Georgia, serif !important; }\n" +
      "input, textarea, [contenteditable='true'] { letter-spacing: 0.01em; }\n"
    );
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
    const style = document.createElement("style");
    style.id = STYLE_ID;
    style.textContent = buildCss();
    (document.head || root).appendChild(style);
  }

  function applyState() {
    if (!enabled) {
      removeStyle();
      return;
    }
    injectStyle();
  }

  function setEnabled(next) {
    enabled = !!next;
    applyState();
  }

  browser.runtime.onMessage.addListener((msg) => {
    if (msg && msg.type === "setZenoSerif") {
      setEnabled(msg.enabled);
    }
  });

  browser.runtime
    .sendMessage({ type: "getZenoSerif" })
    .then((res) => {
      if (res && typeof res.enabled === "boolean") {
        setEnabled(res.enabled);
      } else {
        setEnabled(true);
      }
    })
    .catch(() => {
      setEnabled(true);
    });
})();
