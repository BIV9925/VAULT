package com.vault.offline;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.method.PasswordTransformationMethod;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.TreeSet;

public class MainActivity extends Activity {
    private static final int CREATE_BACKUP = 41;
    private static final int OPEN_BACKUP = 42;
    private static final int OPEN_CSV = 43;
    private static final int MAX_BACKUP_BYTES = 16 * 1024 * 1024;
    private static final long CLIPBOARD_CLEAR_MS = 30_000L;
    private static final String MASK = "••••••••••";
    private static final int HISTORY_MAX = 10;

    private static final int T_TEXT = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
    private static final int T_URL = T_TEXT | InputType.TYPE_TEXT_VARIATION_URI;
    private static final int T_NOTE = T_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
    private static final int T_PASSWORD = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;

    private static final int PRIMARY = 0, SECONDARY = 1, DANGER = 2, GHOST = 3;

    private interface IntAction { void run(int index); }
    private interface BoolAction { boolean run(); }

    private VaultStore store;
    private FrameLayout content;
    private View bottomBar;
    private View bottomDivider;
    private LinearLayout bottomNav;
    private LinearLayout pageView;          // the scrolling column of the current screen
    private String currentTab = "Home";
    private boolean lockScreen = true;
    private boolean subpage = false;
    private boolean resumed = false;
    private long lastBackgroundAt = 0L;
    private char[] pendingBackupPassword;
    private boolean biometricPromptStarted = false;
    private Runnable backAction;            // where Back goes from a sub-page (null = current tab)

    // Home list state (kept while moving between screens)
    private String homeFilter = "All";
    private String homeQuery = "";

    private static final String[] TAB_IDS = {"Home", "Codes", "Security", "Generate", "Settings"};

    // ------------------------------------------------------------------ preferences

    private SharedPreferences prefs() { return getSharedPreferences("vault_preferences", MODE_PRIVATE); }
    private SharedPreferences privacyPrefs() { return getSharedPreferences("vault_privacy", MODE_PRIVATE); }
    private boolean pref(String key, boolean fallback) { return privacyPrefs().getBoolean(key, fallback); }
    private boolean lightTheme() { return prefs().getBoolean("light_theme", false); }
    private String languageCode() { return prefs().getString("language", "en"); }
    private long autoLockMs() { return privacyPrefs().getLong("autolock_ms", 60_000L); }

    private String tr(String value) {
        if (value == null) return null;
        String lang = languageCode();
        String out = LocaleText.translate(value, lang);
        if (out == null || out.equals(value)) {
            String extra = ExtraText.translate(value, lang);
            if (extra != null) return extra;
        }
        return out == null ? value : out;
    }

    // ------------------------------------------------------------------ lifecycle

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        Theme.apply(lightTheme());
        getWindow().setBackgroundDrawable(new ColorDrawable(Theme.bg));
        applySystemBars();
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        applyPrivacyProtection();
        setContentView(R.layout.activity_main);
        View root = findViewById(R.id.root);
        // Android 15+ draws edge-to-edge: keep content below the status bar and above the navigation area.
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        root.requestApplyInsets();
        content = findViewById(R.id.content);
        bottomBar = findViewById(R.id.bottom_bar);
        bottomDivider = findViewById(R.id.bottom_divider);
        bottomNav = findViewById(R.id.bottom_nav);
        applyThemeToChrome();
        store = new VaultStore(this);
        if (!store.exists()) showCreate(); else showUnlock();
    }

    @Override protected void onPause() {
        super.onPause();
        resumed = false;
        tickHandler.removeCallbacks(tickTask);
        if (store != null && store.isUnlocked()) {
            lastBackgroundAt = System.currentTimeMillis();
            // Real background timer: locks even if the user never returns to the app.
            store.scheduleAutoLock(autoLockMs());
        }
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        applyPrivacyProtection();
        if (store == null) return;
        store.cancelAutoLock();
        boolean expired = lastBackgroundAt > 0L && System.currentTimeMillis() - lastBackgroundAt >= autoLockMs();
        lastBackgroundAt = 0L;
        if (!lockScreen && (!store.isUnlocked() || expired)) {
            store.lock();
            biometricPromptStarted = false;
            showUnlock();
        } else {
            startTicks();
        }
    }

    @Override protected void onDestroy() {
        clearTicks();
        if (store != null) store.lock();
        if (pendingBackupPassword != null) { Arrays.fill(pendingBackupPassword, '\0'); pendingBackupPassword = null; }
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (store != null && store.isUnlocked()) {
            if (subpage) {
                Runnable r = backAction;
                backAction = null;
                if (r != null) r.run(); else showTab(currentTab);
            }
            else if (!"Home".equals(currentTab)) showTab("Home");
            else moveTaskToBack(true);
        } else super.onBackPressed();
    }

    // ------------------------------------------------------------------ window / privacy

    private boolean secureWanted() {
        return pref("block_screenshots", true) || (pref("hide_app_preview", true) && Build.VERSION.SDK_INT < 33);
    }

    private void applyPrivacyProtection() {
        if (secureWanted()) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!pref("hide_app_preview", true));
    }

    private void applySystemBars() {
        getWindow().setStatusBarColor(Theme.bg);
        getWindow().setNavigationBarColor(Theme.bg);
        int flags = Theme.light
                ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0;
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    private void applyThemeToChrome() {
        Theme.apply(lightTheme());
        applySystemBars();
        findViewById(R.id.root).setBackgroundColor(Theme.bg);
        bottomBar.setBackgroundColor(Theme.bg);
        bottomDivider.setBackgroundColor(Theme.border);
    }

    // ------------------------------------------------------------------ design helpers

    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + .5f); }

    private GradientDrawable shape(int fill, int stroke, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        if (stroke != 0) d.setStroke(Math.max(1, dp(1)), stroke);
        return d;
    }

    private Drawable ripple(int fill, int stroke, float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(Theme.alpha(Theme.accentText, 38)),
                shape(fill, stroke, radiusDp), shape(Color.WHITE, 0, radiusDp));
    }

    private Drawable circleRipple() {
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(Color.WHITE);
        return new RippleDrawable(ColorStateList.valueOf(Theme.alpha(Theme.accentText, 38)), null, mask);
    }

    private TextView raw(CharSequence s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setPadding(0, dp(1), 0, dp(1));
        return t;
    }
    private TextView text(String s, int sp, int color) { return raw(tr(s), sp, color); }
    private TextView medium(TextView t) {
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }
    private TextView overline(String s) {
        TextView t = medium(raw(tr(s).toUpperCase(Locale.ROOT), 11, Theme.muted));
        t.setLetterSpacing(.08f);
        return t;
    }
    private TextView section(String s) {
        TextView t = overline(s);
        t.setPadding(dp(4), dp(22), 0, dp(8));
        return t;
    }

    private View space(int h) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(h)));
        return v;
    }
    private View divider() { return divider(0); }
    private View divider(int insetStartDp) {
        View d = new View(this);
        d.setBackgroundColor(Theme.border);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
        lp.leftMargin = dp(insetStartDp);
        d.setLayoutParams(lp);
        return d;
    }
    private LinearLayout.LayoutParams weighted() { return new LinearLayout.LayoutParams(0, -2, 1); }

    private LinearLayout vertical() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    private LinearLayout horizontal() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    private LinearLayout card() {
        LinearLayout c = vertical();
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        c.setBackground(shape(Theme.surface, Theme.border, 16));
        return c;
    }
    private LinearLayout group() {
        LinearLayout c = vertical();
        c.setBackground(shape(Theme.surface, Theme.border, 16));
        c.setClipToOutline(true);
        return c;
    }
    private void addRow(LinearLayout group, View row) { addRow(group, row, 0); }
    private void addRow(LinearLayout group, View row, int dividerInsetDp) {
        if (group.getChildCount() > 0) group.addView(divider(dividerInsetDp));
        group.addView(row);
    }

    private ImageView icon(int res, int color, int sizeDp) {
        ImageView v = new ImageView(this);
        v.setImageResource(res);
        v.setColorFilter(color, PorterDuff.Mode.SRC_IN);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return v;
    }

    /** 40dp round touch target with a subtle ripple (no stuck blobs). */
    private ImageView iconButton(int res, int color, String description, final Runnable click) {
        ImageView v = new ImageView(this);
        v.setImageResource(res);
        v.setColorFilter(color, PorterDuff.Mode.SRC_IN);
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        v.setPadding(dp(9), dp(9), dp(9), dp(9));
        v.setBackground(circleRipple());
        v.setContentDescription(tr(description));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        v.setOnClickListener(view -> click.run());
        return v;
    }

    private Button button(String label, Runnable action) { return button(label, SECONDARY, action); }

    private Button button(String label, int kind, final Runnable action) {
        Button b = new Button(this);
        b.setText(tr(label));
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setStateListAnimator(null);
        b.setElevation(0f);
        b.setMinHeight(dp(48));
        b.setMinimumHeight(dp(48));
        b.setPadding(dp(16), dp(8), dp(16), dp(8));
        int fill, textColor;
        switch (kind) {
            case PRIMARY:   fill = Theme.accent;     textColor = Theme.onAccent;  break;
            case DANGER:    fill = Theme.dangerSoft; textColor = Theme.danger;    break;
            case GHOST:     fill = 0;                textColor = Theme.accentText; break;
            default:        fill = Theme.surfaceAlt; textColor = Theme.text;      break;
        }
        b.setTextColor(textColor);
        b.setBackground(ripple(fill, 0, 14));
        b.setOnClickListener(view -> { hideKeyboard(view); action.run(); });
        return b;
    }

    private LinearLayout pair(View first, View second) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setBaselineAligned(false);   // otherwise the second button is pushed down / clipped
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, -2, 1);
        a.rightMargin = dp(6);
        LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(0, -2, 1);
        b.leftMargin = dp(6);
        r.addView(first, a);
        r.addView(second, b);
        return r;
    }

    private TextView chip(String name, boolean active, final Runnable action) {
        TextView t = medium(raw(name, 13, active ? Theme.onAccent : Theme.text));
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(dp(14), dp(7), dp(14), dp(7));
        t.setBackground(shape(active ? Theme.accent : Theme.surface, active ? 0 : Theme.border, 18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = dp(8);
        t.setLayoutParams(lp);
        t.setOnClickListener(view -> action.run());
        return t;
    }

    private LinearLayout segmented(final String[] labels, int selected, final IntAction onSelect) {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(dp(3), dp(3), dp(3), dp(3));
        bar.setBackground(shape(Theme.surfaceAlt, 0, 12));
        final TextView[] items = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView t = medium(text(labels[i], 13, Theme.muted));
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(6), dp(9), dp(6), dp(9));
            t.setOnClickListener(view -> { styleSegments(items, idx); onSelect.run(idx); });
            items[i] = t;
            bar.addView(t, weighted());
        }
        styleSegments(items, selected);
        return bar;
    }
    private void styleSegments(TextView[] items, int selected) {
        for (int i = 0; i < items.length; i++) {
            boolean on = i == selected;
            items[i].setTextColor(on ? Theme.onAccent : Theme.muted);
            items[i].setBackground(on ? shape(Theme.accent, 0, 10) : null);
        }
    }

    private PillSwitch toggle(boolean checked, final PillSwitch.Listener callback) {
        return new PillSwitch(this, checked, callback);
    }

    /** Settings-style row: title, optional subtitle, optional trailing view, optional click. */
    private LinearLayout row(String title, String subtitle, View trailing, final Runnable click) {
        LinearLayout r = horizontal();
        r.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout labels = vertical();
        labels.addView(medium(text(title, 15, Theme.text)));
        if (subtitle != null) labels.addView(text(subtitle, 12, Theme.muted));
        r.addView(labels, weighted());
        if (trailing != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = dp(12);
            r.addView(trailing, lp);
        }
        if (click != null) {
            r.setBackground(ripple(0, 0, 0));
            r.setOnClickListener(view -> click.run());
        }
        return r;
    }

    /** Rounded avatar with the first letter of the title, colour chosen from the title. */
    private View avatar(String title, int sizeDp, float radiusDp) {
        String t = title == null ? "" : title.trim();
        String letter = t.isEmpty() ? "?" : t.substring(0, t.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT);
        int h = t.toLowerCase(Locale.ROOT).hashCode() & 0x7fffffff;
        int[] pal = Theme.avatars[h % Theme.avatars.length];
        TextView v = medium(raw(letter, sizeDp >= 56 ? 24 : 16, pal[0]));
        v.setGravity(Gravity.CENTER);
        v.setPadding(0, 0, 0, 0);
        v.setBackground(shape(pal[1], 0, radiusDp));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return v;
    }

    // ------------------------------------------------------------------ inputs

    /** Applies privacy settings and behaviour shared by every text field in the app. */
    private void configureEdit(final EditText e, String hint, int type) {
        boolean multiline = (type & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
        // setSingleLine must run before setInputType, or it would replace the password transformation.
        if (!multiline) e.setSingleLine(true);
        e.setHint(tr(hint));
        e.setTextSize(15);
        e.setTextColor(Theme.text);
        e.setHintTextColor(Theme.alpha(Theme.muted, 170));
        e.setHighlightColor(Theme.alpha(Theme.accent, 90));
        e.setInputType(type);
        if (multiline) { e.setMinLines(4); e.setGravity(Gravity.TOP | Gravity.START); }
        // The keyboard must not learn from, and no autofill service may read, anything typed here.
        e.setImeOptions(EditorInfo.IME_ACTION_NEXT | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        e.setBackground(null);
        e.setPadding(0, dp(4), 0, dp(4));
        e.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_NEXT) {
                View next = view.focusSearch(View.FOCUS_DOWN);
                if (next instanceof EditText) next.requestFocus();
                else hideKeyboard(view);
                return true;
            }
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == android.view.KeyEvent.KEYCODE_ENTER
                        && event.getAction() == android.view.KeyEvent.ACTION_UP)) {
                hideKeyboard(view);
                return true;
            }
            return false;
        });
    }

    private void scrollIntoView(final View view) {
        view.postDelayed(() -> {
            View parent = (View) view.getParent();
            while (parent != null && !(parent instanceof ScrollView)) {
                android.view.ViewParent next = parent.getParent();
                parent = next instanceof View ? (View) next : null;
            }
            if (parent instanceof ScrollView) {
                android.graphics.Rect rect = new android.graphics.Rect();
                view.getDrawingRect(rect);
                ((ScrollView) parent).requestChildRectangleOnScreen(view, rect, true);
            }
        }, 220);
    }

    /** A boxed input (create / unlock / dialogs). Password fields get a show/hide eye. */
    private final class Field {
        final LinearLayout view = new LinearLayout(MainActivity.this);
        final EditText edit;
        boolean shown = false;

        Field(String hint, int type, final int fill) {
            edit = new EditText(MainActivity.this);
            configureEdit(edit, hint, type);
            view.setOrientation(LinearLayout.HORIZONTAL);
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setMinimumHeight(dp(52));
            view.setPadding(dp(14), 0, dp(6), 0);
            view.setBackground(shape(fill, Theme.border, 14));
            view.addView(edit, weighted());
            edit.setOnFocusChangeListener((v, focused) -> {
                view.setBackground(shape(fill, focused ? Theme.accent : Theme.border, 14));
                if (focused) scrollIntoView(view);
            });
            if ((type & InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0) {
                final ImageView eye = iconButton(R.drawable.ic_eye, Theme.muted, "Show", () -> {});
                eye.setOnClickListener(v -> {
                    shown = !shown;
                    edit.setTransformationMethod(shown ? null : PasswordTransformationMethod.getInstance());
                    eye.setImageResource(shown ? R.drawable.ic_eye_off : R.drawable.ic_eye);
                    edit.setSelection(edit.length());
                });
                view.addView(eye);
            }
        }
        String value() { return edit.getText().toString(); }
    }

    private Field field(String hint, int type) { return new Field(hint, type, Theme.surface); }
    private Field dialogField(String hint, int type) { return new Field(hint, type, Theme.surfaceAlt); }

    private TextWatcher watcher(final Runnable r) {
        return new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { r.run(); }
            @Override public void afterTextChanged(Editable e) {}
        };
    }

    private void hideKeyboard(View view) {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(view.getWindowToken(), 0);
            View focused = getCurrentFocus();
            if (focused != null) focused.clearFocus();
        } catch (Exception ignored) {}
    }

    @Override public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getAction() == MotionEvent.ACTION_DOWN) {
            View focused = getCurrentFocus();
            if (focused instanceof EditText) {
                int[] location = new int[2];
                focused.getLocationOnScreen(location);
                float x = ev.getRawX(), y = ev.getRawY();
                boolean inside = x >= location[0] && x <= location[0] + focused.getWidth()
                        && y >= location[1] && y <= location[1] + focused.getHeight();
                if (!inside) hideKeyboard(focused);
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    /** Password strength: four segments plus a short label, evaluated offline. */
    private final class Meter {
        final LinearLayout root = new LinearLayout(MainActivity.this);
        final View[] seg = new View[4];
        final TextView label;

        Meter() {
            root.setOrientation(LinearLayout.VERTICAL);
            LinearLayout bar = new LinearLayout(MainActivity.this);
            for (int i = 0; i < 4; i++) {
                seg[i] = new View(MainActivity.this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(4), 1);
                if (i > 0) lp.leftMargin = dp(4);
                bar.addView(seg[i], lp);
            }
            root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
            label = text("Enter a password to check its strength.", 12, Theme.muted);
            label.setPadding(0, dp(8), 0, 0);
            root.addView(label);
            set("");
        }

        void set(String password) {
            if (password == null || password.isEmpty()) {
                for (View v : seg) v.setBackground(shape(Theme.surfaceAlt, 0, 2));
                label.setText(tr("Enter a password to check its strength."));
                label.setTextColor(Theme.muted);
                return;
            }
            PasswordStrength.Result r = PasswordStrength.evaluate(password);
            int color = r.score <= 1 ? Theme.danger : (r.score == 2 ? Theme.warn : Theme.success);
            int filled = Math.min(4, r.score + 1);
            for (int i = 0; i < 4; i++) seg[i].setBackground(shape(i < filled ? color : Theme.surfaceAlt, 0, 2));
            String[] keys = {"Very Weak", "Weak ", "Fair", "Strong", "Very Strong"};
            label.setText(tr(keys[r.score]).trim());
            label.setTextColor(r.score <= 1 ? Theme.danger : Theme.muted);
        }
    }

    // ------------------------------------------------------------------ dialogs / sheets / clipboard

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, Theme.light ? R.style.VaultDialogLight : R.style.VaultDialogDark);
    }

    private void secureWindow(Window w) {
        if (w == null) return;
        if (secureWanted()) w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        w.getDecorView().setFilterTouchesWhenObscured(true);
    }

    /** Dialogs are separate windows, so FLAG_SECURE of the Activity does not cover them. */
    private AlertDialog showSecure(AlertDialog.Builder builder) {
        AlertDialog d = builder.create();
        secureWindow(d.getWindow());
        d.show();
        return d;
    }

    /** Like showSecure, but the positive button only closes the dialog when the action returns true. */
    private void showForm(AlertDialog.Builder builder, final BoolAction onPositive) {
        final AlertDialog d = builder.create();
        secureWindow(d.getWindow());
        d.show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (onPositive.run()) d.dismiss();
        });
    }

    private LinearLayout dialogBox(View... views) {
        LinearLayout box = vertical();
        box.setPadding(dp(20), dp(8), dp(20), dp(8));
        for (int i = 0; i < views.length; i++) {
            if (i > 0) box.addView(space(10));
            box.addView(views[i]);
        }
        return box;
    }

    /** Bottom sheet with rounded top corners. */
    private Dialog sheet(View body) {
        final Dialog d = new Dialog(this, R.style.VaultSheet);
        LinearLayout box = vertical();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Theme.surface);
        float r = dp(24);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(bg);
        box.setPadding(dp(20), dp(10), dp(20), dp(28));
        View handle = new View(this);
        handle.setBackground(shape(Theme.border, 0, 2));
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(dp(36), dp(4));
        hl.gravity = Gravity.CENTER_HORIZONTAL;
        hl.bottomMargin = dp(14);
        box.addView(handle, hl);
        box.addView(body);
        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            secureWindow(w);
        }
        d.show();
        return d;
    }

    private View sheetOption(int iconRes, String title, String subtitle, final Runnable action) {
        LinearLayout r = horizontal();
        r.setPadding(dp(8), dp(10), dp(8), dp(10));
        r.setBackground(ripple(0, 0, 14));
        FrameLayout tile = new FrameLayout(this);
        tile.setBackground(shape(Theme.accentSoft, 0, 12));
        ImageView ic = icon(iconRes, Theme.accentText, 22);
        FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(dp(22), dp(22));
        il.gravity = Gravity.CENTER;
        tile.addView(ic, il);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(dp(44), dp(44));
        tl.rightMargin = dp(14);
        r.addView(tile, tl);
        LinearLayout labels = vertical();
        labels.addView(medium(text(title, 16, Theme.text)));
        labels.addView(text(subtitle, 13, Theme.muted));
        r.addView(labels, weighted());
        r.setOnClickListener(v -> action.run());
        return r;
    }

    private void copySensitive(String label, final String value) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            ClipData clip = ClipData.newPlainText(label, value);
            // Asks Android 13+ to hide the copied value from the clipboard preview.
            PersistableBundle extras = new PersistableBundle();
            extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
            clip.getDescription().setExtras(extras);
            cm.setPrimaryClip(clip);
            new Handler(Looper.getMainLooper()).postDelayed(() -> clearClipboardIfSame(value), CLIPBOARD_CLEAR_MS);
            toast("Copied. Clipboard will be cleared after 30 seconds if unchanged.");
        } catch (Exception e) { error(e); }
    }

    private void clearClipboardIfSame(String value) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            boolean same = true;
            try {
                ClipData current = cm.getPrimaryClip();
                if (current != null && current.getItemCount() > 0) {
                    CharSequence t = current.getItemAt(0).getText();
                    same = t != null && value.contentEquals(t);
                }
            } catch (Exception unreadable) { same = true; } // background apps may not read the clipboard
            if (!same) return;
            if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip();
            else cm.setPrimaryClip(ClipData.newPlainText("", ""));
        } catch (Exception ignored) {}
    }

    private void toast(String s) { Toast.makeText(this, tr(s), Toast.LENGTH_LONG).show(); }
    private void error(Exception e) { toast(e.getClass().getSimpleName() + ": " + e.getMessage()); }

    /** A title that is really a web address is shown as its host name (apkpure.com). */
    private String displayTitle(String t) {
        if (AutofillMatcher.looksLikeAddress(t)) {
            String host = AutofillMatcher.normalizeHost(t);
            if (!host.isEmpty()) return host;
        }
        return t;
    }

    private String fmtDate(long ms) {
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(ms));
    }

    // ------------------------------------------------------------------ TOTP ticker

    private final Handler tickHandler = new Handler(Looper.getMainLooper());
    private final ArrayList<TotpTick> ticks = new ArrayList<>();
    private final Runnable tickTask = new Runnable() {
        @Override public void run() {
            long now = System.currentTimeMillis();
            for (TotpTick t : ticks) t.update(now);
            if (!ticks.isEmpty() && resumed) tickHandler.postDelayed(this, 250);
        }
    };

    private void startTicks() {
        tickHandler.removeCallbacks(tickTask);
        if (!ticks.isEmpty() && resumed) tickTask.run();
    }

    private void clearTicks() {
        tickHandler.removeCallbacks(tickTask);
        for (TotpTick t : ticks) t.totp.wipe();
        ticks.clear();
    }

    /** One live code on screen: the text, the countdown ring and the current code (for copying). */
    private final class TotpTick {
        final Totp totp;
        final TextView codeView;
        final RingView ring;
        long counter = -1;
        String code = null;

        TotpTick(Totp totp, TextView codeView, RingView ring) {
            this.totp = totp; this.codeView = codeView; this.ring = ring;
        }

        void update(long now) {
            long c = now / 1000L / totp.period;
            if (c != counter) {
                counter = c;
                code = totp.code(now);
                codeView.setText(code == null ? "------" : Totp.group(code));
            }
            ring.set(totp.fraction(now), totp.secondsRemaining(now));
        }
    }

    private TotpTick addTick(Totp totp, TextView codeView, RingView ring) {
        TotpTick t = new TotpTick(totp, codeView, ring);
        ticks.add(t);
        t.update(System.currentTimeMillis());
        return t;
    }

    // ------------------------------------------------------------------ page scaffolding

    /**
     * Clears the screen and builds [fixed header][scrolling page]. Sub-pages (back = true) hide the
     * bottom navigation. Returns the scrolling column.
     */
    private LinearLayout startScreen(View header, boolean back) {
        clearTicks();
        content.removeAllViews();
        lockScreen = false;
        subpage = back;
        backAction = null;
        bottomBar.setVisibility(back ? View.GONE : View.VISIBLE);
        LinearLayout screen = vertical();
        if (header != null) screen.addView(header, new LinearLayout.LayoutParams(-1, -2));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout page = vertical();
        page.setPadding(dp(16), dp(8), dp(16), dp(32));
        scroll.addView(page, new ViewGroup.LayoutParams(-1, -2));
        screen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        content.addView(screen, new FrameLayout.LayoutParams(-1, -1));
        pageView = page;
        page.setFocusableInTouchMode(true);
        page.requestFocus();
        return page;
    }

    private LinearLayout page() { return pageView; }

    private LinearLayout appBar(String title, boolean back, View... actions) {
        LinearLayout bar = horizontal();
        bar.setPadding(dp(back ? 4 : 20), dp(8), dp(8), dp(4));
        if (back) bar.addView(iconButton(R.drawable.ic_arrow_back, Theme.text, "Back", this::onBackPressed));
        TextView t = medium(raw(title, back ? 18 : 24, Theme.text));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(dp(back ? 8 : 0), 0, dp(8), 0);
        bar.addView(t, weighted());
        for (View a : actions) bar.addView(a);
        return bar;
    }

    /** Screen with a plain title bar (the main tabs). */
    private LinearLayout tabScreen(String title, View... actions) {
        return startScreen(appBar(tr(title), false, actions), false);
    }

    /** Small accent pill, used for the Save action in the app bar. */
    private TextView pillAction(String label, final Runnable action) {
        TextView t = medium(text(label, 14, Theme.onAccent));
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(8), dp(16), dp(8));
        t.setBackground(ripple(Theme.accent, 0, 18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = dp(8);
        t.setLayoutParams(lp);
        t.setOnClickListener(v -> { hideKeyboard(v); action.run(); });
        return t;
    }

    /** Centered layout for the create / unlock screens. */
    private void lockBase(String title, String subtitle) {
        clearTicks();
        bottomBar.setVisibility(View.GONE);
        content.removeAllViews();
        lockScreen = true;
        subpage = false;
        LinearLayout page = vertical();
        page.setGravity(Gravity.CENTER_VERTICAL);
        page.setPadding(dp(24), dp(24), dp(24), dp(32));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_logo_mark);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(72), dp(72));
        logoLp.gravity = Gravity.CENTER_HORIZONTAL;
        page.addView(logo, logoLp);
        page.addView(space(28));
        TextView h = medium(text(title, 26, Theme.text));
        h.setGravity(Gravity.CENTER);
        page.addView(h);
        page.addView(space(4));
        TextView sub = text(subtitle, 14, Theme.muted);
        sub.setGravity(Gravity.CENTER);
        page.addView(sub);
        page.addView(space(28));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(page, new ViewGroup.LayoutParams(-1, -2));
        content.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        pageView = page;
        page.setFocusableInTouchMode(true);
        page.requestFocus();
    }

    // ------------------------------------------------------------------ create / unlock

    private void showCreate() {
        lockBase("Create your vault", "Your passwords stay on this device.");
        LinearLayout p = page();
        final Field pass = field("Master password (14+ characters)", T_PASSWORD);
        final Field confirm = field("Confirm master password", T_PASSWORD);
        final Meter meter = new Meter();
        pass.edit.addTextChangedListener(watcher(() -> meter.set(pass.value())));
        p.addView(pass.view);
        p.addView(space(10));
        p.addView(confirm.view);
        p.addView(space(12));
        p.addView(meter.root);
        p.addView(space(8));
        p.addView(text("Use a long phrase you can remember. It cannot be recovered if lost.", 12, Theme.muted));
        p.addView(space(20));
        p.addView(button("Create secure vault", PRIMARY, () -> {
            char[] a = pass.value().toCharArray();
            char[] b = confirm.value().toCharArray();
            try {
                if (a.length < 14) { toast("Use at least 14 characters."); return; }
                if (!Arrays.equals(a, b)) { toast("Passwords do not match."); return; }
                store.create(a);
                pass.edit.setText("");
                confirm.edit.setText("");
                clearFailures();
                showHome();
            } catch (Exception e) { error(e); }
            finally { Arrays.fill(a, '\0'); Arrays.fill(b, '\0'); }
        }));
        p.addView(space(8));
        p.addView(button("Import encrypted backup", GHOST, this::openBackup));
        p.addView(space(16));
        TextView foot = text("Argon2id + AES-256-GCM • No account • No cloud", 12, Theme.muted);
        foot.setGravity(Gravity.CENTER);
        p.addView(foot);
    }

    private long lockoutRemainingMs() {
        long left = privacyPrefs().getLong("lock_until", 0L) - System.currentTimeMillis();
        return left > 0 ? Math.min(left, 15 * 60_000L) : 0L;
    }
    private void registerFailure() {
        int n = privacyPrefs().getInt("fail_count", 0) + 1;
        long delay = n >= 3 ? Math.min(15 * 60_000L, 5_000L << Math.min(n - 3, 10)) : 0L;
        privacyPrefs().edit().putInt("fail_count", n)
                .putLong("lock_until", delay > 0 ? System.currentTimeMillis() + delay : 0L).apply();
    }
    private void clearFailures() {
        privacyPrefs().edit().remove("fail_count").remove("lock_until").apply();
    }

    private void showUnlock() {
        biometricPromptStarted = false;
        lockBase("Welcome back", "Enter your master password to unlock Vault.");
        LinearLayout p = page();
        final Field pass = field("Master password", T_PASSWORD);
        p.addView(pass.view);
        p.addView(space(16));
        p.addView(button("Unlock vault", PRIMARY, () -> {
            long wait = lockoutRemainingMs();
            if (wait > 0) {
                toast(tr("Too many attempts. Try again in") + " " + (wait / 1000 + 1) + " s");
                return;
            }
            char[] chars = pass.value().toCharArray();
            try {
                store.unlock(chars);
                pass.edit.setText("");
                clearFailures();
                showHome();
            } catch (Exception e) {
                registerFailure();
                toast("Unlock failed. Check your password or backup.");
            } finally { Arrays.fill(chars, '\0'); }
        }));
        if (BiometricVault.isEnabled(this)) {
            p.addView(space(8));
            p.addView(button("Unlock with biometrics", SECONDARY, this::launchBiometricUnlock));
            if (!biometricPromptStarted) {
                biometricPromptStarted = true;
                p.postDelayed(() -> { if (!isFinishing()) launchBiometricUnlock(); }, 350);
            }
        }
        p.addView(space(8));
        p.addView(button("Import encrypted backup", GHOST, this::openBackup));
    }

    private void launchBiometricUnlock() {
        BiometricVault.unlock(this, new BiometricVault.Result() {
            @Override public void success(byte[] key) {
                try { store.unlockWithKey(key); clearFailures(); showHome(); }
                catch (Exception e) {
                    BiometricVault.clear(MainActivity.this);
                    toast("Biometric unlock failed. Use master password.");
                } finally { Arrays.fill(key, (byte) 0); }
            }
            @Override public void failure(String message) {
                if (message != null) {
                    String m = message.toLowerCase(Locale.ROOT);
                    if (!m.contains("cancel") && !m.contains("master password")) toast(message);
                }
            }
        });
    }

    // ------------------------------------------------------------------ navigation

    private void showHome() {
        lockScreen = false;
        bottomBar.setVisibility(View.VISIBLE);
        buildNav();
        showTab("Home");
    }

    private void buildNav() {
        bottomNav.removeAllViews();
        int[] icons = {R.drawable.ic_nav_vault, R.drawable.ic_clock, R.drawable.ic_nav_shield,
                R.drawable.ic_nav_dice, R.drawable.ic_nav_settings};
        for (int i = 0; i < TAB_IDS.length; i++) {
            final String tabId = TAB_IDS[i];
            LinearLayout slot = vertical();
            slot.setGravity(Gravity.CENTER);
            slot.setTag(tabId);
            FrameLayout pill = new FrameLayout(this);
            pill.setTag("nav_pill");
            ImageView ic = new ImageView(this);
            ic.setImageResource(icons[i]);
            ic.setTag("nav_icon");
            ic.setScaleType(ImageView.ScaleType.FIT_CENTER);
            FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(dp(22), dp(22));
            il.gravity = Gravity.CENTER;
            pill.addView(ic, il);
            LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(dp(56), dp(30));
            pl.gravity = Gravity.CENTER_HORIZONTAL;
            slot.addView(pill, pl);
            TextView label = medium(raw("", 11, Theme.muted));
            label.setTag("nav_label");
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            label.setIncludeFontPadding(false);
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-2, -2);
            ll.gravity = Gravity.CENTER_HORIZONTAL;
            ll.topMargin = dp(3);
            slot.addView(label, ll);
            slot.setOnClickListener(v -> showTab(tabId));
            bottomNav.addView(slot, new LinearLayout.LayoutParams(0, -1, 1));
        }
        refreshNav();
    }

    private String navLabel(String tabId) {
        switch (tabId) {
            case "Home": return tr("Vault");
            case "Codes": return "2FA";
            case "Security": return tr("Security");
            case "Generate": return tr("Generator");
            default: return tr("Settings");
        }
    }

    private void refreshNav() {
        if (bottomNav == null) return;
        for (int i = 0; i < bottomNav.getChildCount(); i++) {
            View slot = bottomNav.getChildAt(i);
            String id = String.valueOf(slot.getTag());
            boolean active = id.equals(currentTab);
            int color = active ? Theme.accentText : Theme.muted;
            View pill = slot.findViewWithTag("nav_pill");
            ImageView ic = slot.findViewWithTag("nav_icon");
            TextView label = slot.findViewWithTag("nav_label");
            if (pill != null) pill.setBackground(active ? shape(Theme.accentSoft, 0, 15) : null);
            if (ic != null) ic.setColorFilter(color, PorterDuff.Mode.SRC_IN);
            if (label != null) { label.setText(navLabel(id)); label.setTextColor(color); }
            slot.setContentDescription(navLabel(id));
        }
    }

    private void showTab(String tab) {
        currentTab = tab;
        subpage = false;
        applyThemeToChrome();
        bottomBar.setVisibility(View.VISIBLE);
        if (bottomNav.getChildCount() == 0) buildNav(); else refreshNav();
        switch (tab) {
            case "Home": renderHome(); break;
            case "Codes": renderCodes(); break;
            case "Security": renderSecurity(); break;
            case "Generate": renderGenerator(); break;
            default: renderSettings();
        }
        startTicks();
    }

    // ------------------------------------------------------------------ data helpers

    private JSONArray entries() {
        JSONObject d = store.data();
        JSONArray a = d == null ? null : d.optJSONArray("entries");
        return a == null ? new JSONArray() : a;
    }

    private static String typeOf(JSONObject it) { return it.optString("type", "login"); }

    private Totp totpOf(JSONObject it) {
        String raw = it.optString("totp", "");
        return raw.isEmpty() ? null : Totp.parse(raw);
    }

    private HashMap<String, Integer> passwordCounts(JSONArray arr) {
        HashMap<String, Integer> counts = new HashMap<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject it = arr.optJSONObject(i);
            if (it == null || !"login".equals(typeOf(it))) continue;
            String pw = it.optString("password", "");
            if (pw.isEmpty()) continue;
            Integer c = counts.get(pw);
            counts.put(pw, c == null ? 1 : c + 1);
        }
        return counts;
    }

    /** Returns {items, weak, reused, withTotp, logins}. */
    private int[] stats() {
        JSONArray arr = entries();
        HashMap<String, Integer> counts = passwordCounts(arr);
        int weak = 0, reused = 0, totp = 0, logins = 0;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject it = arr.optJSONObject(i);
            if (it == null) continue;
            if (!it.optString("totp", "").isEmpty()) totp++;
            if (!"login".equals(typeOf(it))) continue;
            logins++;
            String pw = it.optString("password", "");
            if (pw.isEmpty()) continue;
            if (PasswordStrength.evaluate(pw).weak) weak++;
            Integer c = counts.get(pw);
            if (c != null && c > 1) reused++;
        }
        return new int[]{arr.length(), weak, reused, totp, logins};
    }

    private boolean needsAttention(JSONObject item, HashMap<String, Integer> counts) {
        if (!"login".equals(typeOf(item))) return false;
        String pw = item.optString("password", "");
        if (pw.isEmpty()) return false;
        Integer c = counts.get(pw);
        return PasswordStrength.evaluate(pw).weak || (c != null && c > 1);
    }

    /** Already-translated warning text for an item, or null when there is none. */
    private String flagFor(JSONObject item, HashMap<String, Integer> counts) {
        if (!"login".equals(typeOf(item))) return null;
        String pw = item.optString("password", "");
        if (pw.isEmpty()) return null;
        boolean weak = PasswordStrength.evaluate(pw).weak;
        Integer c = counts.get(pw);
        boolean reused = c != null && c > 1;
        if (weak && reused) return tr("Weak password") + " · " + tr("Reused password");
        if (weak) return tr("Weak password");
        if (reused) return tr("Reused password");
        return null;
    }

    private String subtitleFor(JSONObject item) {
        String type = typeOf(item);
        if ("note".equals(type)) return tr("Secure note");
        String user = item.optString("username", "");
        if (!user.isEmpty()) return user;
        if ("totp".equals(type)) return tr("2FA code");
        String url = item.optString("url", "");
        return url.isEmpty() ? tr("Password") : url;
    }

    private TreeSet<String> folders() {
        TreeSet<String> set = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        JSONArray arr = entries();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject it = arr.optJSONObject(i);
            if (it == null) continue;
            String f = it.optString("category", "").trim();
            if (!f.isEmpty()) set.add(f);
        }
        return set;
    }

    private boolean matchesFilter(JSONObject item, String filter) {
        String type = typeOf(item);
        if ("All".equals(filter)) return true;
        if ("Favorites".equals(filter)) return item.optBoolean("favorite", false);
        if ("Logins".equals(filter)) return "login".equals(type);
        if ("Notes".equals(filter)) return "note".equals(type);
        if (filter.startsWith("folder:")) return item.optString("category", "").trim().equalsIgnoreCase(filter.substring(7));
        return true;
    }

    private ArrayList<Integer> sortedMatches(String query, String filter, boolean onlyTotp) {
        final JSONArray arr = entries();
        String q = query == null ? "" : query.toLowerCase(Locale.ROOT).trim();
        ArrayList<Integer> order = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject item = arr.optJSONObject(i);
            if (item == null) continue;
            if (onlyTotp && totpOf(item) == null) continue;
            if (!matchesFilter(item, filter)) continue;
            String hay = (item.optString("title", "") + " " + item.optString("category", "") + " "
                    + item.optString("username", "") + " " + item.optString("url", "")).toLowerCase(Locale.ROOT);
            if (!q.isEmpty() && !hay.contains(q)) continue;
            order.add(i);
        }
        Collections.sort(order, (a, b) -> {
            JSONObject x = arr.optJSONObject(a), y = arr.optJSONObject(b);
            boolean fx = x.optBoolean("favorite", false), fy = y.optBoolean("favorite", false);
            if (fx != fy) return fx ? -1 : 1;
            return x.optString("title", "").compareToIgnoreCase(y.optString("title", ""));
        });
        return order;
    }

    // ------------------------------------------------------------------ home

    private void renderHome() {
        if (homeFilter.startsWith("folder:") && !folders().contains(homeFilter.substring(7))) homeFilter = "All";
        // Fixed header: logo + search pill, then the filter chips.
        LinearLayout header = vertical();
        LinearLayout top = horizontal();
        top.setPadding(dp(16), dp(10), dp(16), dp(6));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_logo_mark);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        logoLp.rightMargin = dp(12);
        top.addView(logo, logoLp);

        final LinearLayout pill = horizontal();
        pill.setBackground(shape(Theme.surface, Theme.border, 22));
        pill.setPadding(dp(14), 0, dp(4), 0);
        pill.addView(icon(R.drawable.ic_search, Theme.muted, 18));
        final EditText search = new EditText(this);
        configureEdit(search, "Search saved passwords...", T_TEXT);
        search.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        search.setPadding(dp(10), dp(4), dp(4), dp(4));
        search.setText(homeQuery);
        pill.addView(search, weighted());
        final ImageView clear = iconButton(R.drawable.ic_close, Theme.muted, "Close", () -> search.setText(""));
        clear.setVisibility(homeQuery.isEmpty() ? View.GONE : View.VISIBLE);
        pill.addView(clear);
        top.addView(pill, new LinearLayout.LayoutParams(0, dp(44), 1));
        header.addView(top);

        final LinearLayout chips = new LinearLayout(this);
        chips.setPadding(dp(16), dp(4), dp(8), dp(8));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(chips);
        header.addView(hs, new LinearLayout.LayoutParams(-1, -2));

        final LinearLayout page = startScreen(header, false);
        final LinearLayout list = vertical();
        page.addView(list);
        page.setPadding(dp(16), dp(4), dp(16), dp(96));   // room for the floating button

        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> populateHome(list);
        buildHomeChips(chips, refresh[0]);
        refresh[0].run();
        search.addTextChangedListener(watcher(() -> {
            homeQuery = search.getText().toString();
            clear.setVisibility(homeQuery.isEmpty() ? View.GONE : View.VISIBLE);
            refresh[0].run();
        }));

        content.addView(fab(), fabParams());
    }

    private void buildHomeChips(final LinearLayout chips, final Runnable refresh) {
        chips.removeAllViews();
        String[][] base = {{"All", tr("All")}, {"Favorites", tr("Favorites")},
                {"Logins", tr("Logins")}, {"Notes", tr("Notes")}};
        for (final String[] b : base) {
            chips.addView(chip(b[1], b[0].equals(homeFilter), () -> {
                homeFilter = b[0];
                buildHomeChips(chips, refresh);
                refresh.run();
            }));
        }
        for (final String f : folders()) {
            final String key = "folder:" + f;
            chips.addView(chip(f, key.equalsIgnoreCase(homeFilter), () -> {
                homeFilter = key;
                buildHomeChips(chips, refresh);
                refresh.run();
            }));
        }
    }

    private View fab() {
        ImageView f = new ImageView(this);
        f.setImageResource(R.drawable.ic_plus);
        f.setColorFilter(Theme.onAccent, PorterDuff.Mode.SRC_IN);
        f.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        f.setPadding(dp(16), dp(16), dp(16), dp(16));
        GradientDrawable fill = new GradientDrawable();
        fill.setShape(GradientDrawable.OVAL);
        fill.setColor(Theme.accent);
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(Color.WHITE);
        f.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), fill, mask));
        f.setElevation(dp(6));
        f.setContentDescription(tr("Add item"));
        f.setOnClickListener(v -> showAddSheet());
        return f;
    }

    private FrameLayout.LayoutParams fabParams() {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(58), dp(58));
        lp.gravity = Gravity.END | Gravity.BOTTOM;
        lp.rightMargin = dp(18);
        lp.bottomMargin = dp(18);
        return lp;
    }

    private void showAddSheet() {
        final Dialog[] ref = new Dialog[1];
        LinearLayout body = vertical();
        body.addView(medium(text("Add item", 18, Theme.text)));
        body.addView(space(8));
        body.addView(sheetOption(R.drawable.ic_key, "Login", "A website or app password.",
                () -> { ref[0].dismiss(); showEntryForm(-1, "login"); }));
        body.addView(sheetOption(R.drawable.ic_note, "Secure note", "Private text, encrypted in your vault.",
                () -> { ref[0].dismiss(); showEntryForm(-1, "note"); }));
        body.addView(sheetOption(R.drawable.ic_clock, "2FA code", "A one-time code generator (TOTP).",
                () -> { ref[0].dismiss(); showEntryForm(-1, "totp"); }));
        ref[0] = sheet(body);
    }

    private void populateHome(LinearLayout list) {
        list.removeAllViews();
        JSONArray arr = entries();
        HashMap<String, Integer> counts = passwordCounts(arr);
        ArrayList<Integer> order = sortedMatches(homeQuery, homeFilter, false);

        int attention = 0;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject it = arr.optJSONObject(i);
            if (it != null && needsAttention(it, counts)) attention++;
        }
        if (attention > 0 && homeQuery.isEmpty() && "All".equals(homeFilter)) {
            list.addView(attentionBanner(attention));
            list.addView(space(12));
        }

        if (order.isEmpty()) {
            list.addView(emptyState(arr.length() == 0));
            return;
        }
        LinearLayout g = group();
        for (int idx : order) {
            JSONObject item = arr.optJSONObject(idx);
            addRow(g, entryRow(idx, item, needsAttention(item, counts)), 68);
        }
        list.addView(g);
    }

    private View attentionBanner(int count) {
        LinearLayout b = horizontal();
        b.setPadding(dp(14), dp(12), dp(10), dp(12));
        b.setBackground(ripple(Theme.dangerSoft, 0, 14));
        b.addView(icon(R.drawable.ic_nav_shield, Theme.danger, 20));
        TextView t = medium(raw(String.format(Locale.getDefault(), tr("%d need attention"), count), 14, Theme.danger));
        t.setPadding(dp(10), 0, 0, 0);
        b.addView(t, weighted());
        TextView go = medium(text("Review", 13, Theme.danger));
        b.addView(go);
        b.addView(icon(R.drawable.ic_chevron_right, Theme.danger, 18));
        b.setOnClickListener(v -> showTab("Security"));
        return b;
    }

    private View emptyState(boolean vaultEmpty) {
        LinearLayout box = vertical();
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(24), dp(48), dp(24), dp(24));
        FrameLayout badge = new FrameLayout(this);
        badge.setBackground(shape(Theme.accentSoft, 0, 28));
        FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(dp(30), dp(30));
        il.gravity = Gravity.CENTER;
        badge.addView(icon(vaultEmpty ? R.drawable.ic_lock : R.drawable.ic_search, Theme.accentText, 30), il);
        box.addView(badge, new LinearLayout.LayoutParams(dp(72), dp(72)));
        box.addView(space(16));
        TextView msg = text(vaultEmpty ? "Your vault is empty. Add your first item." : "No matching items.", 15, Theme.muted);
        msg.setGravity(Gravity.CENTER);
        box.addView(msg);
        if (vaultEmpty) {
            box.addView(space(16));
            Button add = button("Add item", PRIMARY, this::showAddSheet);
            box.addView(add, new LinearLayout.LayoutParams(dp(180), -2));
        }
        return box;
    }

    private View entryRow(final int index, JSONObject item, boolean flagged) {
        return entryRow(index, item, flagged, null);
    }

    private View entryRow(final int index, JSONObject item, boolean flagged, String subtitleOverride) {
        String title = displayTitle(item.optString("title", ""));
        LinearLayout r = horizontal();
        r.setPadding(dp(14), dp(12), dp(14), dp(12));
        r.setBackground(ripple(0, 0, 0));
        LinearLayout.LayoutParams av = new LinearLayout.LayoutParams(dp(40), dp(40));
        av.rightMargin = dp(14);
        View avatar = avatar(title.isEmpty() ? "?" : title, 40, 12);
        r.addView(avatar, av);

        LinearLayout labels = vertical();
        TextView name = medium(raw(title.isEmpty() ? tr("Untitled") : title, 16, Theme.text));
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        TextView meta = raw(subtitleOverride != null ? subtitleOverride : subtitleFor(item), 13, Theme.muted);
        meta.setSingleLine(true);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(name);
        labels.addView(meta);
        r.addView(labels, weighted());

        if (flagged) {
            View dot = new View(this);
            dot.setBackground(shape(Theme.danger, 0, 4));
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp(8), dp(8));
            dl.leftMargin = dp(8);
            r.addView(dot, dl);
        }
        if (item.optBoolean("favorite", false)) {
            ImageView star = icon(R.drawable.ic_star_filled, Theme.warn, 16);
            ((LinearLayout.LayoutParams) star.getLayoutParams()).leftMargin = dp(8);
            r.addView(star);
        }
        r.setOnClickListener(view -> showEntry(index));
        return r;
    }

    // ------------------------------------------------------------------ entry detail

    private View banner(String message) {
        LinearLayout b = horizontal();
        b.setPadding(dp(14), dp(10), dp(14), dp(10));
        b.setBackground(shape(Theme.dangerSoft, 0, 12));
        b.addView(icon(R.drawable.ic_nav_shield, Theme.danger, 18));
        TextView t = raw(tr(message), 13, Theme.danger);
        t.setPadding(dp(10), 0, 0, 0);
        b.addView(t, weighted());
        return b;
    }

    private void showEntry(final int index) {
        final JSONObject item = entries().optJSONObject(index);
        if (item == null) { showTab(currentTab); return; }
        final String type = typeOf(item);
        final boolean note = "note".equals(type);
        final boolean fav = item.optBoolean("favorite", false);

        ImageView star = iconButton(fav ? R.drawable.ic_star_filled : R.drawable.ic_star,
                fav ? Theme.warn : Theme.text, "Favorites", () -> toggleFavorite(index));
        ImageView edit = iconButton(R.drawable.ic_edit, Theme.text, "Edit", () -> showEntryForm(index, type));
        ImageView trash = iconButton(R.drawable.ic_trash, Theme.danger, "Delete", () -> confirmDelete(index));
        LinearLayout p = startScreen(appBar("", true, star, edit, trash), true);

        // Hero
        String title = displayTitle(item.optString("title", ""));
        LinearLayout hero = vertical();
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(0, dp(4), 0, dp(20));
        View av = avatar(title.isEmpty() ? "?" : title, 64, 18);
        hero.addView(av);
        hero.addView(space(12));
        TextView name = medium(raw(title.isEmpty() ? tr("Untitled") : title, 22, Theme.text));
        name.setGravity(Gravity.CENTER);
        hero.addView(name);
        String sub = tr(note ? "Secure note" : ("totp".equals(type) ? "2FA code" : "Password"));
        String folder = item.optString("category", "");
        if (!folder.isEmpty()) sub += "  ·  " + folder;
        TextView subtitle = raw(sub, 13, Theme.muted);
        subtitle.setGravity(Gravity.CENTER);
        hero.addView(subtitle);
        p.addView(hero);

        String password = item.optString("password", "");
        if ("login".equals(type) && !password.isEmpty()) {
            Integer c = passwordCounts(entries()).get(password);
            if (PasswordStrength.evaluate(password).weak) {
                p.addView(banner("This password is weak. Consider changing it."));
                p.addView(space(8));
            }
            if (c != null && c > 1) {
                p.addView(banner("This password is also used by other items."));
                p.addView(space(8));
            }
        }

        // One-time code card
        String totpRaw = item.optString("totp", "");
        if (!totpRaw.isEmpty()) {
            Totp t = Totp.parse(totpRaw);
            if (t == null) {
                p.addView(banner("The saved 2FA secret is not valid. Edit this item to fix it."));
            } else {
                p.addView(totpCard(t));
            }
            p.addView(space(12));
        }

        LinearLayout g = group();
        if (note) {
            addRow(g, fieldRow("Private note", item.optString("secret", ""), false, false, true));
        } else {
            if ("login".equals(type)) {
                if (!item.optString("username", "").isEmpty())
                    addRow(g, fieldRow("Username or email", item.optString("username", ""), false, false, false));
                if (!password.isEmpty())
                    addRow(g, fieldRow("Password", password, true, true, false));
                if (!item.optString("url", "").isEmpty())
                    addRow(g, fieldRow("Website", item.optString("url", ""), false, false, false));
                if (!item.optString("packageName", "").isEmpty())
                    addRow(g, fieldRow("Android app package (optional)", item.optString("packageName", ""), false, false, false));
            }
            if (!item.optString("notes", "").isEmpty())
                addRow(g, fieldRow("Notes", item.optString("notes", ""), false, false, true));
        }
        if (g.getChildCount() > 0) p.addView(g);

        // Password history
        final JSONArray history = item.optJSONArray("history");
        if (history != null && history.length() > 0) {
            p.addView(space(12));
            p.addView(historyBlock(history));
        }

        long created = item.optLong("created", 0L), modified = item.optLong("modified", 0L);
        if (created > 0L || modified > 0L) {
            p.addView(space(16));
            StringBuilder meta = new StringBuilder();
            if (modified > 0L) meta.append(tr("Modified")).append(": ").append(fmtDate(modified));
            else meta.append(tr("Created")).append(": ").append(fmtDate(created));
            TextView m = raw(meta.toString(), 12, Theme.muted);
            m.setGravity(Gravity.CENTER);
            p.addView(m);
        }
        startTicks();
    }

    private View totpCard(Totp t) {
        LinearLayout c = horizontal();
        c.setPadding(dp(16), dp(14), dp(12), dp(14));
        c.setBackground(ripple(Theme.surface, Theme.border, 16));
        LinearLayout labels = vertical();
        labels.addView(text("One-time code (2FA)", 12, Theme.muted));
        final TextView code = raw("", 28, Theme.accentText);
        code.setTypeface(Typeface.MONOSPACE);
        code.setLetterSpacing(.04f);
        labels.addView(code);
        c.addView(labels, weighted());
        RingView ring = new RingView(this);
        c.addView(ring, new LinearLayout.LayoutParams(dp(34), dp(34)));
        final TotpTick tick = addTick(t, code, ring);
        c.setOnClickListener(v -> { if (tick.code != null) copySensitive("2FA code", tick.code); });
        return c;
    }

    private View historyBlock(final JSONArray history) {
        final LinearLayout box = group();
        final LinearLayout items = vertical();
        items.setVisibility(View.GONE);
        final ImageView chevron = icon(R.drawable.ic_chevron_down, Theme.muted, 18);
        LinearLayout head = row(String.format(Locale.getDefault(), tr("Password history (%d)"), history.length()),
                null, chevron, () -> {
                    boolean open = items.getVisibility() != View.VISIBLE;
                    items.setVisibility(open ? View.VISIBLE : View.GONE);
                    chevron.setRotation(open ? 180f : 0f);
                });
        box.addView(head);
        for (int i = 0; i < history.length(); i++) {
            JSONObject h = history.optJSONObject(i);
            if (h == null) continue;
            String pw = h.optString("pw", "");
            if (pw.isEmpty()) continue;
            items.addView(divider());
            items.addView(fieldRow(fmtDate(h.optLong("ts", 0L)), pw, true, true, false, false));
        }
        box.addView(items);
        return box;
    }

    private View fieldRow(String label, String value, boolean secret, boolean mono, boolean noteBody) {
        return fieldRow(label, value, secret, mono, noteBody, true);
    }

    /** A labelled value with optional show/hide and copy buttons. */
    private View fieldRow(final String label, final String value, boolean secret, boolean mono,
                          boolean noteBody, boolean translateLabel) {
        LinearLayout r = horizontal();
        r.setPadding(dp(16), dp(10), dp(6), dp(10));
        LinearLayout labels = vertical();
        labels.addView(translateLabel ? text(label, 12, Theme.muted) : raw(label, 12, Theme.muted));
        final boolean empty = value == null || value.isEmpty();
        final TextView shown = raw(empty ? "—" : (secret ? MASK : value), noteBody ? 15 : 16, Theme.text);
        if (mono) shown.setTypeface(Typeface.MONOSPACE);
        if (noteBody && !empty) shown.setTextIsSelectable(true);
        labels.addView(shown);
        r.addView(labels, weighted());
        if (!empty) {
            if (secret) {
                final boolean[] revealed = {false};
                final ImageView eye = iconButton(R.drawable.ic_eye, Theme.muted, "Show", () -> {});
                eye.setOnClickListener(v -> {
                    revealed[0] = !revealed[0];
                    shown.setText(revealed[0] ? value : MASK);
                    eye.setImageResource(revealed[0] ? R.drawable.ic_eye_off : R.drawable.ic_eye);
                });
                r.addView(eye);
            }
            r.addView(iconButton(R.drawable.ic_copy, Theme.muted, "Copy",
                    () -> copySensitive(translateLabel ? tr(label) : label, value)));
        }
        return r;
    }

    private void toggleFavorite(int index) {
        try {
            JSONArray arr = entries();
            JSONObject old = arr.optJSONObject(index);
            if (old == null) { showTab(currentTab); return; }
            JSONObject fresh = new JSONObject(old.toString());
            fresh.put("favorite", !old.optBoolean("favorite", false));
            arr.put(index, fresh);
            try { store.save(); }
            catch (Exception saveError) { arr.put(index, old); throw saveError; }
            showEntry(index);
        } catch (Exception e) { error(e); }
    }

    private void confirmDelete(final int index) {
        showSecure(dialog()
                .setTitle(tr("Delete item?"))
                .setMessage(tr("This item will be permanently removed from this vault."))
                .setNegativeButton(tr("Cancel"), null)
                .setPositiveButton(tr("Delete"), (d, w) -> deleteEntry(index)));
    }

    private void deleteEntry(int index) {
        try {
            JSONArray old = entries();
            if (index < 0 || index >= old.length()) {
                toast("Item no longer exists.");
                showTab(currentTab);
                return;
            }
            JSONArray fresh = new JSONArray();
            for (int i = 0; i < old.length(); i++) if (i != index) fresh.put(old.opt(i));
            store.data().put("entries", fresh);
            try { store.save(); }
            catch (Exception saveError) { store.data().put("entries", old); throw saveError; }
            toast("Item deleted.");
            showTab(currentTab);
        } catch (Exception e) { error(e); }
    }

    // ------------------------------------------------------------------ add / edit

    private EditText bareEdit(String hint, int type) {
        final EditText e = new EditText(this);
        configureEdit(e, hint, type);
        e.setOnFocusChangeListener((v, focused) -> { if (focused) scrollIntoView(v); });
        return e;
    }

    /** A form row: small label on top, borderless input below, optional icon buttons on the right. */
    private LinearLayout formRow(String label, View input, View... trailing) {
        LinearLayout r = horizontal();
        r.setPadding(dp(16), dp(10), dp(8), dp(8));
        LinearLayout col = vertical();
        col.addView(text(label, 12, Theme.muted));
        col.addView(input);
        r.addView(col, weighted());
        for (View t : trailing) r.addView(t);
        return r;
    }

    private void showEntryForm(final int index, final String newType) {
        final boolean editing = index >= 0;
        final JSONObject existing = editing ? entries().optJSONObject(index) : null;
        if (editing && existing == null) { toast("Item no longer exists."); showTab(currentTab); return; }
        final String type = editing ? typeOf(existing) : newType;
        final boolean note = "note".equals(type), totpOnly = "totp".equals(type), login = "login".equals(type);

        final Runnable[] saveRef = new Runnable[1];
        final String pageTitle = editing ? "Edit item"
                : (note ? "New secure note" : (totpOnly ? "New 2FA code" : "Add password"));
        LinearLayout p = startScreen(appBar(tr(pageTitle), true,
                pillAction("Save", () -> saveRef[0].run())), true);
        if (editing) backAction = () -> showEntry(index);

        final EditText title = bareEdit(note ? "Note title" : (totpOnly ? "Service name" : "Website or service name"), T_TEXT);
        final EditText username = bareEdit("Username or email (optional)", T_TEXT);
        final EditText password = bareEdit("Enter password", T_PASSWORD);
        final EditText url = bareEdit("Website address (optional)", T_URL);
        final EditText totp = bareEdit("2FA secret or otpauth:// link", T_TEXT);
        final EditText notes = bareEdit(note ? "Write your private note" : "Notes (optional)", T_NOTE);
        final EditText category = bareEdit("Folder / category (optional)", T_TEXT);
        final EditText appId = bareEdit("Android app package (optional)", T_TEXT);
        final boolean[] favorite = {false};
        if (existing != null) {
            title.setText(existing.optString("title", ""));
            username.setText(existing.optString("username", ""));
            password.setText(existing.optString("password", ""));
            url.setText(existing.optString("url", ""));
            totp.setText(existing.optString("totp", ""));
            notes.setText(note ? existing.optString("secret", "") : existing.optString("notes", ""));
            category.setText(existing.optString("category", ""));
            appId.setText(existing.optString("packageName", ""));
            favorite[0] = existing.optBoolean("favorite", false);
        }

        LinearLayout main = group();
        addRow(main, formRow("Title", title));
        if (login) {
            addRow(main, formRow("Username or email", username));
            final ImageView eye = iconButton(R.drawable.ic_eye, Theme.muted, "Show", () -> {});
            final boolean[] revealed = {false};
            eye.setOnClickListener(v -> {
                revealed[0] = !revealed[0];
                password.setTransformationMethod(revealed[0] ? null : PasswordTransformationMethod.getInstance());
                eye.setImageResource(revealed[0] ? R.drawable.ic_eye_off : R.drawable.ic_eye);
                password.setSelection(password.length());
            });
            ImageView gen = iconButton(R.drawable.ic_refresh, Theme.accentText, "Generate a strong password", () -> {
                password.setText(PasswordGenerator.generate(24, true, true, true, true, true));
                password.setSelection(password.length());
                if (!revealed[0]) eye.performClick();
            });
            addRow(main, formRow("Password", password, eye, gen));
            final Meter meter = new Meter();
            LinearLayout meterRow = vertical();
            meterRow.setPadding(dp(16), dp(2), dp(16), dp(12));
            meterRow.addView(meter.root);
            main.addView(meterRow);
            password.addTextChangedListener(watcher(() -> meter.set(password.getText().toString())));
            meter.set(password.getText().toString());
            addRow(main, formRow("Website", url));
        }
        p.addView(main);

        if (login || totpOnly) {
            p.addView(space(12));
            LinearLayout g2 = group();
            LinearLayout totpRow = formRow("2FA secret or otpauth:// link", totp);
            addRow(g2, totpRow);
            final TextView preview = raw("", 13, Theme.accentText);
            preview.setPadding(dp(16), dp(0), dp(16), dp(12));
            preview.setVisibility(View.GONE);
            g2.addView(preview);
            final Runnable updatePreview = () -> {
                String raw = totp.getText().toString().trim();
                if (raw.isEmpty()) { preview.setVisibility(View.GONE); return; }
                Totp t = Totp.parse(raw);
                preview.setVisibility(View.VISIBLE);
                if (t == null) {
                    preview.setTextColor(Theme.danger);
                    preview.setText(tr("Not a valid 2FA secret."));
                } else {
                    preview.setTextColor(Theme.accentText);
                    String c = t.code(System.currentTimeMillis());
                    preview.setText(tr("Current code") + ": " + (c == null ? "------" : Totp.group(c)));
                    t.wipe();
                }
            };
            totp.addTextChangedListener(watcher(updatePreview));
            updatePreview.run();
            p.addView(g2);
            p.addView(space(4));
            p.addView(text("Paste the setup key shown by the website, or the otpauth:// link from its QR code.", 12, Theme.muted));
        }

        p.addView(space(12));
        LinearLayout g3 = group();
        addRow(g3, formRow(note ? "Note" : "Notes", notes));
        LinearLayout folderRow = formRow("Folder", category);
        addRow(g3, folderRow);
        final TreeSet<String> existingFolders = folders();
        if (!existingFolders.isEmpty()) {
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout fc = new LinearLayout(this);
            fc.setPadding(dp(16), 0, dp(8), dp(12));
            for (final String f : existingFolders) fc.addView(chip(f, false, () -> category.setText(f)));
            hs.addView(fc);
            g3.addView(hs);
        }
        final PillSwitch favSwitch = toggle(favorite[0], on -> favorite[0] = on);
        addRow(g3, row("Add to favorites", null, favSwitch, null));
        p.addView(g3);

        if (login) {
            final LinearLayout advanced = vertical();
            advanced.setVisibility(View.GONE);
            LinearLayout g4 = group();
            addRow(g4, formRow("Android app package (optional)", appId));
            advanced.addView(space(8));
            advanced.addView(g4);
            advanced.addView(space(6));
            advanced.addView(text("Use this only if the app has no website. It must match the Android package name exactly.", 12, Theme.muted));
            TextView toggleAdv = medium(text("Advanced options", 13, Theme.accentText));
            toggleAdv.setPadding(dp(4), dp(14), dp(4), dp(6));
            toggleAdv.setOnClickListener(v ->
                    advanced.setVisibility(advanced.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
            p.addView(toggleAdv);
            p.addView(advanced);
        }

        p.addView(space(20));
        final Runnable save = () -> {
            String name = title.getText().toString().trim();
            if (name.isEmpty()) { toast("Add a title before saving."); title.requestFocus(); return; }
            String urlText = login ? url.getText().toString().trim() : "";
            if (login && urlText.isEmpty() && AutofillMatcher.looksLikeAddress(name)) {
                // The address was typed as the title: keep it as the Website so autofill can match it.
                urlText = name;
                String host = AutofillMatcher.normalizeHost(name);
                if (!host.isEmpty()) name = host;
            }
            if (login && password.getText().length() == 0) {
                toast("Enter a password or use Generate a strong password.");
                password.requestFocus();
                return;
            }
            String totpText = totp.getText().toString().trim();
            if (totpOnly && totpText.isEmpty()) { toast("Not a valid 2FA secret."); totp.requestFocus(); return; }
            if (!totpText.isEmpty()) {
                Totp check = Totp.parse(totpText);
                if (check == null) { toast("Not a valid 2FA secret."); totp.requestFocus(); return; }
                check.wipe();
            }
            try {
                JSONObject item = editing ? new JSONObject(existing.toString()) : new JSONObject();
                long now = System.currentTimeMillis();
                if (editing) item.put("modified", now);
                else { item.put("type", type); item.put("created", now); }
                item.put("title", name);
                item.put("category", category.getText().toString().trim());
                item.put("favorite", favorite[0]);
                item.put("username", login ? username.getText().toString() : "");
                String newPw = login ? password.getText().toString() : "";
                String oldPw = existing == null ? "" : existing.optString("password", "");
                item.put("password", newPw);
                item.put("url", urlText);
                item.put("packageName", login ? appId.getText().toString().trim() : "");
                item.put("totp", note ? "" : totpText);
                item.put("secret", note ? notes.getText().toString() : "");
                item.put("notes", note ? "" : notes.getText().toString());
                if (login && editing && !oldPw.isEmpty() && !oldPw.equals(newPw)) {
                    JSONArray hist = new JSONArray();
                    JSONObject entry = new JSONObject();
                    entry.put("pw", oldPw);
                    entry.put("ts", now);
                    hist.put(entry);
                    JSONArray prev = existing.optJSONArray("history");
                    if (prev != null) for (int i = 0; i < prev.length() && hist.length() < HISTORY_MAX; i++) hist.put(prev.opt(i));
                    item.put("history", hist);
                }
                JSONArray arr = entries();
                if (editing) arr.put(index, item); else arr.put(item);
                try { store.save(); }
                catch (Exception saveError) {
                    if (editing) arr.put(index, existing); else arr.remove(arr.length() - 1);
                    throw saveError;
                }
                toast(editing ? "Changes saved." : (note ? "Secure note saved." : "Password saved in your vault."));
                showEntry(editing ? index : arr.length() - 1);
            } catch (Exception e) { error(e); }
        };
        saveRef[0] = save;
        p.addView(button(editing ? "Save changes" : (note ? "Save secure note" : "Save password"), PRIMARY, save));
    }

    // ------------------------------------------------------------------ 2FA codes tab

    private void renderCodes() {
        LinearLayout p = tabScreen("2FA codes",
                iconButton(R.drawable.ic_plus, Theme.accentText, "Add item", () -> showEntryForm(-1, "totp")));
        final JSONArray arr = entries();
        ArrayList<Integer> order = sortedMatches("", "All", true);
        if (order.isEmpty()) {
            LinearLayout box = vertical();
            box.setGravity(Gravity.CENTER_HORIZONTAL);
            box.setPadding(dp(24), dp(48), dp(24), dp(24));
            FrameLayout badge = new FrameLayout(this);
            badge.setBackground(shape(Theme.accentSoft, 0, 28));
            FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(dp(30), dp(30));
            il.gravity = Gravity.CENTER;
            badge.addView(icon(R.drawable.ic_clock, Theme.accentText, 30), il);
            box.addView(badge, new LinearLayout.LayoutParams(dp(72), dp(72)));
            box.addView(space(16));
            TextView msg = text("No 2FA codes yet. Add the setup key of a website to see its codes here.", 15, Theme.muted);
            msg.setGravity(Gravity.CENTER);
            box.addView(msg);
            box.addView(space(16));
            box.addView(button("Add 2FA code", PRIMARY, () -> showEntryForm(-1, "totp")),
                    new LinearLayout.LayoutParams(dp(200), -2));
            p.addView(box);
            return;
        }
        p.addView(text("Tap a code to copy it. Hold to open the item.", 12, Theme.muted));
        p.addView(space(10));
        LinearLayout g = group();
        for (final int idx : order) {
            final JSONObject item = arr.optJSONObject(idx);
            Totp t = totpOf(item);
            if (t == null) continue;
            String title = displayTitle(item.optString("title", ""));
            LinearLayout r = horizontal();
            r.setPadding(dp(14), dp(12), dp(14), dp(12));
            r.setBackground(ripple(0, 0, 0));
            LinearLayout.LayoutParams av = new LinearLayout.LayoutParams(dp(40), dp(40));
            av.rightMargin = dp(14);
            r.addView(avatar(title.isEmpty() ? "?" : title, 40, 12), av);
            LinearLayout labels = vertical();
            TextView name = medium(raw(title.isEmpty() ? tr("Untitled") : title, 14, Theme.text));
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(name);
            TextView code = raw("", 24, Theme.accentText);
            code.setTypeface(Typeface.MONOSPACE);
            code.setLetterSpacing(.04f);
            labels.addView(code);
            String user = item.optString("username", "");
            if (!user.isEmpty()) {
                TextView u = raw(user, 12, Theme.muted);
                u.setSingleLine(true);
                u.setEllipsize(TextUtils.TruncateAt.END);
                labels.addView(u);
            }
            r.addView(labels, weighted());
            RingView ring = new RingView(this);
            r.addView(ring, new LinearLayout.LayoutParams(dp(34), dp(34)));
            final TotpTick tick = addTick(t, code, ring);
            r.setOnClickListener(v -> { if (tick.code != null) copySensitive("2FA code", tick.code); });
            r.setOnLongClickListener(v -> { showEntry(idx); return true; });
            addRow(g, r, 68);
        }
        p.addView(g);
    }

    // ------------------------------------------------------------------ security tab

    private View metricTile(String value, String name, int color) {
        LinearLayout box = vertical();
        box.setPadding(dp(14), dp(12), dp(14), dp(12));
        box.setBackground(shape(Theme.surface, Theme.border, 14));
        box.addView(medium(raw(value, 22, color)));
        box.addView(text(name, 12, Theme.muted));
        return box;
    }

    private void renderSecurity() {
        LinearLayout p = tabScreen("Security");
        int[] st = stats();
        JSONArray arr = entries();
        HashMap<String, Integer> counts = passwordCounts(arr);
        int attention = 0;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject it = arr.optJSONObject(i);
            if (it != null && needsAttention(it, counts)) attention++;
        }
        int logins = st[4];
        boolean good = attention == 0;

        LinearLayout hero = card();
        hero.setBackground(shape(good ? Theme.accentSoft : Theme.dangerSoft, 0, 18));
        int heroColor = good ? Theme.accentText : Theme.danger;
        TextView head = medium(text(logins == 0 ? "No passwords to check yet." : (good ? "All good" : "Needs attention"), 20, heroColor));
        hero.addView(head);
        hero.addView(space(4));
        String detail = logins == 0 ? tr("Offline password-pattern analysis. No breach lookup.")
                : (good ? tr("No weak or reused passwords found.")
                        : String.format(Locale.getDefault(), tr("%d need attention"), attention));
        hero.addView(raw(detail, 13, heroColor));
        p.addView(hero);
        p.addView(space(12));

        LinearLayout tiles = new LinearLayout(this);
        tiles.setBaselineAligned(false);
        LinearLayout.LayoutParams t1 = new LinearLayout.LayoutParams(0, -2, 1);
        t1.rightMargin = dp(8);
        LinearLayout.LayoutParams t2 = new LinearLayout.LayoutParams(0, -2, 1);
        t2.rightMargin = dp(8);
        tiles.addView(metricTile(String.valueOf(st[1]), "Weak", st[1] > 0 ? Theme.danger : Theme.text), t1);
        tiles.addView(metricTile(String.valueOf(st[2]), "Reused", st[2] > 0 ? Theme.danger : Theme.text), t2);
        tiles.addView(metricTile(st[3] + "/" + logins, "With 2FA", Theme.text), new LinearLayout.LayoutParams(0, -2, 1));
        p.addView(tiles);

        p.addView(section("NEEDS ATTENTION"));
        LinearLayout g = group();
        int shown = 0;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject item = arr.optJSONObject(i);
            if (item == null) continue;
            String flag = flagFor(item, counts);
            if (flag == null) continue;
            addRow(g, entryRow(i, item, true, flag), 68);
            shown++;
        }
        if (shown == 0) {
            TextView msg = text("No issues found.", 14, Theme.muted);
            msg.setGravity(Gravity.CENTER);
            msg.setPadding(0, dp(20), 0, dp(20));
            g.addView(msg);
        }
        p.addView(g);
        p.addView(space(16));
        p.addView(text("Ratings use offline heuristics for common passwords, keyboard patterns, sequences, repetition and estimated guessing resistance. They cannot confirm whether a password appeared in a data breach.", 12, Theme.muted));
    }

    // ------------------------------------------------------------------ generator

    private CharSequence colorize(String value) {
        SpannableString s = new SpannableString(value);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            int color = 0;
            if (c >= '0' && c <= '9') color = Theme.accentText;
            else if (!Character.isLetterOrDigit(c) && !Character.isWhitespace(c)) color = Theme.danger;
            if (color != 0) s.setSpan(new ForegroundColorSpan(color), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return s;
    }

    private void renderGenerator() {
        LinearLayout p = tabScreen("Generator");
        final boolean[] passphrase = {false};
        final int[] min = {8}, def = {24};
        final String[] current = {""};

        final TextView output = raw("", 20, Theme.text);
        output.setTypeface(Typeface.MONOSPACE);
        output.setLineSpacing(0f, 1.15f);
        final Meter meter = new Meter();
        LinearLayout result = card();
        result.addView(output);
        result.addView(space(12));
        result.addView(meter.root);
        p.addView(result);
        p.addView(space(12));

        final TextView lengthLabel = medium(raw("", 14, Theme.text));
        final SeekBar bar = new SeekBar(this);
        bar.setProgressTintList(ColorStateList.valueOf(Theme.accent));
        bar.setThumbTintList(ColorStateList.valueOf(Theme.accent));
        // Clearly visible track in both themes (the old border colour almost vanished on the page).
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(Theme.alpha(Theme.muted, 110)));
        bar.setProgressBackgroundTintMode(PorterDuff.Mode.SRC_IN);
        bar.setPadding(dp(8), dp(10), dp(8), dp(10));

        final PillSwitch[] opts = new PillSwitch[5];
        final Runnable regenerate = () -> {
            try {
                int n = min[0] + bar.getProgress();
                String value = passphrase[0]
                        ? PasswordGenerator.passphrase(n)
                        : PasswordGenerator.generate(n, opts[0].isChecked(), opts[1].isChecked(),
                                opts[2].isChecked(), opts[3].isChecked(), opts[4].isChecked());
                current[0] = value;
                output.setText(colorize(value));
                meter.set(value);
            } catch (Exception e) { toast(e.getMessage() == null ? "Error" : e.getMessage()); }
        };
        final Runnable updateLabel = () ->
                lengthLabel.setText(tr(passphrase[0] ? "Words" : "Length") + ": " + (min[0] + bar.getProgress()));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                updateLabel.run();
                if (fromUser) regenerate.run();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });

        final LinearLayout optionsGroup = group();
        String[] optLabels = {"Uppercase A–Z", "Lowercase a–z", "Numbers 0–9", "Symbols", "Exclude ambiguous characters"};
        for (int i = 0; i < optLabels.length; i++) {
            opts[i] = toggle(true, checked -> regenerate.run());
            addRow(optionsGroup, row(optLabels[i], null, opts[i], null));
        }

        final Runnable applyMode = () -> {
            min[0] = passphrase[0] ? 4 : 8;
            def[0] = passphrase[0] ? 8 : 24;
            int max = passphrase[0] ? 12 : 128;
            bar.setMax(max - min[0]);
            bar.setProgress(def[0] - min[0]);
            optionsGroup.setVisibility(passphrase[0] ? View.GONE : View.VISIBLE);
            updateLabel.run();
            regenerate.run();
        };

        p.addView(segmented(new String[]{"Password", "Passphrase"}, 0, i -> { passphrase[0] = i == 1; applyMode.run(); }));
        p.addView(space(16));
        LinearLayout sliderCard = card();
        sliderCard.addView(lengthLabel);
        sliderCard.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        p.addView(sliderCard);
        p.addView(space(12));
        p.addView(optionsGroup);
        p.addView(space(16));
        p.addView(pair(button("Generate", PRIMARY, regenerate),
                button("Copy password", SECONDARY, () -> {
                    if (!current[0].isEmpty()) copySensitive("Generated password", current[0]);
                })));
        applyMode.run();
    }

    // ------------------------------------------------------------------ settings

    private View chevronRight() { return icon(R.drawable.ic_chevron_right, Theme.muted, 18); }

    private void renderSettings() {
        LinearLayout p = tabScreen("Settings");

        // Appearance
        p.addView(section("APPEARANCE"));
        LinearLayout look = group();
        LinearLayout themeBlock = vertical();
        themeBlock.setPadding(dp(16), dp(14), dp(16), dp(14));
        themeBlock.addView(medium(text("Theme", 15, Theme.text)));
        themeBlock.addView(space(10));
        themeBlock.addView(segmented(new String[]{"Light", "Dark"}, lightTheme() ? 0 : 1, i -> {
            prefs().edit().putBoolean("light_theme", i == 0).apply();
            showTab("Settings");
        }));
        addRow(look, themeBlock);
        addRow(look, languageRow());
        p.addView(look);

        // Security
        p.addView(section("SECURITY"));
        LinearLayout sec = group();
        final long[] lockOptions = {30_000L, 60_000L, 300_000L, 900_000L};
        int lockSel = 1;
        for (int i = 0; i < lockOptions.length; i++) if (lockOptions[i] == autoLockMs()) lockSel = i;
        LinearLayout autoLock = vertical();
        autoLock.setPadding(dp(16), dp(14), dp(16), dp(14));
        autoLock.addView(medium(text("Auto-lock", 15, Theme.text)));
        autoLock.addView(text("Locks the vault after this time in the background.", 12, Theme.muted));
        autoLock.addView(space(10));
        autoLock.addView(segmented(new String[]{"30 s", "1 min", "5 min", "15 min"}, lockSel,
                i -> privacyPrefs().edit().putLong("autolock_ms", lockOptions[i]).apply()));
        addRow(sec, autoLock);

        PillSwitch bio = toggle(BiometricVault.isEnabled(this), checked -> {
            if (checked) {
                try {
                    BiometricVault.enable(this, store.activeKeyCopy(), new BiometricVault.Result() {
                        @Override public void success(byte[] ignored) { toast("Biometric unlock enabled."); showTab("Settings"); }
                        @Override public void failure(String message) { toast(message); showTab("Settings"); }
                    });
                } catch (Exception e) { error(e); showTab("Settings"); }
            } else {
                BiometricVault.clear(this);
                toast("Biometric unlock disabled.");
                showTab("Settings");
            }
        });
        bio.setEnabled(BiometricVault.supported());
        addRow(sec, row("Biometric unlock", "Use fingerprint or face. Your master password stays the recovery method.", bio, null));

        addRow(sec, row("Block screenshots", "Blocks Android screenshots and most screen recordings inside Vault.",
                toggle(pref("block_screenshots", true), checked -> {
                    privacyPrefs().edit().putBoolean("block_screenshots", checked).apply();
                    applyPrivacyProtection();
                    toast(checked ? "Screenshot blocking enabled." : "Screenshot blocking disabled.");
                }), null));
        addRow(sec, row("Hide app preview", "Hides Vault content in Android Recents while the app is in background.",
                toggle(pref("hide_app_preview", true), checked -> {
                    privacyPrefs().edit().putBoolean("hide_app_preview", checked).apply();
                    applyPrivacyProtection();
                    toast(checked ? "App preview protection enabled." : "App preview protection disabled.");
                }), null));
        addRow(sec, row("Change master password", "Re-encrypts the vault with a new password.",
                chevronRight(), this::showChangePassword));
        p.addView(sec);

        // Backup
        p.addView(section("BACKUP"));
        LinearLayout data = group();
        addRow(data, row("Export encrypted JSON backup", "Saved as an encrypted file with its own password.", chevronRight(), this::startExport));
        addRow(data, row("Import encrypted JSON backup", "Replaces the current vault with a backup.", chevronRight(), this::startImport));
        addRow(data, row("Import from CSV", "From Bitwarden, Chrome, Firefox, 1Password or LastPass. Adds to this vault.",
                chevronRight(), this::startCsvImport));
        p.addView(data);

        // Autofill
        p.addView(section("AUTOFILL"));
        LinearLayout fill = group();
        addRow(fill, row("Set Vault as Android autofill service", "Autofill works while the vault is unlocked.", chevronRight(), () -> {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE,
                        Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                try { startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)); }
                catch (Exception ignored) { toast("Open Android Settings and search for Autofill service."); }
            }
        }));
        p.addView(fill);

        p.addView(space(24));
        p.addView(button("Lock vault", () -> {
            store.lock();
            biometricPromptStarted = false;
            showUnlock();
        }));
        p.addView(space(16));
        p.addView(text("Vault stores encrypted data in app-private storage and never uses the network. The master password cannot be recovered if lost, so keep an encrypted backup in a separate safe place.", 12, Theme.muted));
        String ver = "";
        try { ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) {}
        p.addView(space(16));
        TextView verView = raw("Vault  ·  " + tr("Version") + " " + ver, 12, Theme.muted);
        verView.setGravity(Gravity.CENTER);
        p.addView(verView);
    }

    private View languageRow() {
        int selected = 0;
        for (int i = 0; i < LocaleText.CODES.length; i++) if (LocaleText.CODES[i].equals(languageCode())) selected = i;
        LinearLayout trail = horizontal();
        trail.addView(raw(LocaleText.NAMES[selected], 14, Theme.muted));
        trail.addView(chevronRight());
        return row("Language", "Select the language used throughout Vault.", trail, this::pickLanguage);
    }

    private void pickLanguage() {
        int selected = 0;
        for (int i = 0; i < LocaleText.CODES.length; i++) if (LocaleText.CODES[i].equals(languageCode())) selected = i;
        showSecure(dialog().setTitle(tr("Language"))
                .setSingleChoiceItems(LocaleText.NAMES, selected, (d, which) -> {
                    prefs().edit().putString("language", LocaleText.CODES[which]).apply();
                    d.dismiss();
                    showTab(currentTab);
                })
                .setNegativeButton(tr("Cancel"), null));
    }

    // ------------------------------------------------------------------ change master password

    private void showChangePassword() {
        final Field cur = dialogField("Current master password", T_PASSWORD);
        final Field fresh = dialogField("New master password (14+ characters)", T_PASSWORD);
        final Field again = dialogField("Confirm new master password", T_PASSWORD);
        final Meter meter = new Meter();
        fresh.edit.addTextChangedListener(watcher(() -> meter.set(fresh.value())));
        ScrollView sv = new ScrollView(this);
        sv.addView(dialogBox(cur.view, fresh.view, again.view, meter.root));
        showForm(dialog().setTitle(tr("Change master password"))
                .setMessage(tr("Biometric unlock will be turned off and must be enabled again. Keep a fresh encrypted backup."))
                .setView(sv)
                .setNegativeButton(tr("Cancel"), null)
                .setPositiveButton(tr("Change"), null), () -> {
            char[] a = cur.value().toCharArray();
            char[] b = fresh.value().toCharArray();
            char[] c = again.value().toCharArray();
            try {
                if (b.length < 14) { toast("Use at least 14 characters."); return false; }
                if (!Arrays.equals(b, c)) { toast("Passwords do not match."); return false; }
                if (Arrays.equals(a, b)) { toast("The new password must be different."); return false; }
                try {
                    store.changePassword(a, b);
                } catch (SecurityException wrong) {
                    toast("Wrong current password.");
                    return false;
                } catch (Exception e) { error(e); return false; }
                BiometricVault.clear(this);
                clearFailures();
                toast("Master password changed. Re-enable biometric unlock if desired.");
                showTab("Settings");
                return true;
            } finally {
                Arrays.fill(a, '\0'); Arrays.fill(b, '\0'); Arrays.fill(c, '\0');
            }
        });
    }

    // ------------------------------------------------------------------ backup

    private void startExport() {
        final Field backupPass = dialogField("New backup password (14+ characters)", T_PASSWORD);
        final Field backupConfirm = dialogField("Confirm backup password", T_PASSWORD);
        showForm(dialog().setTitle(tr("Protect backup"))
                .setMessage(tr("This password is independent from your vault master password. You will need it to open this backup."))
                .setView(dialogBox(backupPass.view, backupConfirm.view))
                .setNegativeButton(tr("Cancel"), null)
                .setPositiveButton(tr("Continue"), null), () -> {
            String a = backupPass.value(), b = backupConfirm.value();
            if (a.length() < 14 || !a.equals(b)) {
                toast("Passwords must match and contain at least 14 characters.");
                return false;
            }
            clearPendingBackupPassword();
            pendingBackupPassword = a.toCharArray();
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                    .putExtra(Intent.EXTRA_TITLE, "Vault-backup.json"), CREATE_BACKUP);
            return true;
        });
    }

    private void startImport() {
        if (store != null && store.isUnlocked()) {
            showSecure(dialog().setTitle(tr("Replace current vault?"))
                    .setMessage(tr("Restoring a backup replaces every item in the current vault. This cannot be undone."))
                    .setNegativeButton(tr("Cancel"), null)
                    .setPositiveButton(tr("Continue"), (d, w) -> openBackup()));
        } else openBackup();
    }

    private void openBackup() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, OPEN_BACKUP);
    }

    private void clearPendingBackupPassword() {
        if (pendingBackupPassword != null) { Arrays.fill(pendingBackupPassword, '\0'); pendingBackupPassword = null; }
    }

    private byte[] readLimited(InputStream in) throws IOException {
        if (in == null) throw new IOException("Could not open the selected file.");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n, total = 0;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > MAX_BACKUP_BYTES) throw new IOException("Backup file is too large.");
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            if (requestCode == CREATE_BACKUP) clearPendingBackupPassword();
            return;
        }
        Uri uri = data.getData();
        try {
            if (requestCode == CREATE_BACKUP) {
                writeBackup(uri);
            } else if (requestCode == OPEN_BACKUP) {
                byte[] bytes;
                try (InputStream in = getContentResolver().openInputStream(uri)) { bytes = readLimited(in); }
                promptBackupPassword(bytes);
            } else if (requestCode == OPEN_CSV) {
                byte[] bytes;
                try (InputStream in = getContentResolver().openInputStream(uri)) { bytes = readLimited(in); }
                String csvText = new String(bytes, StandardCharsets.UTF_8);
                Arrays.fill(bytes, (byte) 0);
                confirmCsv(CsvImport.parse(csvText), uri);
            }
        } catch (Exception e) {
            clearPendingBackupPassword();
            error(e);
        }
    }

    private void writeBackup(Uri uri) throws Exception {
        if (pendingBackupPassword == null) throw new IllegalStateException("Backup password missing.");
        byte[] bytes = null, check = null;
        try {
            bytes = store.encryptedBackup(pendingBackupPassword);
            if (bytes == null || bytes.length < 100) throw new IOException("Backup data is empty; nothing was written.");
            try (OutputStream out = getContentResolver().openOutputStream(uri, "w")) {
                if (out == null) throw new IOException("Android could not open the selected backup file.");
                out.write(bytes);
                out.flush();
            }
            try (InputStream in = getContentResolver().openInputStream(uri)) { check = readLimited(in); }
            if (!Arrays.equals(bytes, check) || check.length < 100)
                throw new IOException("Backup verification failed. Android returned " + check.length
                        + " bytes after writing. Try saving to Downloads or internal storage.");
            toast("Backup saved and verified: " + check.length + " bytes.");
        } finally {
            if (bytes != null) Arrays.fill(bytes, (byte) 0);
            if (check != null) Arrays.fill(check, (byte) 0);
            clearPendingBackupPassword();
        }
    }

    private void promptBackupPassword(final byte[] bytes) {
        final Field backupPass = dialogField("Backup password", T_PASSWORD);
        showSecure(dialog().setTitle(tr("Decrypt backup"))
                .setMessage(tr("Enter the separate password used when this backup was created."))
                .setView(dialogBox(backupPass.view))
                .setNegativeButton(tr("Cancel"), (d, w) -> Arrays.fill(bytes, (byte) 0))
                .setPositiveButton(tr("Continue"), (d, w) -> {
                    char[] bp = backupPass.value().toCharArray();
                    try {
                        promptVaultPassword(VaultBackup.decrypt(bytes, bp));
                    } catch (Exception e) {
                        toast("Backup decryption failed. Check the backup password.");
                    } finally { Arrays.fill(bp, '\0'); Arrays.fill(bytes, (byte) 0); }
                }));
    }

    private void promptVaultPassword(final byte[] inner) {
        final Field vaultPass = dialogField("Vault master password", T_PASSWORD);
        showSecure(dialog().setTitle(tr("Unlock restored vault"))
                .setMessage(tr("Now enter the master password that protects the vault itself."))
                .setView(dialogBox(vaultPass.view))
                .setNegativeButton(tr("Cancel"), (d, w) -> Arrays.fill(inner, (byte) 0))
                .setPositiveButton(tr("Restore"), (d, w) -> {
                    char[] vp = vaultPass.value().toCharArray();
                    try {
                        store.importBackup(inner, vp);
                        BiometricVault.clear(this);
                        clearFailures();
                        showHome();
                        toast("Backup restored. Re-enable biometric unlock if desired.");
                    } catch (Exception e) {
                        toast("Restore failed. Check the vault password and backup.");
                    } finally { Arrays.fill(vp, '\0'); Arrays.fill(inner, (byte) 0); }
                }));
    }

    // ------------------------------------------------------------------ CSV import

    private void startCsvImport() {
        showSecure(dialog().setTitle(tr("Import from CSV"))
                .setMessage(tr("A CSV export is NOT encrypted: anyone who can open the file can read every password. Import it, then delete the file."))
                .setNegativeButton(tr("Cancel"), null)
                .setPositiveButton(tr("Choose file"), (d, w) -> {
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    startActivityForResult(i, OPEN_CSV);
                }));
    }

    private static String dedupeKey(String type, String title, String user, String url) {
        return (type + "|" + title + "|" + user + "|" + url).trim().toLowerCase(Locale.ROOT);
    }

    private void confirmCsv(final CsvImport.Result r, final Uri source) {
        if (!r.recognised || r.items.isEmpty()) {
            toast("No importable items were found in this file.");
            return;
        }
        String msg = String.format(Locale.getDefault(), tr("Import %d items into this vault?"), r.items.size());
        if (r.skipped > 0) msg += "\n" + String.format(Locale.getDefault(), tr("%d empty rows will be skipped."), r.skipped);
        showSecure(dialog().setTitle(tr("Import from CSV")).setMessage(msg)
                .setNegativeButton(tr("Cancel"), null)
                .setPositiveButton(tr("Import"), (d, w) -> applyCsv(r, source)));
    }

    private void applyCsv(CsvImport.Result r, final Uri source) {
        JSONArray arr = entries();
        int before = arr.length();
        HashSet<String> seen = new HashSet<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject it = arr.optJSONObject(i);
            if (it != null) seen.add(dedupeKey(typeOf(it), it.optString("title", ""),
                    it.optString("username", ""), it.optString("url", "")));
        }
        int added = 0, duplicates = 0;
        try {
            long now = System.currentTimeMillis();
            for (CsvImport.Item c : r.items) {
                String key = dedupeKey(c.type, c.title, c.username, c.url);
                if (!seen.add(key)) { duplicates++; continue; }
                boolean note = "note".equals(c.type);
                JSONObject o = new JSONObject();
                o.put("type", c.type);
                o.put("title", c.title);
                o.put("category", c.folder);
                o.put("username", note ? "" : c.username);
                o.put("password", note ? "" : c.password);
                o.put("url", note ? "" : c.url);
                o.put("packageName", "");
                o.put("secret", note ? c.notes : "");
                o.put("notes", note ? "" : c.notes);
                o.put("totp", note || Totp.parse(c.totp) == null ? "" : c.totp);
                o.put("favorite", c.favorite);
                o.put("created", now);
                arr.put(o);
                added++;
            }
            if (added == 0) { toast("Nothing new to import: all items already exist."); return; }
            try { store.save(); }
            catch (Exception saveError) {
                while (arr.length() > before) arr.remove(arr.length() - 1);
                throw saveError;
            }
        } catch (Exception e) {
            while (arr.length() > before) arr.remove(arr.length() - 1);
            error(e);
            return;
        }
        toast(String.format(Locale.getDefault(), tr("Imported %d items (%d duplicates skipped)."), added, duplicates));
        showTab("Home");
        offerDeleteSource(source);
    }

    /** The CSV holds every password in clear text, so offer to delete it right away. */
    private void offerDeleteSource(final Uri source) {
        showSecure(dialog().setTitle(tr("Delete the CSV file?"))
                .setMessage(tr("The file you imported contains your passwords in plain text. Delete it now."))
                .setNegativeButton(tr("Keep"), null)
                .setPositiveButton(tr("Delete"), (d, w) -> {
                    try {
                        boolean ok = android.provider.DocumentsContract.deleteDocument(getContentResolver(), source);
                        toast(ok ? "File deleted." : "Could not delete the file. Delete it manually from your Files app.");
                    } catch (Exception e) {
                        toast("Could not delete the file. Delete it manually from your Files app.");
                    }
                }));
    }
}
