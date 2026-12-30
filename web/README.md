# DGC BCA — Website (Firebase Hosting)

This zero-build website connects to the **exact same Firebase project and database** as the DGC BCA Android app:

- **Project ID:** `gen-lang-client-0186472030`
- **Firestore Database:** `ai-studio-android-dgcbca-f2b42da7-ced0-475f-b96b-23cc366b0c7e`
- **Admin:** `yashumundadiya@gmail.com`

## Deploy Live (Free Spark Tier)

1. Install Firebase CLI (once):
   ```bash
   npm install -g firebase-tools
   ```
2. Sign in:
   ```bash
   firebase login
   ```
3. Deploy from inside this `web/` folder:
   ```bash
   cd web
   firebase deploy --only hosting --project gen-lang-client-0186472030
   ```
4. Open your live site:
   - `https://gen-lang-client-0186472030.web.app`

## Important Check for Google Sign-In
In **Firebase Console → Authentication → Settings → Authorized domains**, confirm that both:
- `gen-lang-client-0186472030.web.app`
- `gen-lang-client-0186472030.firebaseapp.com`
are added.

## Optional: Local Preview
You can preview locally with:
```bash
cd web
firebase emulators:start --only hosting
```
(Or any static server pointing at `web/public`, e.g., `npx serve public`.)
