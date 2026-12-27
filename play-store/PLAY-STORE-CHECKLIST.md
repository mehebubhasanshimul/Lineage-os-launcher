# Play Store checklist — v3.0.0

Included: AAB + APK, icon-512.png, feature-graphic-1024x500.png, screenshots/ (design previews — replace with real phone screenshots before submission if possible; Play requires screenshots to represent the app), privacy-policy.html/.md, store-listing-en.md.

Before upload:
1. Create a NEW private upload key (do not reuse the stable debug key):
   keytool -genkeypair -v -keystore upload-keystore.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload
   Back it up offline. Never commit it or its password to GitHub.
2. Rebuild/sign AAB with the upload key (Gradle bundleRelease with signing config from local properties / CI secrets).
3. Host privacy-policy.html at a public URL and paste that URL in Play Console.
4. Use trademark-safe store title: "CTH OS Launcher — Futuristic". "Lineage OS Launcher" may be rejected for trademark; approval is not guaranteed.
5. Complete Data safety (no collection), content rating, target audience, and sensitive-permission declarations from store-listing-en.md. Accessibility/overlay may need a demo video.
6. Test on a real phone first: default home, island overlay, widgets, gestures. Current build is NOT TESTED on a real phone.
7. Closed testing track first (new personal developer accounts may need 12 testers / 14 days before production).

CI signing: workflow reads STABLE_KEYSTORE_B64 from GitHub Secrets. Add it in repo Settings → Secrets and variables → Actions. Never commit the keystore file.
