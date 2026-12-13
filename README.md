<div align="center">

![Zeno Hero Banner](docs/images/zeno-banner.jpg)

# Zeno Browser for Android

**A calm, sidebar-first Android web browser built on Firefox (GeckoView) and Fenix.**

[![License: MPL 2.0](https://img.shields.io/badge/License-MPL%202.0-orange.svg)](LICENSE)
[![Platform: Android 11+](https://img.shields.io/badge/Android-11%2B%20(API%2030%2B)-3DDC84?logo=android&logoColor=white)](app/build.gradle)
[![Target SDK: 37](https://img.shields.io/badge/Target%20SDK-37-blue)](android-components/.config.yml)
[![Kotlin: 2.4.20](https://img.shields.io/badge/Kotlin-2.4.20-7F52FF?logo=kotlin&logoColor=white)](gradle/libs.versions.toml)
[![GeckoView: 159.0](https://img.shields.io/badge/GeckoView-159.0-FF7139?logo=firefox&logoColor=white)](version.txt)

[Overview](#overview) • [Visual Tour](#visual-tour) • [Fullscreen Experience](#fullscreen-experience) • [Technologies](#technologies--compatibility) • [Contributing](#contributing)

</div>

---

## Overview

**Zeno** (`app.zeno.browser`) brings a calm, workspace-driven browsing model to Android phones, foldables, and tablets. Built on top of Mozilla Fenix, Android Components, and GeckoView, it replaces cluttered tab switchers with an adaptive **Sidebar**, **Spaces**, **Essentials**, **Auto-Sleep**, and encrypted **Zen Sync** with desktop.

### Key Features

- **Adaptive Sidebar Modes**:
  - **Persistent** — Always visible with tab titles (default on tablets `>= 600dp` smallest width; configurable `240dp` / `280dp` / `340dp`).
  - **Collapsed** — Compact vertical icon strip (default on phones and large phones).
  - **Auto-Hide** — Slides in from the left or right edge via handle or gesture.
- **Spaces & Per-Space Accents**: Group tabs into named workspaces with custom icons and 8 curated Material 3 accent palettes (*Ember, Rose, Violet, Blue, Teal, Green, Amber, Slate*) that tint the sidebar and active tab indicator.
- **Essentials & Pinned Folders**: Pin up to **12** global **Essentials** as quick-access tiles, plus per-Space **Pinned Tabs** and collapsible **Folders**.
- **Zen Sync (Desktop ↔ Android)**: End-to-end encrypted sync (`Hawk` + `RecordCrypto`) for Spaces, Pinned Tabs, Folders, and Essentials, plus a **Send to Desktop** queue.
- **Auto-Sleep & Media Controls**: Automatically unloads inactive tabs after `15m`, `30m`, `1h`, or `6h` (never sleeping active, private, or audio-playing tabs). A compact media bar in the sidebar controls background audio/video playback.
- **Search Pop-up & Settings Search**: Typing in the Search Pop-up prioritizes matching open tabs with their Space labels; Zeno settings are indexed directly in Fenix's settings search.
- **Darkest (OLED) & Forced Dark Web Content**: Pure-black OLED theme support plus GeckoView `PreferredColorScheme.Dark` with a built-in WebExtension fallback (`forced-dark@zeno.app`).
- **Backup & Restore**: Export and import Spaces, Pinned Tabs, Folders, Essentials, and Zeno settings to a portable JSON file (`zeno-backup` v1).

---

## Visual Tour

> *Note: The visuals below are clearly labelled conceptual UI mockups generated from Zeno's actual theme tokens, layout dimensions, and component hierarchy.*

### Home Screen

On the Home Screen, `HomeCard` wraps Fenix's home content in a translucent rounded frame (`12dp` default corner radius, configurable `0–24dp`) beside the Sidebar, keeping your wallpaper visible while separating navigation from page content.

<div align="center">
  <img src="docs/images/home-screen-mockup.jpg" alt="Conceptual Mockup of Zeno Home Screen" width="820" />
  <br />
  <sub><em>Conceptual Mockup — Home Screen with translucent rounded HomeCard, search bar, shortcuts, and Sidebar.</em></sub>
</div>

### Main Interface (Persistent Sidebar)

On tablets and wide windows, the Persistent Sidebar organizes **Spaces**, **Essentials**, **Pinned Tabs & Folders**, **Open Tabs** (with sleeping and audio indicators), **Media Controls**, and an optional **Sidebar Address Bar** into one unified column.

<div align="center">
  <img src="docs/images/main-interface-mockup.jpg" alt="Conceptual Mockup of Zeno Main Interface" width="820" />
  <br />
  <sub><em>Conceptual Mockup — Main Interface in Persistent Sidebar mode with rounded page frame.</em></sub>
</div>

### Core Features Overview

<div align="center">
  <img src="docs/images/features-overview.jpg" alt="Conceptual Diagram of Zeno Core Features" width="820" />
  <br />
  <sub><em>Conceptual Diagram — Spaces & Essentials, Zen Sync, Auto-Sleep & Media Controls, and Search Pop-up.</em></sub>
</div>

---

## Fullscreen Experience

Zeno's `SidebarFullScreen` controller handles **Portrait** and **Landscape** fullscreen differently to balance ergonomics with distraction-free media playback:

<div align="center">
  <img src="docs/images/fullscreen-modes.jpg" alt="Conceptual Mockup of Portrait and Landscape Fullscreen Modes" width="820" />
  <br />
  <sub><em>Conceptual Mockup — Portrait experience (left) vs. true edge-to-edge Landscape fullscreen (right).</em></sub>
</div>

| Orientation | Behavior | System Bars & Cutouts |
| :--- | :--- | :--- |
| **Portrait** | Preserves the Sidebar (`Collapsed` or `Auto-Hide`) and the rounded page frame (`12dp` default). | Controlled by **Hide system bars** (`Off`, `Status bar`, or `Both`). Swiping from the top or bottom edge reveals bars transiently (`BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`). |
| **Landscape Fullscreen** | When web/video fullscreen is entered in landscape, Zeno hides the Sidebar, frame gutter, and corner mask so content fills the screen edge-to-edge. | Sets a pure `#000000` decor background, enables `LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS` and `FLAG_LAYOUT_NO_LIMITS`, and hides system bars with swipe-to-reveal. Rotating back to portrait restores the saved window state cleanly. |

---

## Technologies & Compatibility

- **Android Compatibility**: Requires **Android 11+ (API 30+)**, targeting **API 37**.
- **Language & UI**: Kotlin `2.4.20`, Jetpack Compose (`Compose BOM 2026.09.00`), Material 3 (`ZenoTheme`).
- **Browser Engine**: Mozilla GeckoView (`159.0`) & Mozilla Android Components.
- **State & Sync**: Unidirectional Data Flow (`mozilla.components.lib.state.Store`) and encrypted Zen Sync (`Hawk` + `RecordCrypto`).
- **Testing**: JUnit, Robolectric (`testZeno`), AndroidX Test, Espresso, and LeakCanary (debug).

---

## Usage Instructions

1. **First-Run Tour**: On first launch, Zeno presents a 3-step tour covering **Spaces**, **Essentials**, and **Sidebar Modes** (you can replay it anytime from **Zeno Settings**).
2. **Switching Sidebar Modes**: Use the Sidebar menu or **Zeno Settings → Position and size** to switch between `Persistent`, `Collapsed`, and `Auto-Hide`, dock the sidebar `Left` or `Right`, or move the **Address Bar** between the top toolbar and the bottom of the sidebar.
3. **Managing Spaces & Essentials**: Tap or swipe the Space Header/Icon Row to switch Spaces. Long-press any tab to **Pin to Essentials**, **Pin to this Space**, **Mute/Unmute**, or **Send to Desktop** (when Zen Sync is connected).
4. **Keyboard Shortcuts** *(hardware keyboard)*:
   - `Ctrl + Tab` / `Ctrl + Shift + Tab`: Cycle tabs within the current Space.
   - `Alt + Left` / `Alt + Right`: Navigate back and forward in tab history.
5. **Backing Up**: Go to **Zeno Settings → Backup** to export or restore your Spaces, Essentials, and Zeno settings as a JSON file.

---

## Known Issues & Future Improvements

- **Build Resource Requirements**: Building Fenix + Android Components requires substantial RAM and disk space (CI uses 6 GB swap alongside 8 GB RAM and `-Xmx5g`).
- **Release Brand String Rewriting**: Building release variants requires running `./automation/zeno/prepare.sh --release` so `brand-strings.py` replaces upstream Fenix/Iceraven strings with Zeno.
- **Future Scope**: Expanding Zen Sync capabilities, additional sidebar customization presets, and continued upstream GeckoView/Fenix rebase alignment.

---

## Contributing

Contributions are welcome! Please follow the project's guidelines:

- Review the [Code of Conduct](CODE_OF_CONDUCT.md) and [Security Policy](SECURITY.md).
- Keep Zeno-specific code inside `app.zeno.browser` and minimize `ZENO-HOOK` additions in upstream files.
- Open bug reports or feature requests using the templates in [`.github/ISSUE_TEMPLATE/`](.github/ISSUE_TEMPLATE/).
- Ensure `app:testZenoDebugUnitTest --tests 'app.zeno.browser.*'` and `./automation/zeno/test-brand-strings.sh` pass before opening a pull request.

---

## License

Licensed under the **Mozilla Public License Version 2.0 (MPL-2.0)**. See [LICENSE](LICENSE) for full terms.
