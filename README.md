# Vault – manager de parole offline pentru Android

*[English summary below](#english)*

Vault păstrează parolele, notele securizate și codurile 2FA **doar pe telefon**, criptate.
Nu are cont, nu are cloud, nu are statistici și **nu are permisiunea INTERNET**: aplicația nu poate trimite nimic nicăieri.

Versiunea curentă: **2.2.1** · Android 8.0+ (minSdk 26, targetSdk 35) · pachet `com.vault.offline`

## Descărcare
**[Vault-2.2.1.apk](https://github.com/BIV9925/VAULT/raw/main/apk/Vault-2.2.1.apk)** · pachet `com.vault.offline`, versiunea 2.2.1

SHA-256: `b03ff57c689f291edfbeb9cc80817a4a0f8d7e31ff4602c09851d066f6c4efd1`
(verifici cu `sha256sum Vault-2.2.1.apk`; amprenta e și în [`apk/SHA256SUMS.txt`](apk/SHA256SUMS.txt)).

APK-ul este semnat cu cheia de release a autorului (certificat `CN=Vault, O=BIV9925`, SHA-256 `47:65:DE:81:E8:1B:32:79:B9:C2:31:2E:29:87:AB:AF:36:4A:7E:D6:14:F4:96:9F:06:9D:18:EB:AD:01:43:E5`).
Versiunile până la 2.2.0 erau semnate cu o cheie de dezvoltare (debug).

### Ai instalat 2.2.0 sau mai veche? Fă backup, apoi dezinstalează o singură dată
Android acceptă o actualizare doar dacă e semnată cu aceeași cheie ca aplicația instalată. Versiunile până la 2.2.0
erau semnate cu o cheie debug, iar 2.2.1 cu cheia de release, deci actualizarea directă dă eroarea
„Aplicația nu a fost instalată” / „pachetul intră în conflict”. **Dezinstalarea șterge seiful**, deci respectă ordinea:
1. în Vault 2.2.0: Setări › **Exportă backup JSON criptat**, alege o parolă pentru backup și salvează fișierul (de ex. în Download);
2. așteaptă mesajul că backup-ul a fost salvat și verificat, apoi notează parola backup-ului și parola principală a seifului.
   **Restaurarea cere ambele parole.** Dacă parola principală e salvată doar în Vault, deschide intrarea și scrie-o pe hârtie acum, înainte de pasul 3;
3. dezinstalează Vault (Setări › Aplicații › Vault › Dezinstalează);
4. instalează 2.2.1 (în Obtainium: șterge Vault din listă și adaugă-l din nou);
5. în Vault 2.2.1: **Importă backup JSON criptat** (la primul ecran sau din Setări), apoi reactivează Vault la Setări Android › Autofill și deblocarea biometrică.

De aici încolo, toate actualizările se instalează normal, peste versiunea existentă, fără să pierzi date.

> **Parola principală nu se poate recupera.** Nu o păstra doar în Vault: scrie-o pe hârtie, ținută acasă.
> Fără ea, nici seiful, nici backup-ul nu mai pot fi deschise (nu există „ușă din spate”).

## Ce face
| Funcție | Cum funcționează |
|---|---|
| Seif criptat | Parola principală (min. 14 caractere) → Argon2id (64 MiB, 3 iterații) → cheie AES-256-GCM. Datele stau în spațiul privat al aplicației. |
| Deblocare biometrică | Opțională, prin Android Keystore. Se dezactivează singură dacă adaugi o amprentă nouă. |
| Autentificări și note | Favorite, foldere, note pe fiecare autentificare, istoric de parole (ultimele 10). |
| Coduri 2FA (TOTP) | Cheie Base32 sau link `otpauth://`, SHA-1/256/512, 6–8 cifre; o atingere copiază codul (se șterge din clipboard după 30 s). |
| Generator și verificare parole | Generator local; evaluare euristică a puterii parolelor, fără baze de date online. |
| Autocompletare (autofill) | Serviciu de completare Android: completează doar pe site-ul sau aplicația potrivită, nu pe pagini `http` necriptate. Când seiful e blocat apare „Deblochează Vault”; dacă nimic nu se potrivește, „Alege din Vault”. |
| Import CSV | Bitwarden, Chrome/Edge, Firefox, 1Password, LastPass, KeePass. Ignoră dublurile; îți propune apoi să ștergi fișierul CSV. |
| Backup | Fișier JSON criptat cu Argon2id + AES-256-GCM, salvat unde alegi tu. |
| Protecție ecran | Blocarea capturilor de ecran, ascunderea în lista de aplicații recente, blocare automată (30 s – 15 min), întârziere după parole greșite. |

Ce date rămân pe telefon (adică toate): **[PRIVACY.md](PRIVACY.md)**. Verificarea de securitate a codului: **[SECURITY-AUDIT.md](SECURITY-AUDIT.md)**.

## Compilare
Poți compila singur, de exemplu pe telefon în Termux cu Debian:
```bash
git clone https://github.com/BIV9925/VAULT.git
cd VAULT
AAPT2=/usr/local/bin/aapt2-arm64-v8a bash build.sh
```
Cerințe, pași completi și cheia de semnare: **[BUILD.md](BUILD.md)**.

Teste automate (Base32, TOTP cu vectorii oficiali RFC 6238, import CSV), pe orice calculator cu Java:
```bash
bash tests/run.sh
```

## Istoric
Ce s-a schimbat în fiecare versiune: **[CHANGELOG.md](CHANGELOG.md)**.

## Limitări (oneste)
- Nu există scanare de cod QR pentru 2FA (ar cere acces la cameră): introduci cheia sau linkul `otpauth://`.
- Codurile 2FA nu se completează automat; se copiază cu o atingere.
- Nu sunt implementate Credential Manager (passkeys), sugestii în bara tastaturii și salvarea automată după login.
- Potrivirea domeniilor la autofill nu folosește lista „public suffix”: nu salva un sufix partajat gol (ex. `github.io`).
- Dacă parola și codul 2FA ale unui cont stau în același seif, cine deschide seiful are ambii factori.
- Un telefon cu root sau un program malițios cu acces la Accesibilitate poate citi ecranul; nicio aplicație nu se poate apăra complet de asta.

## Licență
Codul Vault este publicat sub **[PolyForm Strict License 1.0.0](LICENSE.md)**.
Pe scurt: poți citi codul și îl poți folosi în scop personal sau necomercial, dar **nu ai voie să-l modifici,
să faci lucrări derivate sau să-l redistribui**. Textul licenței este cel care contează, nu acest rezumat.

Required Notice: Copyright (c) 2026 BIV9925 (https://github.com/BIV9925/VAULT)

Licența se aplică doar codului scris pentru Vault. Biblioteca Bouncy Castle (`bcprov-jdk18on` 1.80), descărcată
la compilare de pe Maven Central, își păstrează licența proprie (MIT, Legion of the Bouncy Castle Inc.).

---

<a id="english"></a>
## English

**Vault is an offline password manager for Android.** Passwords, secure notes and 2FA codes are stored only on the phone,
encrypted with Argon2id + AES-256-GCM. No account, no cloud, no analytics, and the app has **no INTERNET permission**.

- **Vault:** logins and notes with favorites, folders and password history; optional biometric unlock via Android Keystore.
- **2FA (TOTP, RFC 6238):** Base32 secret or `otpauth://` link; tap to copy (clipboard cleared after 30 s).
- **Autofill:** Android AutofillService with exact domain / app matching, no filling on plain `http` pages,
  "Unlock Vault" when locked and "Pick from Vault" when nothing matches.
- **Import / backup:** CSV import from Bitwarden, Chrome/Edge, Firefox, 1Password, LastPass, KeePass; encrypted JSON backups.
- **Screen protection:** screenshot blocking, hidden Recents preview, auto-lock, unlock throttling.

**Signing:** from 2.2.1 Vault is signed with the author's release key. If you have 2.2.0 or older (debug-signed),
export an encrypted backup first, uninstall once (this erases the vault), install 2.2.1 and import the backup.
Later updates install normally.

**Download:** [Vault-2.2.1.apk](https://github.com/BIV9925/VAULT/raw/main/apk/Vault-2.2.1.apk) (release-signed), SHA-256 `b03ff57c689f291edfbeb9cc80817a4a0f8d7e31ff4602c09851d066f6c4efd1`.

**Build:** `bash build.sh` in Termux/Debian (JDK, Android SDK platform 36, build-tools 36, ARM64 AAPT2). Details in [BUILD.md](BUILD.md) (Romanian).

**License:** [PolyForm Strict 1.0.0](LICENSE.md). The source is public so anyone can read and audit it, but it may not be
modified, used to make derivative works, or redistributed. Bouncy Castle keeps its own MIT license.
