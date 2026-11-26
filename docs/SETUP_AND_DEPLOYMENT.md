# EarnKaro Setup, Security, Testing & Deployment Guide

## 1. Architecture Overview
- **Android App (`/app`)**: Native Kotlin + Jetpack Compose (Material 3) application with Google Sign-In (`CredentialManager`), Cloud Firestore Enterprise (`ai-studio-android-earnkaro-fc5beb5e-caf1-432c-bb7c-f338d991cfac`), Android Photo Picker (`PickVisualMedia`), DataStore Preferences (Dark/Light theme + English/Hindi localization), and an in-app Admin Review Console for verified admins.
- **Security Rules (`/firestore.rules` & `/firebase-blueprint.json`)**: Zero-trust schema-validated rules. Clients can **never** write to `wallets` or `transactions`, cannot self-approve `taskSubmissions` or `redemptions`, cannot self-refer, and cannot spoof admin claims.
- **Server-Authoritative Backend (`/backend`)**: Node.js + Express + Firebase Admin SDK service implementing AdMob Server-Side Verification (SSV), atomic `wallets` + `transactions` ledger credits, quiz grading, task approval, and gift card fulfillment.
- **Web Admin Dashboard (`/admin-web/index.html`)**: Responsive browser dashboard for administrators.

## 2. Firebase Spark (Free) vs. Blaze (Billing-Enabled) Features
- **Works Immediately on Firebase Spark (Free)**:
  - Google Sign-In via Jetpack Credential Manager
  - Real-time Cloud Firestore reads & writes (`users`, `tasks`, `taskSubmissions`, `quizzes`, `quizAttempts`, `adRewards`, `giftCards`, `redemptions`, `notifications`, `appSettings`)
  - Zero-trust Firestore security rules enforcement
- **Requires Billing-Enabled Backend (Firebase Blaze / Cloud Run)**:
  - Deploying `/backend/index.js` (Cloud Functions / Cloud Run) for automatic AdMob SSV callbacks, automatic quiz grading, atomic wallet balance updates, and automated gift card fulfillment
  - Firebase Storage (if uploading raw proof screenshot binaries to Cloud Storage buckets)
  - Firebase Cloud Messaging (FCM) push notifications & Firebase Console Email/Password Auth provider setup (configure manually in Firebase Console if desired)

## 3. Android APK Build Instructions
1. Ensure `app/google-services.json` and `app/src/main/res/values/firebase_applet_config.xml` are present.
2. Build debug APK:
   ```bash
   gradle :app:assembleDebug
   ```
3. Build release AAB/APK (with upload keystore environment variables configured):
   ```bash
   gradle :app:bundleRelease
   ```

## 4. Local Security Rules Testing
Run the Firestore emulator and execute the Kotlin-aligned rules test suite:
```bash
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```

## 5. AdMob & Production Checklist
- **AdMob App ID**: `ca-app-pub-8675283226763543~8899880805` is configured in `app/src/main/AndroidManifest.xml`.
- **Debug vs. Release Ad Units (`AdMobConfig.kt`)**:
  - Debug (`BuildConfig.DEBUG == true`) automatically uses Google's official test ad unit IDs so development never generates invalid traffic.
  - Release (`BuildConfig.DEBUG == false`) uses your production unit IDs:
    - Banner: `ca-app-pub-8675283226763543/6912398758`
    - Interstitial: `ca-app-pub-8675283226763543/6262109176`
    - Rewarded: `ca-app-pub-8675283226763543/3635945839`
    - App Open: `ca-app-pub-8675283226763543/3300069762`
- **Server-Side Verification (SSV)**: In your AdMob Console under the Rewarded Ad Unit (`3635945839`), enable **Server-side verification** and set the callback URL to `https://<your-cloud-run-host>/api/admob/ssv`.
- **UMP Consent**: Configure your GDPR/privacy message in AdMob Console -> Privacy & messaging so `ConsentAndMobileAdsManager` displays the live consent form in EEA/UK regions.
- Configure Firebase App Check (Play Integrity) in Firebase Console before Play Store release.
- Replace `firebaseConfig.apiKey` in `/admin-web/index.html` with your Firebase Console Web App configuration before hosting.
