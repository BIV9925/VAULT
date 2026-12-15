# Confidențialitate – ce pleacă din telefon

*[English below](#english)*

**Nimic.** Vault nu are permisiunea `INTERNET`, deci Android nu-i permite să se conecteze la rețea.
Nu are cont, server, statistici (analytics), reclame sau rapoarte de erori. Autorul Vault nu primește nicio dată de la aplicație.
Singura permisiune cerută este `USE_BIOMETRIC` (deblocare cu amprenta / fața, opțională).

## Unde stau datele
| Ce | Unde | Cum e protejat |
|---|---|---|
| Seiful (parole, note, coduri 2FA, istoric parole) | Spațiul privat al aplicației | Criptat cu AES-256-GCM; cheia derivă din parola principală cu Argon2id. Parola principală nu este salvată nicăieri. |
| Deblocarea biometrică | Android Keystore (hardware, dacă telefonul îl are) | Cheia nu poate fi extrasă; se invalidează dacă adaugi o amprentă nouă. |
| Backup Android / Google | — | Dezactivat (`allowBackup="false"`, reguli de extragere care exclud tot). Seiful nu ajunge în backup-ul Google. |
| Backup Vault | Fișierul pe care îl alegi tu (de ex. în Descărcări) | JSON criptat cu Argon2id + AES-256-GCM și parola de backup (min. 14 caractere). |

## Lucruri de știut
- **Import CSV:** fișierul CSV exportat din alt manager de parole este **text clar**. După import, Vault îți propune să-l ștergi; șterge-l și din coșul de gunoi.
- **Clipboard:** parolele și codurile copiate sunt marcate ca sensibile și se șterg după 30 s. Unele tastaturi au totuși propriul istoric de clipboard.
- **Autofill:** sugestia „Deblochează Vault” apare în câmpurile de login și arată doar că Vault este instalat; nu dezvăluie date. Vault completează numai pe site-ul / aplicația salvată și niciodată pe pagini `http` necriptate.
- **Dezinstalarea șterge seiful.** Păstrează un backup criptat.

Codul este public în acest depozit, deci oricine poate verifica ce face aplicația (vezi și [SECURITY-AUDIT.md](SECURITY-AUDIT.md)).

---

<a id="english"></a>
## English – what leaves the phone

**Nothing.** Vault has no `INTERNET` permission, so Android does not let it reach the network. No account, server, analytics,
ads or crash reports; the author receives no data. The only permission is `USE_BIOMETRIC` (optional biometric unlock).

- **Vault data** (logins, notes, 2FA secrets, password history) is stored in app-private storage, encrypted with AES-256-GCM
  using a key derived from your master password with Argon2id. The master password is never stored.
- **Biometric unlock** uses a non-exportable Android Keystore key.
- **Android/Google backup is disabled**, so the vault never goes to Google backups.
- **Vault backups** are encrypted JSON files saved where you choose.
- **CSV imports** are plain text outside the app: delete the file after importing. Copied secrets are marked sensitive and cleared after 30 s.
