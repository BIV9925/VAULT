# Raport de audit — Vault

## Concluzie scurtă

**Nu am găsit cod malițios și nici portițe de tip „backdoor" în aplicație.** Am găsit însă mai multe
slăbiciuni reale de securitate și mai multe erori; cele de mai jos au fost remediate în această versiune.

Ce am verificat concret (întreg codul sursă Java, resursele XML, manifestul, `build.sh`):

| Verificare | Rezultat |
|---|---|
| Permisiuni în manifest | Doar `USE_BIOMETRIC`. **Fără INTERNET**, fără stocare externă, fără acces la contacte/SMS |
| Cod de rețea (`HttpURLConnection`, `Socket`, `okhttp`, `WebView`) | Niciunul |
| Execuție de comenzi, reflexie, încărcare dinamică de cod, cod nativ | Niciunul |
| Logare (`Log.*`, `printStackTrace`) | Niciuna → nicio scurgere prin logcat |
| Backup Android (`allowBackup`, reguli de extragere) | Dezactivat / exclus complet |
| Trafic necriptat | Interzis (`usesCleartextTraffic=false`) |
| Componente exportate | `MainActivity` (necesar pentru launcher) și `VaultAutofillService` (protejat cu `BIND_AUTOFILL_SERVICE`, corect) |
| Criptografie | Argon2id + AES-256-GCM, nonce aleator de 12 octeți, sare de 16 octeți, parametri KDF fixați la import (previne atacuri de epuizare a memoriei). Corect |

Notă de onestitate: nu am putut **compila** proiectul în mediul meu (lipsesc `android.jar` și `aapt2`). Am verificat sintaxa Java
cu compilatorul din JDK, am validat toate resursele XML, referințele `R.*` și path-urile vectoriale. Prima ta compilare
reală este testul final; dacă apare o eroare, trimite-mi textul ei.

## Probleme găsite și remediate

| # | Gravitate | Problemă | Remediere |
|---|---|---|---|
| 1 | **Mare** | **Blocarea automată nu funcționa în fundal.** Seiful se bloca doar când reveneai în aplicație. Dacă nu o mai deschideai, rămânea deblocat în memorie, iar autofill continua să ofere parole | Temporizator real pe firul principal, independent de Activity; selectabil în Setări (30 s / 1 / 5 / 15 min) |
| 2 | **Mare** | **Autofill: potrivire de domeniu prea largă.** Se potrivea și invers (subdomeniu salvat ↔ domeniu părinte). Un pachet de browser salvat oferea parola pe **orice** site | Doar domeniu identic sau subdomeniu al celui salvat; pe pagini web se ignoră potrivirea după pachet; fără oferire pe pagini `http` necriptate |
| 3 | Medie | Autofill putea **bloca serviciul** (excepție) la intrări fără utilizator/parolă completabile | Se sare peste dataset-urile goale |
| 4 | Medie | Câmpurile din Vault aveau `autofillHints`, deci alte servicii de autofill (ex. Google) puteau vedea sau propune salvarea parolelor tastate aici; tastatura putea „învăța" parolele | Interfața este exclusă din autofill; tastatura primește `NO_PERSONALIZED_LEARNING` |
| 5 | Medie | **Dialogurile nu erau protejate la capturi de ecran.** `FLAG_SECURE` al ferestrei principale nu se aplică dialogurilor, iar parola în clar apărea într-un dialog | Detaliile sunt pagină completă (protejată); toate dialogurile primesc `FLAG_SECURE` |
| 6 | Medie | Clipboard: parola generată nu se golea niciodată; golirea după 30 s eșua când aplicația era în fundal; valoarea apărea în previzualizarea clipboard-ului | Marcaj `IS_SENSITIVE`, golire pe ambele căi, `clearPrimaryClip()` |
| 7 | Medie | Nicio limitare a încercărilor de deblocare din interfață | Întârziere progresivă după 3 greșeli (5 s, 10 s, 20 s … max 15 min) |
| 8 | Medie | **Import backup înlocuia seiful curent fără avertisment** (pierdere de date) și fără limită de mărime (posibil OOM) | Confirmare explicită, limită 16 MiB |
| 9 | Mică | Atacuri de tip „tapjacking" (suprapunere peste ecran) | `filterTouchesWhenObscured` pe fereastra principală și dialoguri |
| 10 | Mică | Biometrie: după adăugarea unei noi amprente, cheia devine invalidă și deblocarea eșua cu mesaj vag | Se detectează invalidarea, se șterge cheia, mesaj clar |
| 11 | Mică | Evaluatorul de parole folosea regex pe intrări foarte lungi (blocare UI la tastare) | Analiză limitată la 256 de caractere |
| 12 | Eroare | `NullPointerException` în tab-ul Securitate dacă o intrare era coruptă | Rescris, cu verificări |
| 13 | Eroare | Titlurile introduse de utilizator treceau prin traducere (un element numit „Vault" devenea „Seif") | Datele utilizatorului nu mai sunt traduse |
| 14 | Eroare | În tema luminoasă, dialogurile aveau, din câte rezultă din cod, text închis pe fundal închis (greu de citit) | Teme de dialog separate pentru luminos / întunecat |
| 15 | Eroare | Butonul Înapoi din ecranul principal nu făcea nimic | Mută aplicația în fundal; din subpagini revine la listă |

## Riscuri rămase (nu le-am schimbat, dar trebuie să le știi)

1. **Keystore-ul de semnare nu este publicat.** El nu se află în acest depozit (`.gitignore` blochează `*.keystore`, `*.jks` etc.).
   Cine îl are poate semna un APK care se instalează *peste* aplicație și îi poate citi datele, deci păstrează-l doar local.
   Ideal: keystore propriu de release, cu parolă puternică, în afara proiectului.
2. **Biblioteca Bouncy Castle.** Jar-ul nu este inclus în depozit. `build.sh` descarcă `bcprov-jdk18on-1.80.jar` de pe
   Maven Central și refuză să compileze dacă amprenta SHA-256 nu este cea oficială
   (`e8ad209f8c58d291a37ca9750e9e9fac60596956c983e49dd8282381dd8b3249`).
3. Șirurile (JSON) din memorie nu pot fi suprascrise cu zerouri în Java; datele rămân în RAM cât seiful e deblocat.
4. Deblocarea face derivarea Argon2id pe firul principal (~1 s pe telefoane obișnuite).
5. Potrivirea domeniilor la autofill nu folosește lista „public suffix".
6. Un telefon cu root, sau cu un malware cu permisiuni de accesibilitate, poate citi ecranul. Nicio aplicație nu se poate apăra complet de asta.
7. Parola principală: minimum 14 caractere, fără verificare de putere obligatorie (indicatorul avertizează, nu blochează).


---

# Adăugire — versiunea 2 (design nou + funcții noi)

Codul nou a fost scris în aceeași regulă: **fără rețea, fără permisiuni noi** (manifestul este neschimbat: doar `USE_BIOMETRIC`).

| Funcție nouă | Unde se păstrează datele | Observații de securitate |
|---|---|---|
| Chei TOTP (2FA) | În seiful criptat (`totp` în fiecare element) | Sunt protejate la fel ca parolele (Argon2id + AES-256-GCM) și incluse în backup-urile criptate. **Atenție:** dacă parola și cheia 2FA sunt în același seif, cine îl deschide are ambii factori. Pentru conturi critice, ține 2FA într-o aplicație separată |
| Cod 2FA copiat | Clipboard (marcat `IS_SENSITIVE`) | Se șterge după 30 s dacă nu s-a schimbat |
| Istoric parole | În seiful criptat (max. 10 / element) | Parolele vechi rămân în seif până ștergi elementul |
| Schimbare parolă principală | — | Verifică parola curentă (comparare în timp constant), sare nouă, rescriere atomică, revenire la starea veche dacă salvarea eșuează; cheia biometrică veche se șterge |
| Import CSV | CSV-ul este **text clar** în afara aplicației | Cere confirmare, limită 16 MiB, elimină dublurile, anulează totul dacă salvarea eșuează, apoi propune ștergerea fișierului sursă. Șterge-l oricum din Fișiere/Descărcări și din coșul de gunoi |
| Foaie de jos / dialoguri noi | — | Au `FLAG_SECURE` (dacă „Blochează capturile" e activ) și `filterTouchesWhenObscured`, ca restul ferestrelor |
| Câmpuri de parolă cu ochi (arată/ascunde) | — | Rămân excluse din autofill și cu `NO_PERSONALIZED_LEARNING` |

**Verificat automat (JDK, fără Android):** 57 de teste trec — vectorii oficiali RFC 6238 (SHA-1, SHA-256, SHA-512), decodare Base32 RFC 4648,
parsare `otpauth://` (respinge HOTP, algoritmi necunoscuți, cifre/perioade nepermise, chei prea scurte) și import CSV (ghilimele, virgule și
rânduri noi în câmpuri, BOM, delimitatori `;`/tab).

**Neverificat aici:** compilarea completă și rularea pe un telefon (lipsesc `android.jar` și `aapt2` în mediul meu). Aspectul final îl vezi doar pe telefon.

**Riscuri noi / rămase**
- Cod QR 2FA: nu este suportat (fără cameră = fără permisiune nouă).
- Datele șterse din seif rămân în memoria RAM cât timp procesul trăiește (limitare Java).


## Adăugire — autofill cu deblocare (v2.1)
- Noua `AutofillAuthActivity` este **neexportată**: poate fi pornită doar prin `PendingIntent`-ul creat de serviciul propriu (explicit, deci nu poate fi redirecționat). Pe Android 12+ `PendingIntent` trebuie să fie mutabil, cerință a sistemului de autofill.
- Folosește același `FLAG_SECURE`, aceeași protecție la „tapjacking" și **aceeași limitare a încercărilor** (contor comun în preferințe) ca ecranul principal.
- Sugestia „Deblochează Vault" apare în orice câmp de login din orice aplicație (ca la Bitwarden) și arată doar că Vault este instalat; nu dezvăluie date. Nu apare pe pagini `http`.
- După deblocare din autofill, seiful se blochează automat după timpul din Setări; nu rămâne deschis.
- Riscul rămas: orice serviciu de autofill vede structura ecranului pe care îl completează (inerent sistemului Android).
- Neverificat aici: rularea pe telefon (nu am `android.jar`). Autofill-ul depinde mult de aplicația/browserul țintă; dacă un site nu primește sugestii, spune-mi care.

**v2.2.0 — „Alege din Vault".** Când nu există potrivire, utilizatorul poate alege manual o autentificare; aceasta ocolește verificarea de domeniu **doar printr-o acțiune explicită a utilizatorului** (ca la Bitwarden). Pe site-uri de phishing, alegerea manuală a unei parole le-ar expune: verifică adresa înainte de a alege.
