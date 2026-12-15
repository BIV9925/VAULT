package com.vault.offline;

import android.app.Activity;
import android.content.Intent;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.autofill.AutofillId;
import android.view.autofill.AutofillManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.service.autofill.FillResponse;
import java.util.Arrays;
import java.util.Locale;

/**
 * Shown by the system when the user taps "Unlock Vault" in an autofill suggestion while the vault is
 * locked. Unlocks (password or biometrics), then hands the matching logins back to the system.
 * Not exported: it can only be started through the PendingIntent created by VaultAutofillService.
 */
public class AutofillAuthActivity extends Activity {
    static final String EXTRA_PACKAGE = "vault.pkg";
    static final String EXTRA_DOMAINS = "vault.domains";
    static final String EXTRA_USER_ID = "vault.userId";
    static final String EXTRA_PASS_ID = "vault.passId";

    private VaultStore store;
    private AutofillMatcher.Screen screen;
    private boolean biometricStarted = false;

    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + .5f); }
    private String tr(String s) { return AutofillMatcher.tr(this, s); }

    private GradientDrawable shape(int fill, int stroke, float r) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(r));
        if (stroke != 0) d.setStroke(Math.max(1, dp(1)), stroke);
        return d;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.apply(getSharedPreferences("vault_preferences", MODE_PRIVATE).getBoolean("light_theme", false));
        setResult(RESULT_CANCELED);

        Intent in = getIntent();
        screen = new AutofillMatcher.Screen();
        String pkg = in.getStringExtra(EXTRA_PACKAGE);
        screen.packageName = pkg == null ? "" : pkg;
        String[] domains = in.getStringArrayExtra(EXTRA_DOMAINS);
        if (domains != null) screen.domains.addAll(Arrays.asList(domains));
        AutofillId userId = in.getParcelableExtra(EXTRA_USER_ID);
        AutofillId passId = in.getParcelableExtra(EXTRA_PASS_ID);
        screen.usernameId = userId;
        screen.passwordId = passId;
        if (!screen.hasFields()) { finish(); return; }

        // Same protections as the main window.
        boolean secure = getSharedPreferences("vault_privacy", MODE_PRIVATE).getBoolean("block_screenshots", true);
        Window w = getWindow();
        if (secure) w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        w.getDecorView().setFilterTouchesWhenObscured(true);
        w.setGravity(Gravity.BOTTOM);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        store = new VaultStore(this);
        if (VaultStore.unlockedEntries() != null) { respond(); return; }
        build();
    }

    private void build() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.surface);
        float r = dp(24);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(bg);
        box.setPadding(dp(20), dp(18), dp(20), dp(24));

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_logo_mark);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(dp(40), dp(40));
        ll.rightMargin = dp(12);
        head.addView(logo, ll);
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText(tr("Unlock Vault"));
        title.setTextSize(18);
        title.setTextColor(Theme.text);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        labels.addView(title);
        String target = screen.domains.isEmpty() ? screen.packageName : screen.domains.iterator().next();
        TextView sub = new TextView(this);
        sub.setText(target.isEmpty() ? tr("Tap to unlock and fill in") : tr("Unlock to fill in") + " " + target);
        sub.setTextSize(13);
        sub.setTextColor(Theme.muted);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        labels.addView(sub);
        head.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(head);

        // Password box with show / hide
        LinearLayout field = new LinearLayout(this);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setPadding(dp(14), 0, dp(6), 0);
        field.setBackground(shape(Theme.surfaceAlt, Theme.border, 14));
        final EditText pass = new EditText(this);
        pass.setSingleLine(true);
        pass.setHint(tr("Master password"));
        pass.setTextSize(15);
        pass.setTextColor(Theme.text);
        pass.setHintTextColor(Theme.alpha(Theme.muted, 170));
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pass.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        pass.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        pass.setBackground(null);
        pass.setPadding(0, dp(14), 0, dp(14));
        field.addView(pass, new LinearLayout.LayoutParams(0, -2, 1));
        final ImageView eye = new ImageView(this);
        eye.setImageResource(R.drawable.ic_eye);
        eye.setColorFilter(Theme.muted, PorterDuff.Mode.SRC_IN);
        eye.setPadding(dp(9), dp(9), dp(9), dp(9));
        final boolean[] shown = {false};
        eye.setOnClickListener(v -> {
            shown[0] = !shown[0];
            pass.setTransformationMethod(shown[0] ? null : PasswordTransformationMethod.getInstance());
            eye.setImageResource(shown[0] ? R.drawable.ic_eye_off : R.drawable.ic_eye);
            pass.setSelection(pass.length());
        });
        field.addView(eye, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(-1, -2);
        fl.topMargin = dp(18);
        box.addView(field, fl);

        Button unlock = button(tr("Unlock vault"), Theme.accent, Theme.onAccent);
        unlock.setOnClickListener(v -> unlockWithPassword(pass));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, -2);
        bl.topMargin = dp(12);
        box.addView(unlock, bl);
        pass.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) { unlockWithPassword(pass); return true; }
            return false;
        });

        if (BiometricVault.isEnabled(this)) {
            Button bio = button(tr("Unlock with biometrics"), Theme.surfaceAlt, Theme.text);
            bio.setOnClickListener(v -> startBiometric());
            LinearLayout.LayoutParams bl2 = new LinearLayout.LayoutParams(-1, -2);
            bl2.topMargin = dp(8);
            box.addView(bio, bl2);
            if (!biometricStarted) {
                biometricStarted = true;
                box.postDelayed(() -> { if (!isFinishing()) startBiometric(); }, 350);
            }
        }

        setContentView(box);
        getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private Button button(String label, int fill, int color) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTextColor(color);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setStateListAnimator(null);
        b.setElevation(0f);
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        b.setBackground(shape(fill, 0, 14));
        return b;
    }

    // Same throttling as the main screen (shared preferences), so this is not a faster way to guess.
    private long lockoutRemainingMs() {
        long left = getSharedPreferences("vault_privacy", MODE_PRIVATE).getLong("lock_until", 0L) - System.currentTimeMillis();
        return left > 0 ? Math.min(left, 15 * 60_000L) : 0L;
    }
    private void registerFailure() {
        android.content.SharedPreferences p = getSharedPreferences("vault_privacy", MODE_PRIVATE);
        int n = p.getInt("fail_count", 0) + 1;
        long delay = n >= 3 ? Math.min(15 * 60_000L, 5_000L << Math.min(n - 3, 10)) : 0L;
        p.edit().putInt("fail_count", n)
                .putLong("lock_until", delay > 0 ? System.currentTimeMillis() + delay : 0L).apply();
    }
    private void clearFailures() {
        getSharedPreferences("vault_privacy", MODE_PRIVATE).edit().remove("fail_count").remove("lock_until").apply();
    }

    private void unlockWithPassword(EditText pass) {
        long wait = lockoutRemainingMs();
        if (wait > 0) {
            Toast.makeText(this, tr("Too many attempts. Try again in") + " " + (wait / 1000 + 1) + " s", Toast.LENGTH_LONG).show();
            return;
        }
        char[] chars = pass.getText().toString().toCharArray();
        try {
            store.unlock(chars);
            pass.setText("");
            clearFailures();
            respond();
        } catch (Exception e) {
            registerFailure();
            Toast.makeText(this, tr("Unlock failed. Check your password or backup."), Toast.LENGTH_LONG).show();
        } finally { Arrays.fill(chars, '\0'); }
    }

    private void startBiometric() {
        BiometricVault.unlock(this, new BiometricVault.Result() {
            @Override public void success(byte[] key) {
                try { store.unlockWithKey(key); clearFailures(); respond(); }
                catch (Exception e) {
                    BiometricVault.clear(AutofillAuthActivity.this);
                    Toast.makeText(AutofillAuthActivity.this, tr("Biometric unlock failed. Use master password."), Toast.LENGTH_LONG).show();
                } finally { Arrays.fill(key, (byte) 0); }
            }
            @Override public void failure(String message) {
                if (message != null) {
                    String m = message.toLowerCase(Locale.ROOT);
                    if (!m.contains("cancel") && !m.contains("master password"))
                        Toast.makeText(AutofillAuthActivity.this, message, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    /** Hands the matching logins back to the system and keeps the vault open for the usual auto-lock time. */
    private void respond() {
        long lockMs = getSharedPreferences("vault_privacy", MODE_PRIVATE).getLong("autolock_ms", 60_000L);
        store.scheduleAutoLock(lockMs);
        FillResponse response = AutofillMatcher.buildResponse(this, VaultStore.unlockedEntries(), screen);
        if (response == null) { showPicker(); return; }
        deliver(response);
    }

    private void deliver(FillResponse response) {
        Intent result = new Intent();
        result.putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, response);
        setResult(RESULT_OK, result);
        finish();
    }

    /** No automatic match: let the user choose a login by hand. */
    private void showPicker() {
        final org.json.JSONArray all = VaultStore.unlockedEntries();
        if (all == null) { finish(); return; }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.surface);
        float r = dp(24);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(bg);
        box.setPadding(dp(20), dp(18), dp(20), dp(16));

        TextView title = new TextView(this);
        title.setText(tr("Choose a login"));
        title.setTextSize(18);
        title.setTextColor(Theme.text);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        box.addView(title);
        String target = screen.domains.isEmpty() ? screen.packageName : screen.domains.iterator().next();
        TextView sub = new TextView(this);
        sub.setText(tr("No saved login matches this site or app.") + (target.isEmpty() ? "" : "\n" + target));
        sub.setTextSize(12);
        sub.setTextColor(Theme.muted);
        box.addView(sub);

        final EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setHint(tr("Search"));
        search.setTextSize(15);
        search.setTextColor(Theme.text);
        search.setHintTextColor(Theme.alpha(Theme.muted, 170));
        search.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        search.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        search.setBackground(shape(Theme.surfaceAlt, Theme.border, 14));
        search.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.topMargin = dp(12);
        box.addView(search, sl);

        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.addView(list);
        LinearLayout.LayoutParams scl = new LinearLayout.LayoutParams(-1, dp(300));
        scl.topMargin = dp(8);
        box.addView(scroll, scl);

        final Runnable refresh = () -> {
            list.removeAllViews();
            String q = search.getText().toString().toLowerCase(Locale.ROOT).trim();
            int shown = 0;
            for (int i = 0; i < all.length(); i++) {
                final org.json.JSONObject item = all.optJSONObject(i);
                if (item == null || !"login".equals(item.optString("type", "login"))) continue;
                String name = item.optString("title", "");
                String user = item.optString("username", "");
                if (!q.isEmpty() && !(name + " " + user + " " + item.optString("url", "")).toLowerCase(Locale.ROOT).contains(q)) continue;
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(8), dp(10), dp(8), dp(10));
                TextView t = new TextView(this);
                t.setText(name.isEmpty() ? "Vault" : name);
                t.setTextSize(15);
                t.setTextColor(Theme.text);
                t.setSingleLine(true);
                t.setEllipsize(android.text.TextUtils.TruncateAt.END);
                t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                row.addView(t);
                TextView u = new TextView(this);
                u.setText(user);
                u.setTextSize(12);
                u.setTextColor(Theme.muted);
                u.setSingleLine(true);
                row.addView(u);
                row.setOnClickListener(v -> {
                    FillResponse resp = AutofillMatcher.buildResponseFor(this, item, screen);
                    if (resp == null) {
                        Toast.makeText(this, tr("This login has nothing to fill in."), Toast.LENGTH_LONG).show();
                    } else deliver(resp);
                });
                list.addView(row);
                shown++;
            }
            if (shown == 0) {
                TextView none = new TextView(this);
                none.setText(tr("No matching items."));
                none.setTextColor(Theme.muted);
                none.setPadding(dp(8), dp(16), dp(8), dp(16));
                list.addView(none);
            }
        };
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { refresh.run(); }
            @Override public void afterTextChanged(android.text.Editable e) {}
        });
        refresh.run();
        setContentView(box);
        getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
