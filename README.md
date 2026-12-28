# FetchUp
GitHub releases se files download karne wala Android app (Kotlin + Compose, Android 8.0+).

## Release
1. Repo > Settings > Secrets and variables > Actions mein `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` add karo.
2. Code `main` branch par upload karo. APK apne aap ban kar Releases mein aa jayega (version pichhle release se ek number aage).

Manual build: Actions > Release > Run workflow. Version tags (`v1.2.0`) bhi chalte hain.
Keystore aur passwords kabhi repo mein commit mat karo, aur unka backup rakho.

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
