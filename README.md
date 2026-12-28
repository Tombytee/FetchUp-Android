# FetchUp
GitHub releases se files download karne wala Android app (Kotlin + Compose, Android 8.0+).

## Signing (sirf ek baar)
    keytool -genkeypair -v -keystore fetchup.jks -alias fetchup -keyalg RSA -keysize 4096 -validity 10000
    base64 -w0 fetchup.jks > keystore.b64     # macOS: base64 -i fetchup.jks -o keystore.b64

Repo > Settings > Secrets and variables > Actions mein ye secrets banao:
`KEYSTORE_BASE64` (keystore.b64 ka content), `KEYSTORE_PASSWORD`, `KEY_ALIAS` (fetchup), `KEY_PASSWORD`.

**`fetchup.jks` aur passwords ka backup rakho.** Key kho gayi to purane installs update nahi honge.
Keystore kabhi commit mat karo.

## Release
    git init && git add . && git commit -m "FetchUp 1.0.0"
    git branch -M main
    git remote add origin https://github.com/Tombytee/FetchUp-Android.git
    git push -u origin main
    git tag v1.0.0 && git push origin v1.0.0

Manual build: Actions > Release > Run workflow > version daalo. Har release ka version pichhle se bada rakho.
Upload karte waqt hidden `.github` folder zaroor include ho.

## Local build
Android Studio (Ladybug ya naya), JDK 17, SDK 35. Folder open karke Sync karo.
`gradlew` scripts aur wrapper jar ZIP mein nahi hain; command line ke liye `gradle wrapper --gradle-version 8.9` chalao.

## Updater
Latest non-prerelease release check hota hai. APK ke saath `SHA256SUMS.txt` zaroori hai; mismatch par file delete ho jati hai.
Repository public honi chahiye.

## Limitations
- Auto update check app kholne par hota hai, background schedule par nahi.
- Navigation bar translucent hai, real backdrop blur nahi.
- GitHub bina login ke lagbhag 60 requests/hour deta hai; history latest 30 releases tak.
