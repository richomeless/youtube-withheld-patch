package app.template.extension.ytwithheld;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

/**
 * In-app settings screen launched from YouTube Settings.
 * Lets the user toggle the relay, change or clear the relay URL, exclude
 * offline/player endpoints so built-in downloads work directly, inspect recent
 * host+path decisions (in memory only), and restart YouTube cleanly.
 */
public final class WithheldSettingsActivity extends Activity {

    private boolean isArabic;
    private boolean isDark;

    private int bgColor;
    private int cardColor;
    private int strokeColor;
    private int textPrimary;
    private int textSecondary;
    private int accentColor;
    private int dangerColor;
    private int okColor;
    private int warnColor;

    private TextView statusBadge;
    private TextView statusDetail;
    private Switch enabledSwitch;
    private EditText urlInput;
    private Switch offlineSwitch;
    private Switch playerSwitch;
    private TextView logText;

    private boolean loadedEnabled;
    private String loadedUrl = "";
    private boolean loadedBypassOffline;
    private boolean loadedBypassPlayer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        WithheldRelay.init(this);

        String lang = Locale.getDefault().getLanguage();
        isArabic = lang != null && lang.startsWith("ar");
        int nightMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        isDark = nightMode == Configuration.UI_MODE_NIGHT_YES;

        initPalette();
        Window window = getWindow();
        if (window != null) {
            window.setStatusBarColor(bgColor);
            window.setNavigationBarColor(bgColor);
            int flags = window.getDecorView().getSystemUiVisibility();
            if (!isDark) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            } else {
                flags &= ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
            }
            window.getDecorView().setSystemUiVisibility(flags);
        }
        buildUi();
        loadValuesIntoUi();
        refreshLog();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshLog();
    }

    private void initPalette() {
        if (isDark) {
            bgColor = Color.parseColor("#0F0F0F");
            cardColor = Color.parseColor("#1E1E1E");
            strokeColor = Color.parseColor("#333333");
            textPrimary = Color.parseColor("#F1F1F1");
            textSecondary = Color.parseColor("#AAAAAA");
            accentColor = Color.parseColor("#3EA6FF");
            dangerColor = Color.parseColor("#FF5C5C");
            okColor = Color.parseColor("#2BA640");
            warnColor = Color.parseColor("#FFB300");
        } else {
            bgColor = Color.parseColor("#F5F5F5");
            cardColor = Color.parseColor("#FFFFFF");
            strokeColor = Color.parseColor("#DDDDDD");
            textPrimary = Color.parseColor("#0F0F0F");
            textSecondary = Color.parseColor("#606060");
            accentColor = Color.parseColor("#065FD4");
            dangerColor = Color.parseColor("#CC0000");
            okColor = Color.parseColor("#137333");
            warnColor = Color.parseColor("#B06000");
        }
    }

    private String t(String ar, String en) {
        return isArabic ? ar : en;
    }

    private int dp(int value) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                getResources().getDisplayMetrics()
        );
    }

    private GradientDrawable roundedBox(int fill, int stroke, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        if (stroke != Color.TRANSPARENT) {
            d.setStroke(dp(1), stroke);
        }
        return d;
    }

    private void buildUi() {
        final ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(bgColor);
        scroll.setFillViewport(true);

        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(24));
        if (isArabic) {
            root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        } else {
            root.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        }

        // Respect system bars on Android 15/16 edge-to-edge layouts.
        final int basePad = dp(16);
        final int baseBottom = dp(24);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            root.setPadding(
                    basePad + insets.getSystemWindowInsetLeft(),
                    basePad + insets.getSystemWindowInsetTop(),
                    basePad + insets.getSystemWindowInsetRight(),
                    baseBottom + insets.getSystemWindowInsetBottom()
            );
            return insets;
        });

        // Header bar
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, dp(12));

        Button backBtn = new Button(this);
        backBtn.setText(isArabic ? "→" : "←");
        backBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        backBtn.setTextColor(textPrimary);
        backBtn.setBackground(roundedBox(cardColor, strokeColor, 10));
        backBtn.setMinimumWidth(0);
        backBtn.setMinWidth(dp(44));
        backBtn.setMinimumHeight(dp(40));
        backBtn.setOnClickListener(v -> finish());
        header.addView(backBtn, new LinearLayout.LayoutParams(dp(44), dp(40)));

        TextView title = new TextView(this);
        title.setText(t("تجاوز حجب الدولة (Relay)", "Country withheld bypass"));
        title.setTextColor(textPrimary);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginStart(dp(12));
        header.addView(title, titleParams);

        root.addView(header);

        // Status card
        LinearLayout statusCard = makeCard();
        statusBadge = new TextView(this);
        statusBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        statusBadge.setTypeface(null, Typeface.BOLD);
        statusBadge.setTextColor(Color.WHITE);
        statusBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        LinearLayout.LayoutParams badgeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusCard.addView(statusBadge, badgeParams);

        statusDetail = new TextView(this);
        statusDetail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        statusDetail.setTextColor(textSecondary);
        statusDetail.setPadding(0, dp(8), 0, 0);
        statusCard.addView(statusDetail);
        root.addView(statusCard, cardParams());

        // Main settings card
        LinearLayout settingsCard = makeCard();

        enabledSwitch = makeSwitchRow(
                settingsCard,
                t("تفعيل تمرير الـ API عبر الـ Relay", "Enable relay bypass"),
                t("عند التعطيل تذهب جميع طلبات يوتيوب مباشرة بدون تغيير.",
                        "When off, all YouTube requests go direct."),
                null
        );
        enabledSwitch.setOnCheckedChangeListener((btn, checked) -> updateStatusPreview());

        addDivider(settingsCard);

        TextView urlLabel = new TextView(this);
        urlLabel.setText(t("رابط الـ Relay (HTTPS)", "Relay URL (HTTPS)"));
        urlLabel.setTextColor(textPrimary);
        urlLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        urlLabel.setTypeface(null, Typeface.BOLD);
        urlLabel.setPadding(0, dp(4), 0, dp(4));
        settingsCard.addView(urlLabel);

        TextView urlHint = new TextView(this);
        urlHint.setText(t(
                "اتركه فارغاً للتعطيل. لا يتم تضمين أي سيرفر افتراضي لحماية خصوصيتك.",
                "Leave empty to disable. No relay is bundled for your privacy."));
        urlHint.setTextColor(textSecondary);
        urlHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        urlHint.setPadding(0, 0, 0, dp(8));
        settingsCard.addView(urlHint);

        urlInput = new EditText(this);
        urlInput.setHint("https://your-worker.workers.dev");
        urlInput.setHintTextColor(textSecondary);
        urlInput.setTextColor(textPrimary);
        urlInput.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setSingleLine(true);
        urlInput.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        urlInput.setTextDirection(View.TEXT_DIRECTION_LTR);
        urlInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        urlInput.setBackground(roundedBox(bgColor, strokeColor, 8));
        settingsCard.addView(urlInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(settingsCard, cardParams());

        // Downloads compatibility card
        LinearLayout dlCard = makeCard();
        TextView dlHeader = new TextView(this);
        dlHeader.setText(t("توافق التحميل الأوفلاين", "Offline downloads compatibility"));
        dlHeader.setTextColor(textPrimary);
        dlHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        dlHeader.setTypeface(null, Typeface.BOLD);
        dlHeader.setPadding(0, 0, 0, dp(6));
        dlCard.addView(dlHeader);

        offlineSwitch = makeSwitchRow(
                dlCard,
                t("استثناء طلبات التحميل (/offline)", "Keep /offline requests direct"),
                t("يرسل طلبات التحميل الأوفلاين مباشرة من دولتك (موصى به ومفعّل افتراضياً).",
                        "Routes offline download API requests directly from your country."),
                null
        );
        offlineSwitch.setOnCheckedChangeListener((btn, checked) -> updateStatusPreview());

        addDivider(dlCard);

        playerSwitch = makeSwitchRow(
                dlCard,
                t("استثناء /youtubei/v1/player (تجريبي)", "Keep /youtubei/v1/player direct"),
                t("فعّله فقط إذا استمر التحميل معلقاً على 0%؛ قد يمنع تشغيل بعض الفيديوهات المحجوبة.",
                        "Enable only if downloads stay at 0%; may prevent some withheld videos from playing."),
                null
        );
        playerSwitch.setOnCheckedChangeListener((btn, checked) -> updateStatusPreview());

        root.addView(dlCard, cardParams());

        // Action buttons
        Button saveBtn = makeButton(
                t("حفظ الإعدادات", "Save settings"),
                accentColor,
                Color.WHITE
        );
        saveBtn.setOnClickListener(v -> onSaveClicked());
        root.addView(saveBtn, buttonParams(dp(10)));

        Button restartBtn = makeButton(
                t("إعادة تشغيل يوتيوب", "Restart YouTube"),
                okColor,
                Color.WHITE
        );
        restartBtn.setOnClickListener(v -> onRestartClicked());
        root.addView(restartBtn, buttonParams(dp(10)));

        Button resetBtn = makeButton(
                t("إعادة للإعداد الافتراضي (وقت الباتش)", "Reset to patch default"),
                cardColor,
                textPrimary
        );
        resetBtn.setBackground(roundedBox(cardColor, strokeColor, 10));
        resetBtn.setOnClickListener(v -> onResetClicked());
        root.addView(resetBtn, buttonParams(dp(16)));

        // Privacy-safe in-memory log card
        LinearLayout logCard = makeCard();
        LinearLayout logHeader = new LinearLayout(this);
        logHeader.setOrientation(LinearLayout.HORIZONTAL);
        logHeader.setGravity(Gravity.CENTER_VERTICAL);

        TextView logTitle = new TextView(this);
        logTitle.setText(t("آخر طلبات API (في الذاكرة فقط)", "Recent API paths (in-memory only)"));
        logTitle.setTextColor(textPrimary);
        logTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        logTitle.setTypeface(null, Typeface.BOLD);
        logHeader.addView(logTitle, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button refreshLogBtn = makeMiniButton(t("تحديث", "Refresh"));
        refreshLogBtn.setOnClickListener(v -> refreshLog());
        logHeader.addView(refreshLogBtn);

        View spacer = new View(this);
        logHeader.addView(spacer, new LinearLayout.LayoutParams(dp(6), 1));

        Button clearLogBtn = makeMiniButton(t("مسح", "Clear"));
        clearLogBtn.setOnClickListener(v -> {
            WithheldRelay.clearRecentLog();
            refreshLog();
        });
        logHeader.addView(clearLogBtn);

        logCard.addView(logHeader);

        TextView logNote = new TextView(this);
        logNote.setText(t(
                "يعرض host + path فقط بدون أي توكنات أو query أو headers، ولا يُحفظ على القرص.",
                "Shows host + path only (no query, tokens, or headers); never saved to disk."));
        logNote.setTextColor(textSecondary);
        logNote.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        logNote.setPadding(0, dp(4), 0, dp(8));
        logCard.addView(logNote);

        logText = new TextView(this);
        logText.setTextColor(textPrimary);
        logText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        logText.setTypeface(Typeface.MONOSPACE);
        logText.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        logText.setTextDirection(View.TEXT_DIRECTION_LTR);
        logText.setPadding(dp(10), dp(10), dp(10), dp(10));
        logText.setBackground(roundedBox(bgColor, strokeColor, 8));
        logCard.addView(logText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(logCard, cardParams());

        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);
    }

    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackground(roundedBox(cardColor, strokeColor, 12));
        return card;
    }

    private LinearLayout.LayoutParams cardParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        return lp;
    }

    private LinearLayout.LayoutParams buttonParams(int bottomMarginPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        lp.bottomMargin = bottomMarginPx;
        return lp;
    }

    private void addDivider(LinearLayout parent) {
        View divider = new View(this);
        divider.setBackgroundColor(strokeColor);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        lp.topMargin = dp(10);
        lp.bottomMargin = dp(10);
        parent.addView(divider, lp);
    }

    private Switch makeSwitchRow(LinearLayout parent, String titleText, String subtitleText, String unused) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(this);
        title.setText(titleText);
        title.setTextColor(textPrimary);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTypeface(null, Typeface.BOLD);
        textCol.addView(title);

        if (subtitleText != null && !subtitleText.isEmpty()) {
            TextView sub = new TextView(this);
            sub.setText(subtitleText);
            sub.setTextColor(textSecondary);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            sub.setPadding(0, dp(2), 0, 0);
            textCol.addView(sub);
        }

        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textParams.setMarginEnd(dp(12));
        row.addView(textCol, textParams);

        Switch sw = new Switch(this);
        row.addView(sw, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        row.setOnClickListener(v -> sw.toggle());
        parent.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return sw;
    }

    private Button makeButton(String label, int bg, int fg) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setTextColor(fg);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        btn.setTypeface(null, Typeface.BOLD);
        btn.setBackground(roundedBox(bg, Color.TRANSPARENT, 10));
        return btn;
    }

    private Button makeMiniButton(String label) {
        Button btn = new Button(this);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setTextColor(textPrimary);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        btn.setMinimumWidth(0);
        btn.setMinWidth(0);
        btn.setMinimumHeight(dp(32));
        btn.setPadding(dp(10), dp(4), dp(10), dp(4));
        btn.setBackground(roundedBox(bgColor, strokeColor, 8));
        return btn;
    }

    private void loadValuesIntoUi() {
        loadedEnabled = WithheldRelay.isEnabled(this);
        loadedUrl = WithheldRelay.getEffectiveRelayUrl(this);
        loadedBypassOffline = WithheldRelay.isBypassOffline(this);
        loadedBypassPlayer = WithheldRelay.isBypassPlayer(this);

        enabledSwitch.setChecked(loadedEnabled);
        urlInput.setText(loadedUrl);
        offlineSwitch.setChecked(loadedBypassOffline);
        playerSwitch.setChecked(loadedBypassPlayer);
        updateStatusPreview();
    }

    private void updateStatusPreview() {
        String savedStatus;
        if (loadedEnabled && !loadedUrl.isEmpty()) {
            statusBadge.setText(t("مفعّل حالياً", "ACTIVE"));
            statusBadge.setBackground(roundedBox(okColor, Color.TRANSPARENT, 6));
            savedStatus = t(
                    "الرابط المحفوظ: " + loadedUrl + "\nيُفضّل إعادة تشغيل يوتيوب بعد أي تعديل لتحديث الكاش.",
                    "Saved relay: " + loadedUrl + "\nRestart YouTube after changes to clear cached responses.");
        } else if (loadedEnabled) {
            statusBadge.setText(t("مفعّل بدون رابط", "ENABLED (NO URL)"));
            statusBadge.setBackground(roundedBox(warnColor, Color.TRANSPARENT, 6));
            savedStatus = t(
                    "أضف رابط HTTPS للـ Relay ثم اضغط حفظ.",
                    "Add an HTTPS relay URL and tap Save.");
        } else {
            statusBadge.setText(t("معطّل حالياً", "DISABLED"));
            statusBadge.setBackground(roundedBox(dangerColor, Color.TRANSPARENT, 6));
            savedStatus = t(
                    "جميع طلبات API تذهب مباشرة بدون Relay.",
                    "All API requests go direct without a relay.");
        }

        if (hasUnsavedChanges()) {
            statusDetail.setText(savedStatus + "\n" + t("يوجد تغييرات غير محفوظة.", "You have unsaved changes."));
        } else {
            statusDetail.setText(savedStatus);
        }
    }

    private boolean hasUnsavedChanges() {
        String currentUrl = WithheldRelay.normalizeUrl(
                urlInput.getText() == null ? "" : urlInput.getText().toString());
        return enabledSwitch.isChecked() != loadedEnabled
                || !currentUrl.equals(loadedUrl)
                || offlineSwitch.isChecked() != loadedBypassOffline
                || playerSwitch.isChecked() != loadedBypassPlayer;
    }

    private boolean trySaveCurrentInputs() {
        String raw = urlInput.getText() == null ? "" : urlInput.getText().toString();
        if (!WithheldRelay.isValidRelayUrl(raw)) {
            Toast.makeText(
                    this,
                    t("الرابط غير صالح. يجب أن يبدأ بـ https:// أو يكون فارغاً.",
                            "Invalid URL. Must start with https:// or be empty."),
                    Toast.LENGTH_LONG
            ).show();
            return false;
        }
        String normalized = WithheldRelay.normalizeUrl(raw);
        boolean wantsEnabled = enabledSwitch.isChecked();
        if (wantsEnabled && normalized.isEmpty()) {
            wantsEnabled = false;
            enabledSwitch.setChecked(false);
            Toast.makeText(
                    this,
                    t("تم تعطيل الباتش لأن رابط الـ Relay فارغ.",
                            "Relay disabled because the URL is empty."),
                    Toast.LENGTH_SHORT
            ).show();
        }
        WithheldRelay.saveSettings(
                this,
                wantsEnabled,
                normalized,
                offlineSwitch.isChecked(),
                playerSwitch.isChecked()
        );
        loadedEnabled = wantsEnabled;
        loadedUrl = normalized;
        loadedBypassOffline = offlineSwitch.isChecked();
        loadedBypassPlayer = playerSwitch.isChecked();
        urlInput.setText(normalized);
        updateStatusPreview();
        return true;
    }

    private void onSaveClicked() {
        if (!trySaveCurrentInputs()) {
            return;
        }
        Toast.makeText(
                this,
                t("تم الحفظ. اضغط «إعادة تشغيل يوتيوب» لتطبيق التغيير على كل الشاشات.",
                        "Saved. Tap Restart YouTube to apply to all screens."),
                Toast.LENGTH_LONG
        ).show();
        refreshLog();
    }

    private void onRestartClicked() {
        if (hasUnsavedChanges()) {
            new AlertDialog.Builder(this)
                    .setTitle(t("تغييرات غير محفوظة", "Unsaved changes"))
                    .setMessage(t(
                            "هل تريد حفظ التغييرات قبل إعادة تشغيل يوتيوب؟",
                            "Save your changes before restarting YouTube?"))
                    .setPositiveButton(t("حفظ وإعادة تشغيل", "Save & Restart"), (d, w) -> {
                        if (trySaveCurrentInputs()) {
                            restartApp();
                        }
                    })
                    .setNegativeButton(t("إعادة تشغيل فقط", "Restart only"), (d, w) -> restartApp())
                    .setNeutralButton(t("إلغاء", "Cancel"), null)
                    .show();
            return;
        }
        restartApp();
    }

    private void onResetClicked() {
        WithheldRelay.resetToPatchDefault(this);
        loadValuesIntoUi();
        String patchDefault = WithheldRelay.getPatchDefaultUrl();
        Toast.makeText(
                this,
                patchDefault.isEmpty()
                        ? t("تمت الإعادة إلى الوضع الافتراضي (معطّل / بدون رابط).",
                            "Reset to patch default (disabled / empty URL).")
                        : t("تمت الإعادة إلى رابط وقت الباتش.",
                            "Reset to the URL baked in at patch time."),
                Toast.LENGTH_SHORT
        ).show();
    }

    private void restartApp() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(launch);
        }
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            Process.killProcess(Process.myPid());
            System.exit(0);
        }, 150);
    }

    private void refreshLog() {
        List<String> entries = WithheldRelay.getRecentLogSnapshot();
        if (entries.isEmpty()) {
            logText.setText(t(
                    "لا توجد طلبات مسجّلة بعد. افتح فيديو أو جرّب التحميل ثم اضغط تحديث.",
                    "No requests recorded yet. Open a video or try downloading, then tap Refresh."));
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(entries.get(i));
        }
        logText.setText(sb.toString());
    }
}
