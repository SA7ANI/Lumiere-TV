<div align="center">

<img src="screenshots/v6-spotlight.webp" alt="Lumiere TV Spotlight with full-bleed film artwork above a floating Cinema Dock" width="100%">

<br>

# Lumiere TV

**A cinema-first Android TV home screen built for the big screen.**<br>
No ads, no tracking, no accounts — just your films, shows, Live TV, and apps.

<br>

[![Download Latest APK](https://img.shields.io/github/v/release/SA7ANI/Lumiere-TV?style=for-the-badge&label=Latest%20Release&color=E8B47B&labelColor=0D1117)](https://github.com/SA7ANI/Lumiere-TV/releases/latest)
[![Total Downloads](https://img.shields.io/github/downloads/SA7ANI/Lumiere-TV/total?style=for-the-badge&label=APK%20Downloads&color=38BDF8&labelColor=0D1117)](https://github.com/SA7ANI/Lumiere-TV/releases)
[![Android TV 7.1+](https://img.shields.io/badge/Android%20TV-7.1%2B%20(API%2025%2B)-34D399?style=for-the-badge&labelColor=0D1117)](#what-works-on-each-tv)
[![License: GPL-3.0](https://img.shields.io/github/license/SA7ANI/Lumiere-TV?style=for-the-badge&color=94A3B8&labelColor=0D1117)](LICENSE)
[![GitHub Stars](https://img.shields.io/github/stars/SA7ANI/Lumiere-TV?style=for-the-badge&color=FBBF24&labelColor=0D1117)](https://github.com/SA7ANI/Lumiere-TV/stargazers)

<br>

[**Download `LumiereTV-v1.3.8-Android-TV.apk`**](https://github.com/SA7ANI/Lumiere-TV/releases/latest)

<sub>
  <a href="https://raw.githubusercontent.com/SA7ANI/Lumiere-TV/main/screenshots/lumiere-1.6.0.mp4">Watch 1-min Demo</a> &nbsp;·&nbsp;
  <a href="#install">Quick Setup</a> &nbsp;·&nbsp;
  <a href="#what-you-get">Features</a> &nbsp;·&nbsp;
  <a href="#what-works-on-each-tv">Device Support</a> &nbsp;·&nbsp;
  <a href="CHANGELOG.md">Changelog</a> &nbsp;·&nbsp;
  <a href="docs/help-and-privacy.md#privacy">Privacy</a>
</sub>

</div>

---

## Why Lumiere TV?

Lumiere TV turns Android TV 7.1+ (API 25+), Google TV, Fire TV, and NVIDIA Shield into a calm, responsive cinema interface. Full-bleed film and series artwork fills the screen while your pinned apps sit cleanly in a floating **Cinema Dock**.

> Lumiere TV is a metadata & launcher experience — it hosts no video. Press **OK** on any title to view its details and launch it directly in **[Nuvio](https://nuvio.tv)**, **Stremio**, or your preferred player. A free [TMDB API key](https://www.themoviedb.org/settings/api) powers the artwork and metadata.

### Highlights

| | Feature | What it gives you |
|---|---|---|
| **Glass** | **Liquid Glass & 4 Finishes** | Real-time refracting **Liquid Glass** (with a Clear-to-Tinted slider), **Frost**, **Crystal**, and **Basalt**, plus 8 themes and artwork-adaptive colours |
| **Dock** | **Cinema Dock & Control Center** | Icons or Banners dock in Pill, Rounded, or Square shapes (4–10 apps), paired with a Bento Control Center, live RAM HUD, and User Selector |
| **OTT** | **22+ Services & Indian OTTs** | Browse Netflix, Prime, JioHotstar, SonyLIV, ZEE5, Sun NXT, Hoichoi, MX Player, Lionsgate Play, and more with dynamic region-based ordering |
| **Live** | **Live TV Guide & XMLTV EPG** | Built-in public channels, M3U/M3U8 playlists, external XMLTV EPG support, Stremio add-ons, muted dock previews, and universal favourites |
| **Play** | **Nuvio & Stremio Integration** | Direct title launching into Nuvio (and forks) or Stremio, Continue watching sync, and up to 3 custom add-on lists on Home |
| **Speed** | **Built for Low-End TVs** | Hardware-cached glass layers and low-RAM fast paths tuned for Fire TV Sticks (including 1st Gen API 25) and older Android TV boxes |

<br>

<p align="center">
  <img src="screenshots/v8-browse.jpg" alt="One shelf at a time on Lumiere TV with Dune: Part Two filling the screen" width="100%">
  <br>
  <b>One shelf at a time.</b><br>
  <sub>Pause on <i>Dune: Part Two</i> and its artwork fills the screen.</sub>
</p>

<br>

<p align="center">
  <img src="screenshots/v6-details.jpg" alt="Details page for Dune: Part Two showing cast, collection, and recommendations" width="100%">
  <br>
  <b>Deep title pages.</b><br>
  <sub>Select a director or actor above the title to jump straight into their filmography.</sub>
</p>

---

<a id="install"></a>
## Set up your TV

Lumiere follows your TV's language (**English, Dutch, French, German, Italian, Spanish, Portuguese (Brazil), and Polish**).

<a id="on-the-tv-recommended"></a>

1. **Install:** Download `LumiereTV.apk` from the [latest release](https://github.com/SA7ANI/Lumiere-TV/releases/latest) and install it on your TV (or run `adb install -r LumiereTV.apk`).
2. **Add TMDB key:** Open **Lumiere TV** → **Open setup checklist**. Scan the QR code with a phone on the same Wi-Fi to paste your free [TMDB API key](https://www.themoviedb.org/settings/api), type it on the TV, or [set up from a computer](docs/help-and-privacy.md#install-from-a-computer).
3. **Permissions (optional):** Set Lumiere as your **Default home app**, enable **Lumiere TV button** in Accessibility, and allow **Continue watching access**. You can revisit this anytime in **Settings → Backup & updates → Setup checklist**.
4. **Ambient mode:** Off by default. Pick an idle delay under **Settings → Home & ambient → Ambient mode after**.

> [!NOTE]
> **Android 13+ Home button:** Android restricts the Home button for sideloaded launchers. If your TV has **Wireless debugging**, choose **With your phone** in the checklist to unlock it without a PC ([how it works](docs/help-and-privacy.md#unlock-the-home-button-with-your-phone)).
> **Stock Fire TV:** Open Lumiere from **Your Apps & Channels** (Amazon keeps the Home button). [Device help & recovery](docs/help-and-privacy.md#troubleshooting).

**Want to revert?** On Google TV or Android TV, use **Settings → Device & remote → Uninstall Lumiere**. On Fire TV, uninstall from the TV's app settings.

<a id="what-works-on-each-tv"></a>
<details>
<summary><b>Device compatibility matrix (Android TV, Google TV, Shield &amp; Fire TV)</b></summary>

<br>

| Capability | Android TV &amp; Shield | Google TV | Fire TV |
|---|---|---|---|
| Home, Search, Live TV, Profiles, Settings | Yes | Yes | Yes (opened as an app) |
| All 8 UI languages | Yes | Yes | Yes |
| Home button opens Lumiere | Yes *(Android 13+: unlock once via phone)* | Yes *(Android 13+: unlock once via phone)* | No (Amazon keeps Home button) |
| Custom remote button mapping | Yes | Yes | Via ADB only (see below) |
| Turn off, Sleep timer &amp; Bedtime | Yes *(with Accessibility or Network ADB)* | Yes *(with Accessibility)* | Via ADB only (see below) |
| Ambient as TV screensaver | Yes (**Lumiere Ambient**) | Yes *(via Network ADB or PC)* | No (in-app Ambient only) |

**Fire TV (advanced ADB setup):** Fire TV's Settings UI hides Lumiere's **Home button** accessibility service, but ADB can enable it (allowing **Remote buttons**; tested on Fire TV Stick 4K, Fire OS 8). Check existing services first:

```bash
adb shell settings get secure enabled_accessibility_services
adb shell settings get secure accessibility_enabled
```

- If the first command prints an existing service (e.g. a screen reader), prepend/append it with `:`:
  `adb shell settings put secure enabled_accessibility_services FIRST_ANSWER:com.lumiere.tv/com.lumiere.tv.HomeButtonService`
- If it prints `null` or empty:

```bash
adb shell settings put secure enabled_accessibility_services com.lumiere.tv/com.lumiere.tv.HomeButtonService
adb shell settings put secure accessibility_enabled 1
```

To undo, restore the original values (or `adb shell settings delete secure ...` if they were `null`/empty).

</details>

---

<a id="what-you-get"></a>
## Make it yours

Open **Settings → Backup & updates → Phone setup & backup (QR)** and scan the code on your phone to paste links, upload wallpapers/avatars, or restore backups over local Wi-Fi.

<a id="live-tv-optional"></a>
<details>
<summary><b>Live TV, M3U playlists &amp; XMLTV EPG</b></summary>

Open **Settings → Apps & Live TV → Open TV guide** and pick a country to browse public channels with zero server setup.

- **Dock live preview:** Pause on **Live TV** in the Cinema Dock for a muted preview; press **OK** to jump straight in. While watching, press **OK** for the channel switcher or **Back** for the full guide. Hold **OK** on any channel to add it to universal favourites or switch streams.
- **M3U / M3U8 + XMLTV EPG:** On the phone setup page, open **Advanced (Live TV & NextDNS)**, paste your **My playlist** link and optional **Guide (XMLTV) link**, and save. Select **My playlist** in the guide's country picker.
- **Stremio TV add-ons:** Paste any Stremio-compatible `manifest.json` link under **Add-ons** on the phone page to add its channels to the TV guide (also supports external XMLTV EPG).
- **Use another IPTV app:** Set **Settings → Apps & Live TV → Live TV opens** to launch Nuvio or your own IPTV app from the Live TV tile.
- **Self-hosted [Live TV add-on](livetv-addon/README.md):** Configure the **Live TV add-on URL** on the phone page and optionally install it into Nuvio via **Settings → Apps & Live TV → Install Live TV in Nuvio**.

[Full Live TV guide](docs/features.md#live-tv-optional)

</details>

<details>
<summary><b>Watchlist, custom add-on lists &amp; household profiles</b></summary>

- **Watchlist & Add-on Lists:** Save any title with **+ Watchlist**, or paste Stremio-compatible `manifest.json` URLs on the phone page and pick up to 3 lists under **Settings → Spotlight & feeds → Lists from add-ons**. On Home, select **OK to switch** at the start of the shelf to cycle between your lists, Watchlist, and For you.
- **Household Profiles:** Add profiles under **Settings → Profiles** with initials, 24 built-in avatars, or uploaded phone photos. Enable **Ask who's watching on wake** for a family picker at startup. Each profile keeps its own Watchlist, For you picks, Continue watching, Live TV favourites, theme, and content language.

<p align="center">
  <img src="screenshots/v5-profiles.png" alt="Who's watching? profile picker on Lumiere TV" width="100%">
</p>

</details>

<details>
<summary><b>Cinema Dock, Liquid Glass finishes, themes &amp; wallpapers</b></summary>

- **Cinema Dock (**Settings → Cinema Dock**):** Switch between **Icons** and **Banners**, choose **Pill**, **Rounded**, or **Square** shapes with concentric app icons and focus rings, adjust **Dock icon size**, **Dock divider**, **Pinned apps in dock** (4–10), **Auto-hide dock when idle**, **Dock hint caption**, and **One shelf at a time** (or switch back to Classic layout).
- **4 Material Finishes (**Settings → Look & feel**):** **Liquid Glass** (with a **Clear to Tinted** slider), **Frost**, **Crystal**, and **Basalt**.
- **Themes & Motion:** Pick from 8 glass themes, enable **Colours from artwork** to adapt glass tint dynamically, or enable **Reduced motion** for instant transitions.
- **Interface Size:** Choose **Compact**, **Normal**, or **Large** under **Home & ambient → Interface size**.
- **Custom Wallpapers & Icon Packs:** Upload up to 20 wallpapers from your phone or apply Android icon packs and custom tile icons (including Live TV, All apps, and Settings).

[More ways to personalise Home](docs/features.md#look-and-feel)

</details>

---

<a id="movie-night"></a>
## Movie night

<details>
<summary><b>Voice Search &amp; 22+ streaming catalogues</b></summary>

- **Search:** Search by voice or keyboard for films, series, actors, directors, or installed apps.
- **Streaming Services:** Browse 22+ catalogues (including Netflix, Prime Video, Apple TV+, Disney+, JioHotstar, SonyLIV, ZEE5, Sun NXT, Hoichoi, MX Player, Lionsgate Play, and more) with dynamic region-based ordering. Hold **OK** on a service to pin or hide it.
- **Rich Details:** Trailers, age ratings, release dates, next episode air dates, and collection groupings.

</details>

<details>
<summary><b>Spotlight tuning, languages &amp; regions</b></summary>

- **Spotlight & feeds:** Filter by films, series, or both; set a minimum rating; enable **Minimal spotlight** for a cleaner hero; or point **Titles from** at Lumiere's picks, Continue watching, Watchlist, or a custom add-on list.
- **Region & Second Country:** Configure **Content region** and **Second country** to blend regional catalogues and highlight **New at home** releases.

</details>

<details>
<summary><b>Continue watching, For you &amp; player selection</b></summary>

- **Continue watching & For you:** Syncs with Android TV Watch Next (including compatible Nuvio and Jellyfin clients). Hold **OK** to hide a title, move it to another profile, or mark a recommendation **Not interested**.
- **Direct Player Launch:** Set your default player under **Settings → Apps & Live TV → Player app** (Nuvio and forks like Arc/KE/One/Enhanced, or Stremio), or hold **OK** on Play for **Open with…** on a single title.

</details>

<details>
<summary><b>Cinema splash, Evening mode, Ambient &amp; Sleep timer</b></summary>

- **Lumiere Cinema Intro:** Starts with a sleek anamorphic cinema splash (skip with **OK** or disable in **Look & feel → Welcome animation**).
- **Evening Mode & Atmosphere:** Automatically warms and dims artwork after sunset, with optional **Atmosphere** effects (Live Weather, Cinema Night, Cosy, Storm, Autumn, Special Days).
- **Art-Frame Ambient & Music:** Fade controls away after idle, rotate alternate film stills or wallpapers, and display **Song at the top** with media key pass-through.
- **Sleep Timer & Bedtime:** Set 30/60/90-minute timers, **"After [current title] + 3m credits"**, or a daily **Bedtime** under **Device & remote**.

</details>

---

<a id="apps-and-tv-controls"></a>
## Apps and TV controls

<details>
<summary><b>Control Center, User Selector &amp; app organisation</b></summary>

- **Bento Control Center:** Open from the top-right capsule for quick tiles: **Turn off**, **Wi-Fi**, **Evening mode**, **Recent & RAM** (with live RAM bar), **Sleep timer**, **Boost RAM**, **Ambient mode**, **Bluetooth**, and **Lumiere settings** (long-press for system settings).
- **App Groups & Pinning:** In **All apps**, hold **OK** to pin up to 10 apps to the Cinema Dock, or organise apps into Watch, Play, Listen, and Tools groups with custom ordering.

</details>

<details>
<summary><b>Remote buttons, NVIDIA Shield &amp; HDMI switching</b></summary>

- **Remote Buttons:** Remap spare remote keys (including the Shield Netflix button) under **Settings → Device & remote → Remote buttons** using **Lumiere TV button**.
- **Shield Home Shortcuts:** Single-press Home for Lumiere, double-press for Recent apps, long-press for All apps.
- **HDMI Input Switcher:** Quick HDMI port switcher in the top bar on supported TVs (toggleable in **Home & ambient → HDMI button**).

</details>

<details>
<summary><b>NextDNS ad blocking, storage tools, backups &amp; updates</b></summary>

- **NextDNS Ad & Tracker Blocking:** Enter your NextDNS Profile ID on the phone page under **Advanced (Live TV & NextDNS)** and toggle it in **Device & remote** (requires Network debugging).
- **Storage, RAM & Diagnostics:** Check free storage, inspect **Biggest apps**, enable the live **RAM details** top-bar HUD, or run **Diagnostics** under **Backup & updates**.
- **Local Backups:** Export/restore profiles, Watchlists, Live TV favourites, and avatars via QR phone setup (with optional passphrase encryption for keys).
- **One-Click Updates:** Lumiere checks for updates daily and shows an on-screen **Install now / Ignore** prompt when a new version is out, or check anytime in **Settings → Backup & updates → About & updates**.

</details>

<br>

<p align="center">
  <img src="screenshots/v6-ambient-godfather.jpg" alt="Ambient mode on Lumiere TV showing The Godfather full-screen with minimal clock" width="100%">
  <br>
  <b>Leave the remote on the sofa.</b><br>
  <sub>In Ambient mode, the controls fade and the cinema stays. Press <b>OK</b> on Home to open the title page.</sub>
</p>

---

<div align="center">

[Features](docs/features.md) &nbsp;·&nbsp;
<a id="more-to-see"></a>[More Screens](docs/features.md#more-screens) &nbsp;·&nbsp;
[Live TV](docs/features.md#live-tv-optional) &nbsp;·&nbsp;
<a id="privacy"></a>[Privacy](docs/help-and-privacy.md#privacy) &nbsp;·&nbsp;
<a id="troubleshooting"></a>[Troubleshooting](docs/help-and-privacy.md#troubleshooting) &nbsp;·&nbsp;
<a id="mac-toolkit"></a>[Mac &amp; Windows Tools](docs/build-and-tools.md#mac-toolkit) &nbsp;·&nbsp;
<a id="build-and-test"></a>[Build &amp; Test](docs/build-and-tools.md#build-and-test) &nbsp;·&nbsp;
[Changelog](CHANGELOG.md) &nbsp;·&nbsp;
<a id="credits-and-licence"></a>[Credits](docs/help-and-privacy.md#credits-and-licence) &nbsp;·&nbsp;
[GPL-3.0](LICENSE)

<br>

<sub>Lumiere TV is a fork of <a href="https://github.com/KC900/vesper-home">Vesper Home</a> (which started from <a href="https://github.com/jyotiprakash101/horizon-home-kit">Horizon Home Kit</a> and <a href="https://github.com/trbrnt/Veil">Veil</a>). Uses the <a href="https://www.themoviedb.org">TMDB</a> API; not endorsed or certified by TMDB. Lumiere hosts no video and opens apps already installed on your TV.</sub>

</div>
