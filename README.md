# Lineage OS Launcher

Full-power default launcher APK — original clean AOSP-style design.
**Not a ROM and not official LineageOS.** No LineageOS logo/wallpapers/assets used.

Developer: **MEHEBUB HASAN SHIMUL** · CYBER TEAM HELP

## v3.2.0 — Horror Face Lock + Desktop/Linux Mode
- **Horror theme**: blood-red neon, cracked glass, fog, glowing eyes, embers,
  blood drips, scary clock, heartbeat vibration, optional scary sound (off by
  default), horror wallpaper pack, horror Dynamic Island. Original art only.
- **Face Lock**: face-scan frame + 3D mesh animation; fingerprint sensor
  success (real BiometricPrompt, face biometric too if enrolled) opens it.
  Optional overlay in front of all apps with consent text, visible
  notification + Stop, emergency long-press exit, auto re-lock timeout,
  re-lock on other-app open (optional). Honest: launcher lock — phone
  PIN/fingerprint remains real security, no hidden mode, no credential capture.
- **About phone**: beautiful themed screen, real device/Android/RAM/storage/
  battery info, Lineage OS Launcher name/version, CYBER TEAM HELP credit.
- **Built-in themed apps**: Dialer (keypad, contacts search, default-dialer
  role option), Messages (inbox/send with permission + default-SMS role
  option), Contacts, Clock + stopwatch, Calculator, Gallery/files.
  Other apps' internal UI cannot be rethemed without root.
- **Desktop Mode**: PC-like desktop, icons, taskbar + Start menu with app
  search, system tray, draggable floating windows, context menu,
  split-screen launch where Android allows.
- **Linux Mode**: terminal-style desktop (help/ls/apps/open/settings/about/
  neofetch/pkg list/theme/desktop), opens CTH Kali Terminal for real Kali if
  installed. Not a real Linux kernel/root.

## v3.1.0
- **Lock screen**: futuristic fullscreen lock UI (big clock/date, battery,
  notification preview with hidden content by default, music controls,
  torch/camera shortcuts, swipe-up unlock) with an original animated
  **3D fingerprint** (Neon Rings / 3D Wave / Particle styles, colour choices,
  idle/scanning/success/fail states, haptics, sound toggle)
- Real unlock via system **BiometricPrompt** (fingerprint/face) with device
  credential fallback; optional in-app PIN stored only as salted SHA-256
  hash, 5 wrong tries = 30s cooldown. No system-lock bypass, no credential
  capture. Android does not allow replacing the secure system lock screen —
  this is the launcher lock screen shown on wake/double-tap/manual lock
- Settings: enable, show on wake, hide notification content, sound,
  always-on dim clock with burn-in shift, style/colour, test button

## v3.0.0
- English UI by default (Bengali option in settings)
- Futuristic neon-glass theme, fullscreen edge-to-edge ROM feel, reduced-motion option
- targetSdk 35, Play Store pack in `play-store/` (listing, privacy, graphics, declarations)
- Note: store title recommendation is trademark-safe "CTH OS Launcher — Futuristic"

## v2.0.0
- Renamed to **Lineage OS Launcher** (same package + signing, in-place update from v1.0.0)
- **Dynamic Island**: animated pill by the camera showing music (play/pause/next),
  message/notification preview (tap to open), charging, timer/alarm, calls,
  download progress and torch. Overlay + notification access permissions,
  Bengali consent explanation, per-type toggles, hide-sensitive option,
  swipe up to hide, long-press for settings. Data stays on the phone.
- Notch / punch-hole camera safe areas (WindowInsets cutout), correct responsive
  grid/icon/dock sizing (auto columns), landscape/portrait, font scaling
- Camera quick-launch button on home

Features: default HOME role, home pages + dock + folders, app drawer with
search/alphabet/categories, real app icons, long-press menus, AppWidget host,
At a Glance, wallpaper picker + built-in wallpapers, icon shapes + icon packs,
dark/light/AMOLED themes, accent colours, glass dock, gestures, quick-settings
panel, notification dots, backup/restore JSON, update check, Bengali + English UI.

Build: GitHub Actions `.github/workflows/build-apk.yml` (gradle assembleDebug),
stable signing for in-place updates. Release tag comes from versionName.
