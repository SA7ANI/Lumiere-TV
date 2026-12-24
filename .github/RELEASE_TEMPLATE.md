# Release Description Template

Use this template whenever publishing or updating the `latest` GitHub release (`Lumiere TV v<VERSION>`) with `LumiereTV.apk`.

- **Major/Minor releases (`1.4.0`, `1.5.0`, `1.6.0`):** Highlight all headline features of that series.
- **Patch releases (`1.5.1`, `1.5.2`, `1.5.3`):** Keep the full `1.5.0` major feature sections in the description and **fold the patch updates/fixes into the same release description** (with `Fixed in <SERIES>` / `What's New in <VERSION>`), so new users visiting `latest` always see the complete release highlights rather than only a tiny patch note.

```markdown
<img src="https://raw.githubusercontent.com/SA7ANI/Lumiere-TV/main/screenshots/lumiere-spotlight-v1.4.png" alt="Lumiere TV full-bleed film artwork above the Liquid Glass Cinema Dock" width="100%">

**<Headline tagline>.** <1-2 sentence summary of the release.>

> **Updating from an earlier version?** With **Check for updates** on, Lumiere lets you know on Home: choose **Install now**. You can also open **Settings → Backup & updates → About & updates**. Your settings stay.
>
> **Fresh install:** Download `LumiereTV.apk` below and install it on your TV (or run `adb install -r LumiereTV.apk`).

### <Feature Section 1>
- **<Highlight>:** <Concise description.>

### <Feature Section 2>
- **<Highlight>:** <Concise description.>

### Fixed in <VERSION>
- **<Fix title>:** <Concise description.>
- Smaller stability and layout fixes across Home, Settings, and Live TV: full details in the [changelog](https://github.com/SA7ANI/Lumiere-TV/blob/main/CHANGELOG.md#v<VERSION_NODOTS>).

### What changes on each TV
- **Android TV 8–12 & Fire TV:** <Relevant notes.>
- **Android 13+ / Google TV:** <Relevant notes.>

**Source code of this APK:** [Lumiere TV <VERSION>](https://github.com/SA7ANI/Lumiere-TV/tree/<COMMIT_SHA>). The "Source code" archives GitHub adds below belong to the `latest` tag.

If something doesn't work on your TV, please [open an issue](https://github.com/SA7ANI/Lumiere-TV/issues). Full details in the [changelog](https://github.com/SA7ANI/Lumiere-TV/blob/main/CHANGELOG.md#v<VERSION_NODOTS>).
```
