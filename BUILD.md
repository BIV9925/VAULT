# Compilare Vault

Vault se compilează direct pe telefon, în **Termux cu Debian** (proot-distro, ARM64), fără Gradle:
`aapt2` + `javac` + `d8` + `zipalign` + `apksigner`.

## Cerințe
- JDK (`default-jdk-headless`), `zip`, `unzip`, `curl` sau `wget`
- Android SDK: `platforms/android-36/android.jar` și `build-tools/36.0.0` (`d8`, `zipalign`, `apksigner`)
- AAPT2 nou pentru ARM64 (cel din Debian este prea vechi):
  ```bash
  wget -O /usr/local/bin/aapt2-arm64-v8a https://github.com/Commit451/android-arm-build-tools/releases/download/platform-tools-37.0.0/aapt2
  chmod +x /usr/local/bin/aapt2-arm64-v8a
  ```

Variabile opționale: `ANDROID_SDK_ROOT`, `BUILD_TOOLS`, `ANDROID_JAR`, `AAPT2`, `VAULT_KEYSTORE`, `KS_PASS`, `KEY_PASS`.

## Pașii completi în Termux
```bash
# în Termux (o singură dată: termux-setup-storage)
proot-distro login debian --bind /storage/emulated/0/Download:/mnt/dl

# în Debian
apt update && apt install -y git unzip zip default-jdk-headless wget curl
git clone https://github.com/BIV9925/VAULT.git     # sau descarci arhiva ZIP de pe GitHub
cd VAULT

# cheia de semnare (vezi mai jos)
mkdir -p build && cp ~/vault-debug.keystore build/

AAPT2=/usr/local/bin/aapt2-arm64-v8a bash build.sh
cp dist/Vault-*.apk /mnt/dl/
```
Rezultat: `dist/Vault-<versiune>.apk` (de ex. `dist/Vault-2.2.0.apk`). Versiunea este citită din `AndroidManifest.xml`.

La prima compilare, `build.sh` descarcă biblioteca Bouncy Castle 1.80 de pe Maven Central în `libs/` și verifică
amprenta ei SHA-256. Dacă ai în `libs/` o copie diferită (de ex. reambalată de Debian), scriptul se oprește: șterge fișierul și rulează din nou.

## Cheia de semnare (important)
Cheia (`vault-debug.keystore`) **nu este în depozit** și nu trebuie pusă niciodată acolo: cine o are poate semna un APK
care se instalează peste aplicația ta și îi poate citi datele. `.gitignore` blochează `*.keystore`, `*.jks`, `*.p12`, `*.pem`, `*.key`.

`build.sh` caută cheia în `build/vault-debug.keystore` (folderul `build/` este ignorat de git) sau unde arată `VAULT_KEYSTORE`:
```bash
VAULT_KEYSTORE=~/vault-debug.keystore AAPT2=/usr/local/bin/aapt2-arm64-v8a bash build.sh
```
Scriptul **nu** generează automat o cheie nouă: un APK semnat cu altă cheie nu se mai poate instala peste aplicația existentă.
Dacă vrei totuși o cheie nouă, cu parolă puternică:
```bash
keytool -genkeypair -v -keystore ~/vault-release.jks -alias vault -keyalg RSA -keysize 4096 -validity 10000
VAULT_KEYSTORE=~/vault-release.jks KS_PASS='parola_ta' bash build.sh
```
Trecerea la o cheie nouă cere dezinstalarea aplicației, iar dezinstalarea **șterge seiful**: exportă întâi un backup criptat
(din Setări) și importă-l după reinstalare.

## Test rapid
```bash
bash tests/run.sh      # Base32, TOTP (vectorii oficiali RFC 6238), import CSV — merge pe orice calculator cu Java
```
Pe telefon: creează un seif, adaugă o autentificare cu site-ul `github.com`, activează Vault din Setări › Autofill
și deschide pagina de login GitHub în Chrome: trebuie să apară sugestia Vault.
