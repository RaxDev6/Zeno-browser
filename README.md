<div align="center">

<img src="docs/images/zeno-logo.png" alt="Zeno Logo" width="88" />

# Zeno Browser for Android

**A calm, sidebar-first Android browser crafted with Material 3 Expressive & powered by GeckoView.**

<br />

<img src="docs/images/zeno-material-hero.jpg" alt="Zeno Browser Material 3 Expressive Hero Banner" width="100%" />

<br /><br />

[![License: MPL 2.0](https://img.shields.io/badge/License-MPL--2.0-FF7043?style=for-the-badge&logo=mozilla&logoColor=white)](LICENSE)
[![Platform: Android 11+](https://img.shields.io/badge/Android-11%2B%20(API%2030%2B)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](app/build.gradle)
[![Target SDK: 37](https://img.shields.io/badge/Target%20SDK-37-7C4DFF?style=for-the-badge)](android-components/.config.yml)
[![Kotlin: 2.4.20](https://img.shields.io/badge/Kotlin-2.4.20-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)](gradle/libs.versions.toml)
[![GeckoView: 159.0](https://img.shields.io/badge/GeckoView-159.0-FF7139?style=for-the-badge&logo=firefox&logoColor=white)](version.txt)

<p align="center">
  <a href="#-feature-bento"><strong>Features</strong></a> &nbsp;•&nbsp;
  <a href="#-visual-tour"><strong>Visual Tour</strong></a> &nbsp;•&nbsp;
  <a href="#-media--fullscreen"><strong>Media & Fullscreen</strong></a> &nbsp;•&nbsp;
  <a href="#-customization--typography"><strong>Customization</strong></a> &nbsp;•&nbsp;
  <a href="#-architecture"><strong>Tech Stack</strong></a> &nbsp;•&nbsp;
  <a href="#-contributing"><strong>Contributing</strong></a>
</p>

</div>

---

## ✨ Why Zeno?

**Zeno** (`app.zeno.browser`) reimagines mobile browsing for phones, foldables, and tablets. Instead of buried tab trays and noisy chrome, Zeno puts your workspaces, essentials, media controls, and navigation into a fluid **Material 3 adaptive Sidebar** backed by Mozilla **GeckoView** and **Fenix**.

> **Calm by design. Powerful under the hood.**
> No bloat, no cluttered toolbars — just smooth motion, OLED-ready surfaces, built-in privacy extensions, and deep per-Space customization.

---

## 🎨 Feature Bento

<div align="center">
  <img src="docs/images/zeno-bento-features.jpg" alt="Zeno Browser Material 3 Feature Bento Grid" width="100%" />
</div>

<br />

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>🧭 Adaptive Sidebar & Spaces</h3>
      Switch seamlessly between <b>Persistent</b> (tablet/foldable), <b>Collapsed</b> (compact icon strip), and <b>Auto-Hide</b> (edge handle with custom placement). Organize tabs into named <b>Spaces</b> with custom icons and 8 curated Material 3 accent palettes: <i>Ember, Rose, Violet, Blue, Teal, Green, Amber, Slate</i>.
    </td>
    <td width="50%" valign="top">
      <h3>⚡ Built-In Playback Speed & PiP</h3>
      Control video & audio playback speed globally or per-site directly from Zeno's built-in <b>SpeedController</b> (`zeno-playback-speed` extension). Enter distraction-free <b>Picture-in-Picture</b> with automatic sidebar hiding and clean video-only framing.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>🛡️ Privacy & uBlock Origin</h3>
      Ships with full <b>uBlock Origin</b> support (including private browsing), GeckoView tracking protection, and a clean Google Search sanitizer with fallback handling when needed.
    </td>
    <td width="50%" valign="top">
      <h3>🌙 Darkest OLED & Forced Dark</h3>
      True `#000000` OLED dark surfaces paired with GeckoView `PreferredColorScheme.Dark` and Zeno's built-in <b>Forced Dark</b> WebExtension (`zeno-forced-dark`) for websites without native dark themes.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>🔤 Custom Typography</h3>
      Choose between clean sans-serif, <b>SWISH</b> (Regular & Bold), and <b>Newsreader Serif</b> — applied cohesively across both the browser UI and web pages via the `zeno-serif` extension.
    </td>
    <td width="50%" valign="top">
      <h3>☁️ Zen Sync & Portable Backup</h3>
      End-to-end encrypted sync (`Hawk` + `RecordCrypto`) for Spaces, Pinned Tabs, Folders, and Essentials, plus one-tap <b>JSON Backup & Restore</b> (`zeno-backup` v1) for everything you configure.
    </td>
  </tr>
</table>

---

## 🌟 Feature Spotlights

### Adaptive Sidebar & Spaces

Seamlessly adapt between a compact vertical icon rail on phones and an expanded workspace sidebar on tablets & foldables, with **Essentials**, organized **Tab Groups**, and **8 curated Material 3 accent palettes**.

<div align="center">
  <img src="docs/images/zeno-feature-spaces.jpg" alt="Zeno Adaptive Sidebar and Spaces Showcase" width="100%" />
</div>

### Playback Speed Engine & Clean Picture-in-Picture

Dial in global or per-site playback speed with Zeno's floating **SpeedController** (`1.0x`, `1.5x`, `2.0x` and custom presets), then pop any video into a distraction-free **Picture-in-Picture** mini player.

<div align="center">
  <img src="docs/images/zeno-feature-media.jpg" alt="Zeno Playback Speed and PiP Showcase" width="100%" />
</div>

### Privacy Shield, OLED Forced Dark & Custom Typography

Browse ad-free with **uBlock Origin**, save battery on pure-black `#000000` OLED screens with **Forced Dark**, and personalize both the UI and web pages with **SWISH** & **Newsreader Serif**.

<div align="center">
  <img src="docs/images/zeno-feature-privacy-typography.jpg" alt="Zeno Privacy, OLED Dark and Typography Showcase" width="100%" />
</div>

---

## 📱 Visual Tour

> *Note: UI previews below illustrate Zeno's actual Material 3 design tokens, rounded frame geometry, and adaptive sidebar hierarchy.*

### 🏠 Minimal Home Screen & Rounded Card Frame

`HomeCard` wraps the home experience in a translucent rounded surface (`12dp` default, customizable `0–24dp`) next to the Sidebar, keeping your wallpaper subtle and your shortcuts, search bar, and news feed effortlessly reachable.

<div align="center">
  <img src="docs/images/home-screen-mockup.jpg" alt="Zeno Home Screen Mockup" width="840" />
  <br />
  <sub><em>Home Screen — translucent rounded HomeCard, quick shortcuts, search bar, and adaptive Sidebar.</em></sub>
</div>

### 🗂️ Main Interface — Persistent Sidebar

On tablets and wide screens, the **Persistent Sidebar** unifies **Spaces**, **Essentials** (up to 12 quick-access tiles), **Pinned Tabs & Folders**, **Open Tabs** (with sleeping & audio badges), **Media Controls**, and an optional **Sidebar Address Bar**.

<div align="center">
  <img src="docs/images/main-interface-mockup.jpg" alt="Zeno Main Interface Mockup" width="840" />
  <br />
  <sub><em>Main Interface — Persistent Sidebar mode with rounded page frame and Space accents.</em></sub>
</div>

### 🧩 Core Capabilities Overview

<div align="center">
  <img src="docs/images/features-overview.jpg" alt="Zeno Core Features Diagram" width="840" />
  <br />
  <sub><em>Architecture of Spaces, Essentials, Zen Sync, Auto-Sleep, Media Controls, and Search Pop-up.</em></sub>
</div>

---

## 🎬 Media & Fullscreen

Zeno's `SidebarFullScreen` controller adapts gracefully between **Portrait** and **Landscape** fullscreen so browsing stays ergonomic and video playback stays edge-to-edge:

<div align="center">
  <img src="docs/images/fullscreen-modes.jpg" alt="Portrait vs Landscape Fullscreen Modes" width="840" />
  <br />
  <sub><em>Portrait browsing with rounded frame (left) vs. true edge-to-edge Landscape fullscreen (right).</em></sub>
</div>

| Mode | Layout Behavior | System Bars & Cutouts |
| :--- | :--- | :--- |
| **Portrait** | Keeps the Sidebar (`Collapsed` or `Auto-Hide`) and rounded frame (`12dp` default). | Configurable **Hide system bars** (`Off`, `Status bar`, `Both`) with swipe-to-reveal. |
| **Landscape Fullscreen** | Hides the Sidebar, gutter, and corner mask so media fills the display. | Pure `#000000` background, `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS`, and `FLAG_LAYOUT_NO_LIMITS`. Rotating back restores state cleanly. |

---

## ⚙️ Customization & Typography

- **Customizable Sidebar Handle**: Adjust handle side, size, visibility, and swipe sensitivity.
- **Drag-and-Reorder Menu**: Tailor the main browser menu to keep only the actions you actually use.
- **Auto-Sleep**: Automatically unload inactive tabs after `15m`, `30m`, `1h`, or `6h` (never sleeps active, private, or audio-playing tabs).
- **App Icon Variants**: Switch between curated Zeno launcher icon themes right from settings.
- **Custom Fonts**: Built-in **SWISH** (Bold & Regular) and **Newsreader Serif** applied cleanly across UI and web content.
- **Keyboard Shortcuts**:
  - `Ctrl + Tab` / `Ctrl + Shift + Tab` — Cycle tabs within the current Space.
  - `Alt + Left` / `Alt + Right` — Navigate back and forward.

---

## 🏗️ Architecture & Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Engine** | Mozilla GeckoView (`159.0`) & Android Components |
| **UI & Design** | Jetpack Compose, Material 3 (`ZenoTheme`), `SidebarMotion` |
| **Language** | Kotlin `2.4.20` |
| **Compatibility** | Android 11+ (`minSdk 30`, `targetSdk 37`) |
| **State Management** | Unidirectional Data Flow (`mozilla.components.lib.state.Store`) |
| **Built-in Extensions** | `zeno-playback-speed`, `zeno-pip-fullscreen`, `zeno-forced-dark`, `zeno-serif`, uBlock Origin |
| **Size Optimizations** | R8 `minifyEnabled`, `shrinkResources`, ABI splits (`armeabi-v7a`, `arm64-v8a`, `x86_64`), legacy compressed JNI packaging |

---

## 🚀 Quick Start

1. **First-Run Tour**: Walk through the 3-step onboarding for **Spaces**, **Essentials**, and **Sidebar Modes** (replayable anytime in Zeno Settings).
2. **Choose Your Sidebar**: Open **Zeno Settings → Position and size** to switch between `Persistent`, `Collapsed`, and `Auto-Hide`, dock left or right, or move the address bar.
3. **Set Up Extensions**: Manage uBlock Origin and recommended video/privacy extensions directly from the Extensions menu.
4. **Back Up Anytime**: Export your Spaces, Essentials, and preferences to JSON under **Zeno Settings → Backup**.

---

## 🤝 Contributing

Contributions are welcome!

- Read our [Code of Conduct](CODE_OF_CONDUCT.md) and [Security Policy](SECURITY.md).
- Keep Zeno-specific code inside `app.zeno.browser` and minimize `ZENO-HOOK` additions in upstream Fenix files.
- Use the templates in [`.github/ISSUE_TEMPLATE/`](.github/ISSUE_TEMPLATE/) for bugs and feature requests.

---

<div align="center">

Licensed under the **Mozilla Public License Version 2.0 (MPL-2.0)** · See [LICENSE](LICENSE) for details.

<sub>Crafted with care for calm, distraction-free browsing on Android.</sub>

</div>
