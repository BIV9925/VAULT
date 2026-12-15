package com.vault.offline;

import android.app.assist.AssistStructure;
import android.content.Context;
import android.os.Build;
import android.service.autofill.Dataset;
import android.service.autofill.FillResponse;
import android.text.InputType;
import android.util.Pair;
import android.view.View;
import android.view.autofill.AutofillId;
import android.view.autofill.AutofillValue;
import android.widget.RemoteViews;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Shared autofill logic: finds the username / password fields of a screen, decides which saved
 * logins may be offered (exact app package or web-domain match only) and builds the response.
 * Used both by the autofill service (vault unlocked) and by the unlock screen (vault was locked).
 */
final class AutofillMatcher {
    private AutofillMatcher() {}

    /** What was found on the screen the user is trying to fill. */
    static final class Screen {
        String packageName = "";
        final Set<String> domains = new HashSet<>();
        boolean insecureWeb = false;
        AutofillId usernameId, passwordId;

        boolean hasFields() { return usernameId != null || passwordId != null; }
        boolean isWebPage() { return !domains.isEmpty(); }
    }

    private static final class Candidate {
        AutofillId id;
        boolean password, user, editable;
    }

    // ------------------------------------------------------------------ screen analysis

    static Screen parse(AssistStructure structure, String ownPackage) {
        Screen s = new Screen();
        if (structure == null) return s;
        if (structure.getActivityComponent() != null) s.packageName = structure.getActivityComponent().getPackageName();
        if (ownPackage != null && ownPackage.equals(s.packageName)) return s; // never fill Vault itself

        List<Candidate> list = new ArrayList<>();
        for (int w = 0; w < structure.getWindowNodeCount(); w++) {
            AssistStructure.ViewNode root = structure.getWindowNodeAt(w).getRootViewNode();
            if (root == null) continue;
            collect(root, list, s);
        }

        // Prefer a password field, then the username field that belongs to it.
        int passIndex = -1;
        for (int i = 0; i < list.size(); i++) if (list.get(i).password) { passIndex = i; break; }
        if (passIndex >= 0) s.passwordId = list.get(passIndex).id;

        int userIndex = -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).user && !list.get(i).password) { userIndex = i; break; }
        }
        if (userIndex < 0 && passIndex > 0) {
            // No explicit username field: take the closest editable field before the password.
            for (int i = passIndex - 1; i >= 0; i--) {
                Candidate c = list.get(i);
                if (c.editable && !c.password) { userIndex = i; break; }
            }
        }
        if (userIndex >= 0) s.usernameId = list.get(userIndex).id;
        return s;
    }

    private static void collect(AssistStructure.ViewNode node, List<Candidate> out, Screen s) {
        String domain = node.getWebDomain();
        if (domain != null && !domain.trim().isEmpty()) {
            s.domains.add(normalizeHost(domain));
            if (Build.VERSION.SDK_INT >= 28) {
                String scheme = node.getWebScheme();
                if (scheme != null && "http".equalsIgnoreCase(scheme)) s.insecureWeb = true;
            }
        }
        AutofillId id = node.getAutofillId();
        if (id != null && node.getAutofillType() == View.AUTOFILL_TYPE_TEXT
                && node.getVisibility() == View.VISIBLE) {
            Candidate c = classify(node);
            if (c != null) out.add(c);
        }
        for (int i = 0; i < node.getChildCount(); i++) collect(node.getChildAt(i), out, s);
    }

    private static String lower(String v) { return v == null ? "" : v.toLowerCase(Locale.ROOT); }

    private static Candidate classify(AssistStructure.ViewNode n) {
        String hint = lower(n.getHint());
        String idEntry = lower(n.getIdEntry());
        String cls = lower(n.getClassName());
        int it = n.getInputType();
        int cl = it & InputType.TYPE_MASK_CLASS;
        int variation = it & InputType.TYPE_MASK_VARIATION;

        String htmlType = "", htmlAuto = "", htmlName = "";
        boolean htmlInput = false;
        if (n.getHtmlInfo() != null) {
            htmlInput = "input".equalsIgnoreCase(n.getHtmlInfo().getTag());
            List<Pair<String, String>> attrs = n.getHtmlInfo().getAttributes();
            if (attrs != null) {
                for (Pair<String, String> a : attrs) {
                    String k = lower(a.first), v = lower(a.second);
                    if (k.equals("type")) htmlType = v;
                    else if (k.equals("autocomplete")) htmlAuto = v;
                    else if (k.equals("name") || k.equals("id")) htmlName += " " + v;
                }
            }
        }

        boolean editable = cls.contains("edittext") || htmlInput || cl == InputType.TYPE_CLASS_TEXT;
        if (htmlInput && (htmlType.equals("hidden") || htmlType.equals("checkbox") || htmlType.equals("radio")
                || htmlType.equals("submit") || htmlType.equals("button") || htmlType.equals("search"))) return null;

        String all = hint + " " + idEntry + " " + htmlName;
        if (all.contains("search") || htmlType.equals("search")) return null;

        boolean password = false, user = false, newPassword = false;
        String[] hints = n.getAutofillHints();
        if (hints != null) {
            for (String h : hints) {
                String v = lower(h);
                if (v.contains("newpassword") || v.contains("new-password")) newPassword = true;
                else if (v.contains("password")) password = true;
                if (v.contains("username") || v.contains("email") || v.equals("phone")) user = true;
            }
        }
        if (htmlAuto.contains("new-password")) newPassword = true;
        if (htmlAuto.contains("current-password")) password = true;
        if (htmlAuto.contains("username") || htmlAuto.contains("email")) user = true;
        if (htmlType.equals("password")) password = true;
        if (htmlType.equals("email")) user = true;

        boolean pwInput = (cl == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
                || (cl == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        if (pwInput) password = true;
        if (cl == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)) user = true;

        if (!password && (all.contains("password") || all.contains("passwd") || all.contains("pwd"))) password = true;
        if (!user && (all.contains("user") || all.contains("email") || all.contains("login")
                || all.contains("account") || all.contains("identifier"))) user = true;

        if (newPassword && !password) return null;   // sign-up form: do not offer an existing login
        if (!password && !user && !editable) return null;

        Candidate c = new Candidate();
        c.id = n.getAutofillId();
        c.password = password;
        c.user = user && !password;
        c.editable = editable;
        return c;
    }

    // ------------------------------------------------------------------ matching

    static String normalizeHost(String value) {
        try {
            String candidate = value.trim();
            if (!candidate.contains("://")) candidate = "https://" + candidate;
            String host = android.net.Uri.parse(candidate).getHost();
            return host == null ? "" : host.toLowerCase(Locale.ROOT).replaceFirst("^www\\.", "");
        } catch (Exception ignored) { return ""; }
    }

    /**
     * The page domain must equal the saved host, or be a sub-domain of it. The reverse direction
     * (saved sub-domain matching a parent page) is deliberately not allowed. Without a public-suffix
     * list, do not save a bare shared suffix such as "github.io".
     */
    static boolean matchesSavedDomain(String savedUrl, Set<String> domains) {
        if (savedUrl == null || savedUrl.trim().isEmpty() || domains.isEmpty()) return false;
        String host = normalizeHost(savedUrl);
        if (host.isEmpty() || host.indexOf('.') < 0) return false;
        for (String domain : domains) {
            if (domain.isEmpty()) continue;
            if (domain.equals(host) || domain.endsWith("." + host)) return true;
        }
        return false;
    }

    /** True for "example.com", "https://example.com/login" and similar; false for ordinary names. */
    static boolean looksLikeAddress(String t) {
        if (t == null) return false;
        String v = t.trim();
        if (v.isEmpty() || v.contains(" ")) return false;
        if (v.contains("://")) return true;
        int dot = v.indexOf('.');
        return dot > 0 && dot < v.length() - 2;
    }

    static boolean matches(JSONObject item, Screen s) {
        if (item == null || !"login".equals(item.optString("type", "login"))) return false;
        if (s.isWebPage()) {
            if (s.insecureWeb) return false;
            String url = item.optString("url", "").trim();
            // Older items may have the address typed into the title instead of the Website field.
            if (url.isEmpty() && looksLikeAddress(item.optString("title", ""))) url = item.optString("title", "");
            return matchesSavedDomain(url, s.domains);
        }
        String saved = item.optString("packageName", "").trim();
        return !saved.isEmpty() && saved.equals(s.packageName);
    }

    /** Adds one dataset for this login; false when it has nothing to fill. */
    private static boolean addDataset(Context ctx, FillResponse.Builder response, JSONObject item, Screen s) {
        String username = item.optString("username", "");
        String password = item.optString("password", "");
        boolean fillUser = s.usernameId != null && !username.isEmpty();
        boolean fillPass = s.passwordId != null && !password.isEmpty();
        if (!fillUser && !fillPass) return false; // a Dataset without any value would throw
        String title = item.optString("title", "");
        RemoteViews view = presentation(ctx, title.isEmpty() ? "Vault" : title,
                username.isEmpty() ? tr(ctx, "Password") : username);
        Dataset.Builder dataset = new Dataset.Builder(view);
        if (fillUser) dataset.setValue(s.usernameId, AutofillValue.forText(username), view);
        if (fillPass) dataset.setValue(s.passwordId, AutofillValue.forText(password), view);
        response.addDataset(dataset.build());
        return true;
    }

    /** One dataset per matching login, or null when nothing matches (exact app / domain match only). */
    static FillResponse buildResponse(Context ctx, JSONArray entries, Screen s) {
        if (entries == null || !s.hasFields()) return null;
        FillResponse.Builder response = new FillResponse.Builder();
        int count = 0;
        for (int i = 0; i < entries.length(); i++) {
            JSONObject item = entries.optJSONObject(i);
            if (matches(item, s) && addDataset(ctx, response, item, s)) count++;
        }
        return count == 0 ? null : response.build();
    }

    /** Response for a login the user picked by hand (no domain check: the user decided). */
    static FillResponse buildResponseFor(Context ctx, JSONObject item, Screen s) {
        if (item == null || !s.hasFields()) return null;
        FillResponse.Builder response = new FillResponse.Builder();
        return addDataset(ctx, response, item, s) ? response.build() : null;
    }

    static RemoteViews presentation(Context ctx, String title, String subtitle) {
        RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.autofill_item);
        v.setTextViewText(R.id.autofill_label, title);
        v.setTextViewText(R.id.autofill_sub, subtitle);
        return v;
    }

    /** Same lookup order as the app: old table first, then the newer Romanian strings. */
    static String tr(Context ctx, String value) {
        String lang = ctx.getSharedPreferences("vault_preferences", Context.MODE_PRIVATE).getString("language", "en");
        String out = LocaleText.translate(value, lang);
        if (out == null || out.equals(value)) {
            String extra = ExtraText.translate(value, lang);
            if (extra != null) return extra;
        }
        return out == null ? value : out;
    }
}
