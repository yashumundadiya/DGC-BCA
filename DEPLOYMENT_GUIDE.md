# DGC BCA — Dual-Platform Deployment & Operations Guide

Shared Firebase Project: **`gen-lang-client-0186472030`**  
Named Firestore Database: **`ai-studio-android-dgcbca-f2b42da7-ced0-475f-b96b-23cc366b0c7e`**  
Cloud Storage Bucket: **`gen-lang-client-0186472030.firebasestorage.app`**  
Android Application ID: **`com.aistudio.dgcbca.krmvqt`**  
Primary Administrator: **`yashumundadiya@gmail.com`** (`email_verified == true`)

> **Environment Scope Note:** This repository hosts the native **Android (Kotlin + Jetpack Compose)** application plus the shared Firebase security rules (`firestore.rules`, `storage.rules`), schema blueprint (`firebase-blueprint.json`), and rules tests (`firestore.test.js`). Firebase Cloud Storage, Cloud Functions (background email & FCM push), Google AdMob/AdSense live accounts, and the separate companion Web/PWA hosting repository must be activated in your Firebase / Google consoles using the steps below.

---

## 1. Enable Firebase Cloud Storage (Required for 4 MB – 500 MB Uploads)

The Android app uploads files directly to Firebase Cloud Storage using the **Resumable Upload REST API** (`4 MB` sequential chunks, pause/resume/cancel/retry, zero full-file RAM buffering, max **500 MB** per file).

1. Open the direct Storage page: [Firebase Console → Storage](https://console.firebase.google.com/project/gen-lang-client-0186472030/storage) (project **`gen-lang-client-0186472030`**).
2. Click **Get Started** and keep the default bucket **`gen-lang-client-0186472030.firebasestorage.app`**. *(Note: Google requires Blaze pay-as-you-go billing on new Storage buckets; the monthly free tier includes 5 GB stored and 1 GB/day downloaded.)*
3. Publish `/storage.rules` in either way:
   - **No CLI needed:** Open **Storage → Rules** in the Console, paste the exact contents of `/storage.rules`, and click **Publish**.
   - **Via Firebase CLI:**
     ```bash
     firebase deploy --only storage --project gen-lang-client-0186472030
     ```
   *(Important: `/storage.rules` intentionally uses Auth token checks instead of `firestore.get()` because Firebase Storage rules do not support cross-service lookups against named Firestore databases.)*
4. Return to DGC BCA and tap **Retry** on the failed upload (no rebuild required). For a free zero-setup alternative, upload large PDFs to Google Drive (shared as "Anyone with link") and use **HTTPS Link** in Content Management.
5. Deploy updated Firestore rules (if deploying manually outside AI Studio):
   ```bash
   firebase deploy --only firestore:rules --project gen-lang-client-0186472030
   ```

### CORS Configuration for Web Resumable Uploads
If your companion Website/PWA uploads directly to the same bucket using `uploadBytesResumable()`, save `cors.json`:
```json
[
  {
    "origin": ["https://YOUR-DOMAIN.web.app", "https://YOUR-CUSTOM-DOMAIN.com", "http://localhost:5173"],
    "method": ["GET", "HEAD", "PUT", "POST", "DELETE", "OPTIONS"],
    "responseHeader": ["Content-Type", "Authorization", "Range", "Content-Range", "X-Goog-Upload-URL", "X-Goog-Upload-Status"],
    "maxAgeSeconds": 3600
  }
]
```
Apply with Google Cloud CLI:
```bash
gsutil cors set cors.json gs://gen-lang-client-0186472030.firebasestorage.app
```

---

## 2. Production Backend (Cloud Functions for Emails & Push Notifications)

For security, SMTP/email API keys and FCM server keys must **never** live inside the Android or Web client. Create a Firebase Cloud Functions project (Node.js 20+) connected to **`gen-lang-client-0186472030`**:

1. **Automated Login Alert Emails:** Trigger `onDocumentCreated("loginLogs/{logId}", { database: "ai-studio-android-dgcbca-f2b42da7-ced0-475f-b96b-23cc366b0c7e" })` and send email via Resend / SendGrid / SMTP using `defineSecret("EMAIL_API_KEY")` to `yashumundadiya@gmail.com`.
2. **Real-Time FCM Push Notifications:** Trigger `onDocumentCreated("notifications/{notifId}", { database: "ai-studio-android-dgcbca-f2b42da7-ced0-475f-b96b-23cc366b0c7e" })` and broadcast via `admin.messaging().send({ topic: "dgc_bca_students", notification: { title, body } })`.

Deploy:
```bash
firebase deploy --only functions --project gen-lang-client-0186472030
```

---

## 3. Companion Website / PWA + Shared Backend Sync

Build your responsive Web app (e.g., React + Vite + TypeScript + `vite-plugin-pwa`) in a companion repo connected to the **exact same Firebase project and named database**:

```ts
import { initializeApp } from "firebase/app";
import { getAuth, GoogleAuthProvider } from "firebase/auth";
import { getFirestore } from "firebase/firestore";
import { getStorage } from "firebase/storage";

const firebaseConfig = {
  // Copy from Firebase Console → Project Settings → Your apps → Web app
  projectId: "gen-lang-client-0186472030",
  storageBucket: "gen-lang-client-0186472030.firebasestorage.app",
};

export const app = initializeApp(firebaseConfig);
export const auth = getAuth(app);
export const googleProvider = new GoogleAuthProvider();
export const db = getFirestore(
  app,
  "ai-studio-android-dgcbca-f2b42da7-ced0-475f-b96b-23cc366b0c7e"
);
export const storage = getStorage(app);
```

- **Resumable Web Uploads:** Use `uploadBytesResumable(storageRef, file)` and persist the same metadata fields into `/materials/{materialId}` (`storageMode: "FIREBASE_STORAGE"`, `storagePath`, `fileSizeBytes <= 524288000`) and `/uploadHistory/{uploadId}`.
- **Instant Sync:** Both platforms listen to `materials`, `folders`, `categories`, `notifications`, `users`, and `appConfig/global`. Blocking a user, publishing/deleting a file, enabling maintenance mode, or toggling `adMobEnabled` / `adSenseEnabled` immediately reflects across both Web and Android.
- **Deploy Web App:**
  ```bash
  npm run build
  firebase deploy --only hosting --project gen-lang-client-0186472030
  ```
- **Note on Capacitor:** This Android project is already a **native Kotlin + Jetpack Compose app** with native `PdfRenderer`, `MediaStore`, `CredentialManager`, and streaming `OkHttp` resumable uploads — it is **not** a WebView wrapper. If you also package the web app via Capacitor separately, avoid duplicating native features.

---

## 4. Android APK / AAB Build & Google Play Store Publishing

1. **Generate Upload Keystore** (keep private, never commit to Git):
   ```bash
   keytool -genkey -v -keystore my-upload-key.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload
   ```
2. **Register Release SHA-1 & SHA-256** in Firebase Console → Project Settings → Android App (`com.aistudio.dgcbca.krmvqt`) so Google Sign-In works in production. Re-download `google-services.json`.
3. **Build Signed Release Bundle (AAB):**
   - Set environment variables `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` (matching `app/build.gradle.kts`).
   - Run:
     ```bash
     ./gradlew :app:bundleRelease
     ```
   - For direct APK testing: `./gradlew :app:assembleRelease`.
4. **Play Console Steps:**
   - Create app listing for **DGC BCA** (title ≤ 30 chars, clean description, screenshots, privacy policy URL).
   - Complete **Data Safety** (Google Sign-In name/email/photo, app activity/downloads, encryption in transit).
   - Upload the `.aab` to **Internal Testing → Closed Testing → Production**.

---

## 5. Independent Advertising Configuration

Both platforms read separate flags from Firestore document `appConfig/global` (controlled from **Developer Dashboard → Updates**):
- **`adMobEnabled`** → Controls Android Google AdMob readiness only.
- **`adSenseEnabled`** → Controls Website Google AdSense readiness only.

### Google AdMob (Android)
1. Create an AdMob account and register `com.aistudio.dgcbca.krmvqt`.
2. Add the official Google Mobile Ads SDK (`com.google.android.gms:play-services-ads`) and your **real App ID** in `AndroidManifest.xml` (`com.google.android.gms.ads.APPLICATION_ID`).
3. Gate ad rendering behind `appConfig.adMobEnabled == true` and UMP consent flow. Keep all PDF/document downloads non-blocked and avoid placing intrusive interstitials in front of study downloads.

### Google AdSense (Website)
1. Verify your domain in Google AdSense and add `ads.txt` to your hosting root.
2. Load the AdSense script only when `appConfig.adSenseEnabled == true` and user cookie consent is granted.
3. Place clean, non-intrusive banner units outside document viewer/download controls.

---

## 6. Two-Way Communication Centre: FCM Push & Server-Side Anti-Spam

The Android app delivers **real-time in-app notifications** and **local device notifications** (while the app is active) for global announcements, semester notices, maintenance/update alerts, and private replies to student queries stored in `/users/{studentUid}/personalNotifications/{notifId}`.

To deliver **background push notifications** when the app is closed and enforce **server-side anti-spam rate limiting**, deploy these Cloud Functions (Node.js 20+, Firebase Functions v2) against project **`gen-lang-client-0186472030`** and named database **`ai-studio-android-dgcbca-f2b42da7-ced0-475f-b96b-23cc366b0c7e`**:

1. **Global & Semester Broadcast Push:**
   Trigger `onDocumentCreated("notifications/{notifId}", { database: "ai-studio-android-dgcbca-f2b42da7-ced0-475f-b96b-23cc366b0c7e" })`. Skip drafts (`!data.published`) and future scheduled posts (`scheduledAt > now`; publish those via a Cloud Scheduler job polling every 5 minutes). Send via `admin.messaging().send({ topic: "dgc_bca_all", notification: { title: data.title, body: data.message } })` (or semester topic `dgc_bca_sem_${sem}`).
2. **Private Student Query Reply Push:**
   Trigger `onDocumentCreated("users/{userId}/personalNotifications/{notifId}", { database: "ai-studio-android-dgcbca-f2b42da7-ced0-475f-b96b-23cc366b0c7e" })`. Look up the student's registered FCM device token in a server-protected subcollection and send a targeted push notification so only that student receives it.
3. **Admin New Query Alert Push / Email:**
   Trigger `onDocumentCreated("studentQueries/{queryId}", { database: "ai-studio-android-dgcbca-f2b42da7-ced0-475f-b96b-23cc366b0c7e" })` to notify `yashumundadiya@gmail.com` when a student submits a new query.
4. **Server-Side Anti-Spam (Supplement to Client Cooldown):**
   The Android app enforces a 30-second cooldown and max 5 queries/24h per student client-side. Add a Cloud Function trigger or callable endpoint to automatically flag/reject burst spam submissions server-side.

