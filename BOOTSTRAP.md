# Agent ka apna Linux (Termux ki jagah)

App ab `files/usr` mein apna bash/java/git/aapt2 rakhti hai. Ye prefix **is app ke package name**
(`com.personal.freellm`) ke liye alag build hota hai, kyunki Termux ke official packages mein
`/data/data/com.termux/...` hardcoded hai.

## Ek baar (GitHub par)
1. Is project ko apne GitHub repo mein daalo (workflow `.github/workflows/build-bootstrap.yml`).
2. Actions -> **build-bootstrap** -> Run workflow (phone ke browser se bhi ho jata hai).
3. Khatam hone par Releases mein `agent-bootstrap-aarch64.zip` aayegi.
   Do zips banti hain: `agent-bootstrap-aarch64.zip` (Full) aur `agent-bootstrap-minimal-aarch64.zip` (Minimal).
4. `LinuxEnv.kt` mein `FULL_URL` / `MINIMAL_URL` mein `YOUR_GITHUB_USER/agent-bootstrap` ko apne repo se badlo.
   Ya zip ko phone ke **Download** folder mein rakh do (app pehle wahi dhoondhti hai), ya setup screen par "ZIP file se" chuno.

## Phone par
App pehli baar khulte hi **Setup screen** dikhati hai (Full / Minimal / ZIP file se). Baad mein Settings -> Linux environment.
Install bootstrap extract karta hai, phir `agent_setup.sh` chalata hai (Android SDK ~1 GB, aapt2 override).

## Zaroori baatein
- `targetSdk = 28` jaan-boojh kar hai: 29+ par Android app ko apne data folder se binary chalane nahi deta.
  Sirf personal/sideload use ke liye (Play Store nahi).
- Android 12+ "phantom process killer" lambi Gradle builds ko maar sakta hai. Shizuku/adb se:
  `adb shell device_config put activity_manager max_phantom_processes 2147483647`
- Build ke dauran app ko background mein na bhejo (abhi foreground service nahi hai, sirf wake lock).
- Workflow abhi test nahi hua; termux-packages ki scripts badalti rehti hain, fail ho to log dekh kar flag/path theek karna.
