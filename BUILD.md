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

Variabile opționale: `ANDROID_SDK_ROOT`, `BUILD_TOOLS`, `ANDROID_JAR`, `AAPT2`, `VAULT_KEYSTORE`, `VAULT_KEY_ALIAS`, `KS_PASS`, `KEY_PASS`.

## Pașii completi în Termux
```bash
# în Termux (o singură dată: termux-setup-storage)
proot-distro login debian --bind /storage/emulated/0/Download:/mnt/dl

# în Debian
apt update && apt install -y git unzip zip default-jdk-headless wget curl
git clone https://github.com/BIV9925/VAULT.git     # sau descarci arhiva ZIP de pe GitHub
cd VAULT

# cheia de semnare: ~/chei/vault-release.jks (vezi mai jos; se creează o singură dată)
AAPT2=/usr/local/bin/aapt2-arm64-v8a bash build.sh
cp dist/Vault-*.apk /mnt/dl/
```
Rezultat: `dist/Vault-<versiune>.apk` (de ex. `dist/Vault-2.2.1.apk`). Versiunea este citită din `AndroidManifest.xml`.

La prima compilare, `build.sh` descarcă biblioteca Bouncy Castle 1.80 de pe Maven Central în `libs/` și verifică
amprenta ei SHA-256. Dacă ai în `libs/` o copie diferită (de ex. reambalată de Debian), scriptul se oprește: șterge fișierul și rulează din nou.

## Cheia de semnare (important)
Versiunile publicate (de la 2.2.1) sunt semnate cu o cheie de release creată **o singură dată**, pe telefon.
Cheia **nu este în depozit** și nu trebuie pusă niciodată acolo sau trimisă cuiva: cine o are poate semna un APK care se
instalează peste aplicația ta și îi poate citi datele. Fără ea nu mai poți publica actualizări.
`.gitignore` blochează `*.keystore`, `*.jks`, `*.p12`, `*.pem`, `*.key`. Ține cheia în `~/chei`, nu în folderul `VAULT`.

**1. Creează cheia (o singură dată, în Debian):**
```bash
mkdir -p ~/chei && chmod 700 ~/chei
keytool -genkeypair -v -storetype PKCS12 -keystore ~/chei/vault-release.jks -alias vault \
  -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Vault, O=BIV9925"
chmod 600 ~/chei/vault-release.jks
```
`keytool` cere de două ori o parolă (nu se vede când scrii). Folosește o parolă lungă și notează-o într-un manager de parole.

**2. Compilează:**
```bash
AAPT2=/usr/local/bin/aapt2-arm64-v8a bash build.sh
```
`build.sh` caută cheia în această ordine: `VAULT_KEYSTORE`, apoi `~/chei/vault-release.jks`, apoi `build/vault-debug.keystore`.
Pentru o cheie de release îți cere parola la tastatură (sau o ia din `KS_PASS`) și o dă lui `apksigner` prin mediul procesului,
nu în linia de comandă. La final afișează certificatul: dacă e o cheie debug, te avertizează să nu publici APK-ul.
Scriptul **nu** generează automat o cheie nouă: un APK semnat cu altă cheie nu se mai poate instala peste aplicația existentă.

**3. Backup:** păstrează copii ale fișierului `vault-release.jks` în cel puțin două locuri în afara telefonului
(stick USB / calculator și un cloud). Fișierul e protejat de parolă, dar parola nu o ține lângă el.

Trecerea de la cheia debug (până la 2.2.0) la cheia de release cere dezinstalarea aplicației, iar dezinstalarea **șterge seiful**:
exportă întâi un backup criptat (din Setări) și importă-l după reinstalare (pașii exacți sunt în README).

## Test rapid
```bash
bash tests/run.sh      # Base32, TOTP (vectorii oficiali RFC 6238), import CSV — merge pe orice calculator cu Java
```
Pe telefon: creează un seif, adaugă o autentificare cu site-ul `github.com`, activează Vault din Setări › Autofill
și deschide pagina de login GitHub în Chrome: trebuie să apară sugestia Vault.
