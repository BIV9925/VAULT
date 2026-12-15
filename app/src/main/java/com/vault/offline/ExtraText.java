package com.vault.offline;

import java.util.HashMap;
import java.util.Map;

/**
 * Romanian strings for the redesigned screens. Other languages fall back to the
 * English text (or to the older LocaleText table where a key already exists there).
 * All text is bundled locally; nothing is fetched from the network.
 */
final class ExtraText {
    private ExtraText() {}

    private static final Map<String, String> RO = new HashMap<>();

    private static void p(String en, String ro) { RO.put(en, ro); }

    static {
        // Lock screens
        p("Create your vault", "Creează seiful");
        p("Your passwords stay on this device.", "Parolele tale rămân pe acest dispozitiv.");
        p("Master password (14+ characters)", "Parola principală (minim 14 caractere)");
        p("Confirm master password", "Confirmă parola principală");
        p("Create secure vault", "Creează seiful securizat");
        p("Import encrypted backup", "Importă backup criptat");
        p("Argon2id + AES-256-GCM • No account • No cloud", "Argon2id + AES-256-GCM • Fără cont • Fără cloud");
        p("Use a long phrase you can remember. It cannot be recovered if lost.",
          "Folosește o frază lungă pe care o ții minte. Nu poate fi recuperată dacă o pierzi.");
        p("Use at least 14 characters.", "Folosește cel puțin 14 caractere.");
        p("Passwords do not match.", "Parolele nu coincid.");
        p("Welcome back", "Bine ai revenit");
        p("Enter your master password to unlock Vault.", "Introdu parola principală pentru a debloca Vault.");
        p("Master password", "Parola principală");
        p("Unlock vault", "Deblochează seiful");
        p("Unlock with biometrics", "Deblochează cu biometrie");
        p("Unlock failed. Check your password or backup.", "Deblocare eșuată. Verifică parola sau backup-ul.");
        p("Too many attempts. Try again in", "Prea multe încercări. Încearcă din nou în");
        p("Biometric unlock failed. Use master password.", "Deblocarea biometrică a eșuat. Folosește parola principală.");

        // Common
        p("Back", "Înapoi");
        p("Edit", "Editează");
        p("Delete", "Șterge");
        p("Copy", "Copiază");
        p("Show", "Arată");
        p("Hide", "Ascunde");
        p("Close", "Închide");
        p("Continue", "Continuă");
        p("Restore", "Restaurează");
        p("Untitled", "Fără titlu");
        p("Copied. Clipboard will be cleared after 30 seconds if unchanged.",
          "Copiat. Clipboard-ul se golește după 30 de secunde dacă nu s-a schimbat.");

        // Home / lists
        p("All good", "Totul în regulă");
        p("Needs attention", "Necesită atenție");
        p("Items", "Elemente");
        p("Weak", "Slabe");
        p("Reused", "Reutilizate");
        p("Weak password", "Parolă slabă");
        p("Reused password", "Parolă reutilizată");
        p("No matching items.", "Niciun rezultat.");
        p("Search name, username or website", "Caută nume, utilizator sau site");
        p("Logins", "Autentificări");

        // Detail + form
        p("Username or email", "Utilizator sau e-mail");
        p("Website", "Site web");
        p("Folder", "Dosar");
        p("Note", "Notă");
        p("Private note", "Notă privată");
        p("This password is weak. Consider changing it.", "Această parolă este slabă. Ia în calcul schimbarea ei.");
        p("This password is also used by other items.", "Această parolă este folosită și de alte elemente.");
        p("Delete password?", "Ștergi parola?");
        p("Delete secure note?", "Ștergi nota securizată?");
        p("This login will be permanently removed from this vault.", "Această autentificare va fi ștearsă definitiv din seif.");
        p("This note will be permanently removed from this vault.", "Această notă va fi ștearsă definitiv din seif.");
        p("Item deleted.", "Element șters.");
        p("Item no longer exists.", "Elementul nu mai există.");
        p("New secure note", "Notă securizată nouă");
        p("Save a private note in your encrypted vault.", "Salvează o notă privată în seiful criptat.");
        p("Enter your password manually or generate a strong one.", "Introdu parola manual sau generează una puternică.");
        p("Edit item", "Editează elementul");
        p("Update the details of this item.", "Actualizează detaliile acestui element.");
        p("Title", "Titlu");
        p("Website or service name", "Site sau nume serviciu");
        p("Note title", "Titlul notei");
        p("Username or email (optional)", "Utilizator sau e-mail (opțional)");
        p("Website address (optional)", "Adresa site-ului (opțional)");
        p("Folder / category (optional)", "Dosar / categorie (opțional)");
        p("Android app package (optional)", "Pachet aplicație Android (opțional)");
        p("Android app package (for autofill)", "Pachet aplicație Android (pentru autofill)");
        p("Write your private note", "Scrie nota ta privată");
        p("Enter password", "Introdu parola");
        p("Generate a strong password", "Generează o parolă puternică");
        p("Advanced options", "Opțiuni avansate");
        p("Use this only if the app has no website. It must match the Android package name exactly.",
          "Folosește doar dacă aplicația nu are site web. Trebuie să coincidă exact cu numele pachetului Android.");
        p("Save password", "Salvează parola");
        p("Save secure note", "Salvează nota securizată");
        p("Save changes", "Salvează modificările");
        p("Add a title before saving.", "Adaugă un titlu înainte de salvare.");
        p("Enter a password or use Generate a strong password.", "Introdu o parolă sau generează una puternică.");
        p("Secure note saved.", "Notă securizată salvată.");
        p("Password saved in your vault.", "Parola a fost salvată în seif.");
        p("Changes saved.", "Modificări salvate.");
        p("Enter a password to check its strength.", "Introdu o parolă pentru a verifica puterea ei.");
        p("Very Weak", "Foarte slabă");
        p("Weak ", "Slabă ");
        p("Fair", "Medie");
        p("Strong", "Puternică");
        p("Very Strong", "Foarte puternică");

        // Security tab
        p("Security", "Securitate");
        p("Offline password-pattern analysis. No breach lookup.", "Analiză offline a parolelor. Fără verificare în baze de date de breșe.");
        p("NEEDS ATTENTION", "NECESITĂ ATENȚIE");
        p("No issues found.", "Nu au fost găsite probleme.");
        p("Ratings use offline heuristics for common passwords, keyboard patterns, sequences, repetition and estimated guessing resistance. They cannot confirm whether a password appeared in a data breach.",
          "Evaluările folosesc euristici offline pentru parole comune, tipare de tastatură, secvențe, repetiții și rezistență estimată. Nu pot confirma dacă o parolă a apărut într-o breșă de date.");

        // Generator
        p("Generator", "Generator");
        p("Create strong passwords locally.", "Creează parole puternice, local.");
        p("Password", "Parolă");
        p("Passphrase", "Frază-parolă");
        p("Length", "Lungime");
        p("Words", "Cuvinte");
        p("Uppercase A–Z", "Majuscule A–Z");
        p("Lowercase a–z", "Litere mici a–z");
        p("Numbers 0–9", "Cifre 0–9");
        p("Symbols", "Simboluri");
        p("Exclude ambiguous characters", "Exclude caractere ambigue");
        p("Generate", "Generează");
        p("Copy password", "Copiază parola");
        p("Copied to clipboard.", "Copiat în clipboard.");

        // Settings
        p("Manage your local vault.", "Gestionează seiful local.");
        p("Light", "Luminos");
        p("Dark", "Întunecat");
        p("Theme", "Temă");
        p("SECURITY", "SECURITATE");
        p("Auto-lock", "Blocare automată");
        p("Locks the vault after this time in the background.", "Blochează seiful după acest timp în fundal.");
        p("Biometric unlock", "Deblocare biometrică");
        p("Use fingerprint or face. Your master password stays the recovery method.",
          "Folosește amprenta sau fața. Parola principală rămâne metoda de recuperare.");
        p("Biometric unlock enabled.", "Deblocarea biometrică a fost activată.");
        p("Biometric unlock disabled.", "Deblocarea biometrică a fost dezactivată.");
        p("Block screenshots", "Blochează capturile de ecran");
        p("Blocks Android screenshots and most screen recordings inside Vault.",
          "Blochează capturile de ecran și majoritatea înregistrărilor ecranului în Vault.");
        p("Hide app preview", "Ascunde previzualizarea aplicației");
        p("Hides Vault content in Android Recents while the app is in background.",
          "Ascunde conținutul Vault în lista de aplicații recente.");
        p("Screenshot blocking enabled.", "Blocarea capturilor de ecran este activă.");
        p("Screenshot blocking disabled.", "Blocarea capturilor de ecran este dezactivată.");
        p("App preview protection enabled.", "Protecția previzualizării este activă.");
        p("App preview protection disabled.", "Protecția previzualizării este dezactivată.");
        p("BACKUP", "BACKUP");
        p("Export encrypted JSON backup", "Exportă backup JSON criptat");
        p("Import encrypted JSON backup", "Importă backup JSON criptat");
        p("Saved as an encrypted file with its own password.", "Se salvează ca fișier criptat, cu parolă proprie.");
        p("Replaces the current vault with a backup.", "Înlocuiește seiful curent cu un backup.");
        p("AUTOFILL", "AUTOFILL");
        p("Set Vault as Android autofill service", "Setează Vault ca serviciu autofill Android");
        p("Autofill works while the vault is unlocked.", "Autofill funcționează cât timp seiful este deblocat.");
        p("Lock vault", "Blochează seiful");
        p("Vault stores encrypted data in app-private storage and never uses the network. The master password cannot be recovered if lost, so keep an encrypted backup in a separate safe place.",
          "Vault păstrează datele criptate în spațiul privat al aplicației și nu folosește rețeaua. Parola principală nu poate fi recuperată dacă o pierzi, deci păstrează un backup criptat într-un loc sigur, separat.");

        // Backup dialogs
        p("Protect backup", "Protejează backup-ul");
        p("This password is independent from your vault master password. You will need it to open this backup.",
          "Această parolă este independentă de parola principală a seifului. O vei folosi pentru a deschide backup-ul.");
        p("New backup password (14+ characters)", "Parolă nouă backup (minim 14 caractere)");
        p("Confirm backup password", "Confirmă parola backup-ului");
        p("Passwords must match and contain at least 14 characters.", "Parolele trebuie să coincidă și să aibă minim 14 caractere.");
        p("Decrypt backup", "Decriptează backup-ul");
        p("Enter the separate password used when this backup was created.", "Introdu parola separată folosită la crearea acestui backup.");
        p("Backup password", "Parola backup-ului");
        p("Unlock restored vault", "Deblochează seiful restaurat");
        p("Now enter the master password that protects the vault itself.", "Introdu acum parola principală care protejează seiful.");
        p("Vault master password", "Parola principală a seifului");
        p("Replace current vault?", "Înlocuiești seiful curent?");
        p("Restoring a backup replaces every item in the current vault. This cannot be undone.",
          "Restaurarea unui backup înlocuiește toate elementele din seiful curent. Nu se poate anula.");
        p("Backup restored. Re-enable biometric unlock if desired.", "Backup restaurat. Reactivează deblocarea biometrică dacă dorești.");
        p("Restore failed. Check the vault password and backup.", "Restaurarea a eșuat. Verifică parola seifului și backup-ul.");
        p("Backup decryption failed. Check the backup password.", "Decriptarea a eșuat. Verifică parola backup-ului.");
        p("Backup file is too large.", "Fișierul de backup este prea mare.");

        // v2 additions (2FA, folders, CSV import, change password)
        p("Pick from Vault", "Alege din Vault");
        p("Tap to choose a login", "Atinge pentru a alege o autentificare");
        p("Choose a login", "Alege o autentificare");
        p("Search", "Caută");
        p("This login has nothing to fill in.", "Această autentificare nu are nimic de completat.");
        p("Version", "Versiune");
        p("Unlock Vault", "Deblochează Vault");
        p("Tap to unlock and fill in", "Atinge pentru a debloca și completa");
        p("Unlock to fill in", "Deblochează pentru a completa pe");
        p("No saved login matches this site or app.", "Nicio autentificare salvată nu se potrivește cu acest site sau această aplicație.");
        p("Add item", "Adaugă element");
        p("Login", "Autentificare");
        p("A website or app password.", "Parola unui site sau a unei aplicații.");
        p("Private text, encrypted in your vault.", "Text privat, criptat în seif.");
        p("2FA code", "Cod 2FA");
        p("2FA codes", "Coduri 2FA");
        p("A one-time code generator (TOTP).", "Un generator de coduri unice (TOTP).");
        p("Add 2FA code", "Adaugă cod 2FA");
        p("New 2FA code", "Cod 2FA nou");
        p("Service name", "Numele serviciului");
        p("2FA secret or otpauth:// link", "Cheie 2FA sau link otpauth://");
        p("Paste the setup key shown by the website, or the otpauth:// link from its QR code.", "Lipește cheia de configurare afișată de site sau linkul otpauth:// din codul QR.");
        p("Not a valid 2FA secret.", "Cheie 2FA invalidă.");
        p("Current code", "Cod curent");
        p("One-time code (2FA)", "Cod unic (2FA)");
        p("The saved 2FA secret is not valid. Edit this item to fix it.", "Cheia 2FA salvată nu este validă. Editează elementul pentru a o corecta.");
        p("No 2FA codes yet. Add the setup key of a website to see its codes here.", "Încă nu ai coduri 2FA. Adaugă cheia de configurare a unui site ca să vezi aici codurile.");
        p("Tap a code to copy it. Hold to open the item.", "Atinge un cod ca să-l copiezi. Ține apăsat ca să deschizi elementul.");
        p("With 2FA", "Cu 2FA");
        p("Add to favorites", "Adaugă la favorite");
        p("Favorites", "Favorite");
        p("Notes (optional)", "Note (opțional)");
        p("Created", "Creat");
        p("Modified", "Modificat");
        p("Password history (%d)", "Istoric parole (%d)");
        p("Delete item?", "Ștergi elementul?");
        p("This item will be permanently removed from this vault.", "Acest element va fi eliminat definitiv din seif.");
        p("%d need attention", "%d necesită atenție");
        p("Review", "Vezi");
        p("No passwords to check yet.", "Nu există încă parole de verificat.");
        p("No weak or reused passwords found.", "Nu s-au găsit parole slabe sau reutilizate.");
        p("Change master password", "Schimbă parola principală");
        p("Re-encrypts the vault with a new password.", "Criptează din nou seiful cu o parolă nouă.");
        p("Current master password", "Parola principală curentă");
        p("New master password (14+ characters)", "Parola principală nouă (minim 14 caractere)");
        p("Confirm new master password", "Confirmă parola principală nouă");
        p("Biometric unlock will be turned off and must be enabled again. Keep a fresh encrypted backup.", "Deblocarea biometrică va fi oprită și trebuie activată din nou. Păstrează un backup criptat recent.");
        p("Change", "Schimbă");
        p("Wrong current password.", "Parola curentă este greșită.");
        p("The new password must be different.", "Parola nouă trebuie să fie diferită.");
        p("Master password changed. Re-enable biometric unlock if desired.", "Parola principală a fost schimbată. Reactivează deblocarea biometrică dacă dorești.");
        p("Import from CSV", "Importă din CSV");
        p("From Bitwarden, Chrome, Firefox, 1Password or LastPass. Adds to this vault.", "Din Bitwarden, Chrome, Firefox, 1Password sau LastPass. Se adaugă în acest seif.");
        p("A CSV export is NOT encrypted: anyone who can open the file can read every password. Import it, then delete the file.", "Un export CSV NU este criptat: oricine deschide fișierul poate citi toate parolele. Importă-l, apoi șterge fișierul.");
        p("Choose file", "Alege fișierul");
        p("Import", "Importă");
        p("Import %d items into this vault?", "Imporți %d elemente în acest seif?");
        p("%d empty rows will be skipped.", "%d rânduri goale vor fi ignorate.");
        p("Imported %d items (%d duplicates skipped).", "Au fost importate %d elemente (%d dubluri ignorate).");
        p("No importable items were found in this file.", "Nu s-au găsit elemente de importat în acest fișier.");
        p("Nothing new to import: all items already exist.", "Nimic nou de importat: toate elementele există deja.");
        p("Delete the CSV file?", "Ștergi fișierul CSV?");
        p("The file you imported contains your passwords in plain text. Delete it now.", "Fișierul importat conține parolele tale necriptate. Șterge-l acum.");
        p("Keep", "Păstrează");
        p("File deleted.", "Fișier șters.");
        p("Could not delete the file. Delete it manually from your Files app.", "Fișierul nu a putut fi șters. Șterge-l manual din aplicația Fișiere.");
        p("Open Android Settings and search for Autofill service.", "Deschide Setările Android și caută serviciul de completare automată.");
        p("Generated password", "Parolă generată");
    }

    /** Returns the Romanian text, or null when there is none. */
    static String translate(String value, String code) {
        if (!"ro".equals(code)) return null;
        return RO.get(value);
    }
}
