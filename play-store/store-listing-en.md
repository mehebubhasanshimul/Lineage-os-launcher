# Play Store listing (English)

## Recommended store title (trademark-safe)
CTH OS Launcher — Futuristic
(30 chars max check in Play Console. In-app name can stay as the user chose, but "Lineage OS Launcher" may face trademark review because LineageOS is another project's name. Approval is not guaranteed.)

## Short description (80 chars)
Futuristic neon launcher with Dynamic Island, widgets and fullscreen home.

## Full description
Turn your phone into a futuristic ROM-style home screen — without flashing anything.

CTH OS Launcher is an original, clean launcher with a neon-glass Futuristic theme, English UI (Bengali option included), and a fullscreen edge-to-edge home that feels like a custom ROM.

Features:
• Dynamic Island pill by the camera: music controls, message preview, charging, timer, calls, downloads and torch (optional permissions, data stays on your phone)
• Default home launcher with home pages, glass dock and folders
• App drawer with search, A–Z fast scroll and categories
• Real widgets, At a Glance clock/date/battery
• Wallpapers, icon shapes and icon-pack support
• Themes: Futuristic, Dark, Light, AMOLED + accent colours
• Gestures, quick-settings panel, notification dots
• Backup/restore layout, reduced-motion option
• No account, no ads, no analytics, no data collection

This is a launcher app, not a ROM and not official LineageOS. No LineageOS or Apple assets are used; the design is original.

Developer: MEHEBUB HASAN SHIMUL · CYBER TEAM HELP

## Keywords
launcher, futuristic launcher, dynamic island, neon theme, home screen, widgets, app drawer, glass dock, custom home, ROM style

## Release notes v3.0.0
English UI by default, new Futuristic neon-glass theme, fullscreen ROM feel, Dynamic Island polish, targetSdk 35, performance and sizing fixes.

## Data safety answers
- Does your app collect or share user data? No.
- Data collected: none. Data shared: none.
- Security practices: data is not transmitted; optional permissions process data only on device.
- Account creation: none. Account deletion: not applicable.

## Content rating answers
- Violence/sex/gambling/drugs: No. User-generated content sharing: No. Location sharing: No.
- Expected rating: Everyone / PEGI 3 (final rating is decided by the questionnaire).

## Sensitive permission declarations
- QUERY_ALL_PACKAGES: core launcher function — list and launch installed apps in drawer/home. Fallback: none possible for a launcher; declare as launcher.
- SYSTEM_ALERT_WINDOW (overlay): optional Dynamic Island pill drawn only after user grants it; can be disabled in settings. Fallback: island hidden, launcher works.
- Notification listener: optional counts + island music/message status, on-device only. Fallback: no dots/island messages.
- Accessibility service: optional gestures only (notifications/lock/recents global actions), reads no content. Play may require a declaration video; fallback: gestures off, launcher works.
- READ_CONTACTS: optional contact search. Fallback: app/settings/web search only.
- FOREGROUND_SERVICE_SPECIAL_USE: keeps user-enabled Dynamic Island overlay alive; subtype declared in manifest.

## Upload key warning (important)
The included AAB is signed with the stable debug-style key used for in-place APK updates. That keystore was previously stored in the project, so treat it as public: do NOT use it as your Play upload key.
Before Play upload: create a NEW private upload keystore, keep it backed up offline, never commit it to GitHub, and rebuild the AAB signed with it (Play App Signing will then hold the app signing key). Commands are in PLAY-STORE-CHECKLIST.md.
