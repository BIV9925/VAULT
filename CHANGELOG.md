# Istoricul versiunilor Vault

Versiunile sunt trecute de la cea mai nouă la cea mai veche.

## 2.2.1 (versionCode 5)
- **Semnat cu cheia de release a autorului**, nu cu cheia debug. Cine are 2.2.0 sau mai veche trebuie să exporte un backup criptat, să dezinstaleze o singură dată și să importe backup-ul (vezi README); actualizările următoare se instalează normal.
- `build.sh` folosește automat cheia din `~/chei/vault-release.jks`, cere parola la tastatură, o trimite lui `apksigner` prin mediu (nu în linia de comandă) și refuză o cheie „release” care e de fapt cheia debug. Parola implicită `android` se folosește doar pentru cheile debug.

## 2.2.0 (versionCode 4)
- Numărul versiunii apare în APK (`versionName` / `versionCode`) și jos, în Setări.
- **„Alege din Vault”:** dacă nicio autentificare nu se potrivește cu site-ul sau aplicația, poți alege manual dintr-o listă cu căutare.
- Dacă ai scris adresa site-ului în câmpul Titlu, ea este folosită la potrivire și se mută automat în câmpul Site la salvare.
- Numele afișat al aplicației este acum „Vault” (în lansator, în lista de servicii autofill și în texte).
- `build.sh` produce `dist/Vault-<versiune>.apk`, ia cheia de semnare din afara depozitului și acceptă doar Bouncy Castle-ul oficial de pe Maven Central.

## 2.1
- **Autofill cu seiful blocat:** apare sugestia „Deblochează Vault” chiar în câmpul de login; după parola principală sau biometrie, autentificarea potrivită se completează.
- Cu seiful deblocat apare lista autentificărilor potrivite exact cu site-ul sau aplicația, cu titlu și utilizator.
- Detectare mai bună a câmpurilor: tip parolă/email, atributele HTML din browsere (`type`, `autocomplete`), utilizatorul dedus înaintea parolei; ignoră căutarea și formularele de înregistrare.
- Nu completează pe pagini `http` necriptate și nici în Vault însuși.

## 2.0
- **Design nou:** accent violet, teme Luminoasă / Întunecată, siglă și pictogramă noi, iconițe vectoriale unitare, ecran principal compact cu căutare, filtre și buton „+”.
- Bară de jos cu indicator „pastilă”; comutatoare și glisor vizibile în ambele teme; butoanele pereche nu se mai taie.
- **Coduri 2FA (TOTP, RFC 6238)** cu filă proprie și inel de numărătoare inversă.
- Favorite, foldere, note pe fiecare autentificare, **istoric de parole** (ultimele 10).
- **Schimbarea parolei principale** (sare și cheie noi; dezactivează deblocarea biometrică).
- **Import CSV** (Bitwarden, Chrome/Edge, Firefox, 1Password, LastPass, KeePass).
- Selectorul de limbă este o listă (dialog).
- Teste automate pentru Base32, TOTP și import CSV (`tests/run.sh`).

## 1.x – audit de securitate
Remedieri din [SECURITY-AUDIT.md](SECURITY-AUDIT.md), printre care: blocare automată reală în fundal, potrivire autofill strictă
pe domeniu, interfața exclusă din alte servicii de autofill, dialoguri protejate la capturi de ecran, golirea sigură a clipboard-ului,
întârziere progresivă după parole greșite, confirmare și limită de mărime la importul unui backup.
