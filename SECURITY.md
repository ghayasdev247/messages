# Security Hardening Guide — Accessible Messenger

## What is already applied in code
- **No plaintext admin password in Kotlin source:** `Models.kt` verifies the Ghost Admin password using a salted SHA-256 digest (`AppConfig.verifyAdminPassword`).
- **XSS & URL safety in Web Client (`pc_web_client.html` v4.4.0):** All rendered names/messages use `escapeHtml()` and safe Firebase keys (`cleanKey()`).
- **Ready-to-deploy Firebase rules:** [firebase/database.rules.json](firebase/database.rules.json).

## IMPORTANT: Before deploying `database.rules.json`
The current Android, Web, and Jieshuo Lua clients talk to Firebase RTDB **without Firebase Auth tokens** (for zero-config compatibility and zero `google-services.json` dependency).

**Do NOT paste `database.rules.json` into Firebase Console until you enable Firebase Authentication** — otherwise existing logins will immediately get `401 Permission Denied`.

## 3-Step Production Rollout (Recommended)
1. **Enable Firebase Auth** (Email/Password or Anonymous) in Firebase Console → Authentication → Sign-in method.
2. **Assign the `admin: true` custom claim** to your admin account via Firebase Admin SDK / Cloud Function, and remove client-side admin password checks completely.
3. **Paste `firebase/database.rules.json`** into Firebase Console → Realtime Database → Rules → Publish.

## Changing the Admin Password
To change the local Kotlin admin hash, run:
```bash
python -c "import hashlib; print(hashlib.sha256(('am_v4_sec_salt_' + 'YOUR_NEW_PASSWORD').encode()).hexdigest())"
```
and update `GHOST_ADMIN_PASS_HASH` in `android-app/app/src/main/kotlin/com/chatify/accessible/data/Models.kt`.
