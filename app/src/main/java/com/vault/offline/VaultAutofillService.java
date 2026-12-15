package com.vault.offline;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.os.CancellationSignal;
import android.service.autofill.AutofillService;
import android.service.autofill.FillCallback;
import android.service.autofill.FillContext;
import android.service.autofill.FillRequest;
import android.service.autofill.FillResponse;
import android.service.autofill.SaveCallback;
import android.service.autofill.SaveRequest;
import android.view.autofill.AutofillId;
import android.widget.RemoteViews;
import org.json.JSONArray;
import java.util.ArrayList;
import java.util.List;

/**
 * Offers saved logins in other apps and in browsers.
 *  - Vault unlocked: one suggestion per login whose web domain (or app package) matches exactly.
 *  - Vault locked: a single "Unlock Vault" suggestion; after unlocking, the matching logins are filled.
 * A package match is never used for a browser page, and plain-http pages get nothing.
 */
public class VaultAutofillService extends AutofillService {
    private static int requestCounter = 0;

    @Override
    public void onFillRequest(FillRequest request, CancellationSignal cancellationSignal, FillCallback callback) {
        List<FillContext> contexts = request.getFillContexts();
        if (contexts == null || contexts.isEmpty()) { callback.onSuccess(null); return; }
        AutofillMatcher.Screen screen = AutofillMatcher.parse(
                contexts.get(contexts.size() - 1).getStructure(), getPackageName());
        if (!screen.hasFields()) { callback.onSuccess(null); return; }

        JSONArray entries = VaultStore.unlockedEntries();
        if (entries != null) {
            FillResponse matched = AutofillMatcher.buildResponse(this, entries, screen);
            if (matched != null) { callback.onSuccess(matched); return; }
            // Unlocked but nothing matches: let the user pick a login by hand (like Bitwarden's search).
            if (screen.isWebPage() && screen.insecureWeb) { callback.onSuccess(null); return; }
            callback.onSuccess(authResponse(screen, "Pick from Vault", "Tap to choose a login"));
            return;
        }
        // Locked. Only ask to unlock when a fill could actually happen (page is not plain http).
        if (screen.isWebPage() && screen.insecureWeb) { callback.onSuccess(null); return; }
        callback.onSuccess(authResponse(screen, "Unlock Vault", "Tap to unlock and fill in"));
    }

    private FillResponse authResponse(AutofillMatcher.Screen s, String label, String sublabel) {
        if (!VaultStore.vaultFileExists(this)) return null;
        Intent intent = new Intent(this, AutofillAuthActivity.class);
        intent.putExtra(AutofillAuthActivity.EXTRA_PACKAGE, s.packageName);
        intent.putExtra(AutofillAuthActivity.EXTRA_DOMAINS, s.domains.toArray(new String[0]));
        intent.putExtra(AutofillAuthActivity.EXTRA_USER_ID, s.usernameId);
        intent.putExtra(AutofillAuthActivity.EXTRA_PASS_ID, s.passwordId);

        // The system adds extras to this PendingIntent, so Android 12+ requires it to be mutable.
        // The intent is explicit (our own activity), so no other app can redirect it.
        int flags = PendingIntent.FLAG_CANCEL_CURRENT;
        if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
        PendingIntent pi = PendingIntent.getActivity(this, ++requestCounter, intent, flags);

        List<AutofillId> ids = new ArrayList<>();
        if (s.usernameId != null) ids.add(s.usernameId);
        if (s.passwordId != null) ids.add(s.passwordId);
        RemoteViews view = AutofillMatcher.presentation(this, AutofillMatcher.tr(this, label),
                AutofillMatcher.tr(this, sublabel));
        return new FillResponse.Builder()
                .setAuthentication(ids.toArray(new AutofillId[0]), pi.getIntentSender(), view)
                .build();
    }

    @Override public void onSaveRequest(SaveRequest request, SaveCallback callback) {
        // Vault never saves from other apps automatically.
        callback.onSuccess();
    }
}
