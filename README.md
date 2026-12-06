# Free LLM Router (Android, personal use)

FreeLLMAPI jaisa concept, phone par: kai free AI providers ki keys ek app mein, aur
ek router jo rate-limit ya error par khud agle provider par chala jata hai.

## Features
- **Chat screen**: "Auto" mode (best available) ya koi khaas provider/model chunein.
  Har jawab ke neeche likha hota hai kis provider ne jawab diya aur kitni der lagi.
- **Providers**: Groq, Google Gemini, Cerebras, OpenRouter, Mistral, NVIDIA, SambaNova,
  Hugging Face, GitHub Models, Cohere, Zhipu GLM, SiliconFlow pehle se set hain.
  **Multi-key**: har provider mein kai API keys (ek line mein ek) daal sakte hain — jaise
  alag-alag Gmail accounts ki Gemini keys. Router keys ko round-robin use karta hai aur
  ek key ka limit (429) khatam ho to agli key par chala jata hai; kharab key (401/403) skip ho jati hai. Koi bhi OpenAI-compatible provider "+ Custom" se add karein.
  - Upar wala pehle try hota hai (↑ ↓ se order badlein)
  - Ek provider mein comma se kai models likh sakte hain
  - **Test** button se key check karein
  - Keys Android Keystore (AES-256-GCM) se encrypted save hoti hain
- **Smart fallback**: 429 par cooldown (Retry-After ke mutabiq), ghalat key (401/403)
  ya ghalat model (404) par 10 min cooldown, 5xx/timeout par 30 sec.
- **Local API server** (Server tab): `http://127.0.0.1:8080/v1` par OpenAI-compatible
  API, taake phone ki doosri apps (chat apps, coding tools) isay use karein.
  - `GET /v1/models`, `POST /v1/chat/completions` (stream=true bhi chalta hai)
  - Sirf isi phone se access, apni generated key ke saath
- **Stats**: har provider ke requests, tokens, errors aur cooldown timers.

## 🤖 Agent tab (coding agent)
Agent ko batayein kya banana hai ("HTML5 snake game banao", "Compose mein to-do app banao").
Woh router ke zariye AI se baat karke **poora project phone ki storage mein likh deta hai**
(default folder: `/storage/emulated/0/AgentProjects`). Build aap khud IDE se karte hain;
error aaye to error Agent ko paste kar dein, woh files parh kar theek karega.

- Pehli dafa "All files access" permission deni hogi (Agent tab mein button hai).
- Tools: list / read / write / edit / search files, folder banana, delete (har delete par aap se poochta hai).
- `create_android_project` tool: tested setup (Gradle 9.1.0 wrapper, AGP 9.0.1, compileSdk 37)
  wala Android Compose project foran bana deta hai, phir agent us mein code likhta hai.
- Ek run mein max 40 steps; zyada kaam ho to "continue" likhein. Stop button se rok sakte hain.
- Tool calling ke liye Gemini aur Groq sab se ache hain. Kuch free OpenRouter models tools support nahi karte;
  router unhein skip kar deta hai.

### 📱 Phone control (Shizuku) — antigravity jaisa
Agent ab adb-shell power se poora phone handle kar sakta hai.
1. Shizuku app install karein (Play Store / GitHub: RikkaApps/Shizuku) aur Wireless debugging se **Start** karein.
2. Agent tab mein "Shizuku permission dein" dabayein → Allow.
3. Ab likhein: "airtm app uninstall kr do", "WhatsApp kholo", "Downloads wali APK install karo", "Chrome band karo".
- Tools: `find_app, list_apps, open_app, close_app, install_apk, uninstall_app, open_url, current_app,
  ui_dump (screen parhna), tap, swipe, type_text, press_key` aur raw `shell`.
- Uninstall, data clear aur khatarnak shell commands (rm, reboot, settings put, svc...) par har dafa aap se ijazat li jati hai.
- Screen control ke liye agent `ui_dump` se screen ka text + coordinates parhta hai, phir tap/type karta hai.

### 🧠 Skills
Agent tab mein 🧠 button → GitHub link (jaise `https://github.com/gamedev-skills/awesome-gamedev-agent-skills`)
→ Install. App repo download karke `/storage/emulated/0/AgentSkills/<repo>/` mein rakh deti hai.
Agent ko sirf skills ke naam milte hain; kaam ke waqt woh `find_skills` / `load_skill` se sahi skill parhta hai
(ek waqt mein 1-3). Manually bhi kisi bhi folder (jis mein `SKILL.md` ho) ko `AgentSkills` mein copy kar sakte hain.

## Build kaise karein
1. Android Studio (latest, jo AGP 9 support kare) mein folder **Open** karein.
2. Gradle sync hone dein. Wrapper khud Gradle 9.1.0 download karega.
3. Phone connect karke **Run** dabayein, ya `./gradlew assembleDebug`.
   APK: `app/build/outputs/apk/debug/app-debug.apk`

Zaroorat: JDK 17+ (Android Studio ka built-in JDK theek hai), Android SDK 37 (compileSdk).

Versions: Gradle 9.1.0 · AGP 9.0.1 (built-in Kotlin) · Kotlin Compose plugin 2.2.20 ·
Compose BOM 2025.10.01 · minSdk 26 · compileSdk 37 · targetSdk 36.

## Pehli dafa use
1. Providers tab → kisi provider par "Free key yahan se lein" → key banayein.
2. Edit → key paste → Save → Test.
3. Chat tab mein baat karein.

## Termux se use (Server tab mein Start ke baad)
```bash
curl http://127.0.0.1:8080/v1/chat/completions \
  -H "Authorization: Bearer <SERVER_TAB_WALI_KEY>" \
  -H "Content-Type: application/json" \
  -d '{"model":"auto","messages":[{"role":"user","content":"Salam!"}]}'
```
`model` mein `auto`, provider id (`groq`) ya `groq/llama-3.3-70b-versatile` de sakte hain.

## Zaroori baatein
- Model ke naam providers badalte rehte hain. 404 aaye to provider ki website se naya
  model id dekh kar Edit mein likh dein.
- Har provider ki apni terms hain; sirf apne personal use ke liye rakhein.
- Streaming "fake" hai: poora jawab ek hi chunk mein aata hai.
- Chat history aur stats app band hone par saaf ho jati hain (keys save rehti hain).

## UI (v2)
- Agent is the only main screen (no bottom bar). Top bar: chat history, new chat, settings.
- Settings: API keys, Agent (model / workspace / skills / Shizuku / saved chats), Memory, Local API server, Usage, Appearance.
- Material You: dynamic colour from wallpaper (Android 12+), Material icons, tonal surfaces.
- Chats are saved automatically (filesDir/chats) and the last chat reopens on launch.
- Agent memory: `remember` / `forget` tools + Settings > Memory (view, add, delete, custom instructions); injected into every request.


## APK build (app ka apna Linux)
Agent ke paas `build_apk` aur `run_shell` tools hain. Gradle ab **Termux ke bagair**, app ke andar
apne Linux (`files/usr`) mein chalta hai. Setup ke liye `BOOTSTRAP.md` dekho (bootstrap ek baar GitHub Actions se banta hai),
phir app ki Setup screen (ya Settings -> Linux environment) se Install dabao. Uske baad "app banao aur build_apk karo".
Logs: `Android/data/com.personal.freellm/files/build-logs/`.
