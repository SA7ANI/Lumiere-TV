# Contributing to Lumiere TV

Thank you for helping improve **Lumiere TV**!

## Building Locally

### Windows
```powershell
powershell -ExecutionPolicy Bypass -File windows\build-and-install.ps1
```

### macOS / Linux
```bash
./launcher/build.sh
```

## Guidelines
- **Keep it TV-first:** Test all UI changes with D-pad navigation (`Up`, `Down`, `Left`, `Right`, `OK`, `Back`) and ensure focus never escapes modals or clips at screen edges.
- **Support API 25+:** Avoid calling Android APIs newer than API 25 without an `SDK_INT` guard or fallback so older Android TV and Fire OS 6 devices stay supported.
- **Translations:** If you add or change user-facing strings in `launcher/res/values/strings.xml`, check them with `python launcher/strings_check.py`.
- **Keep performance smooth:** Avoid per-frame `requestLayout()` calls or continuous background blur updates.
