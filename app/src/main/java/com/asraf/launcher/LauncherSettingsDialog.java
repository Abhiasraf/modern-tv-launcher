package com.asraf.launcher;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.asraf.launcher.airplay.EmbeddedAirPlayService;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * tvOS-inspired 2-pane OLED frosted-glass customization overlay.
 * Left sidebar switches categories instantaneously; right pane renders sleek pill toggles & controls.
 */
public class LauncherSettingsDialog extends Dialog {

    public interface SettingsChangeListener {
        void onLayoutPrefsChanged();
        void onWeatherPrefsChanged(boolean forceLocationRefresh);
        void onDisplayPrefsChanged();
        void onCheckForUpdatesNow();
    }

    private static final Typeface TF_LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private static final Typeface TF_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface TF_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);

    private static final String[][] CATEGORIES = new String[][]{
            {"▦", "Home Cards", "Customize your Watch Now hero cards (2–4)"},
            {"⊞", "More Apps", "Auto-sorted by most used; toggle visibility"},
            {"☀", "Weather", "Location, temperature units, and live effects"},
            {"◐", "Display", "Backdrop, OLED aesthetics, clock & screensaver"},
            {"⌘", "Remote", "Remap remote app buttons & Home hold action"},
            {"◎", "AirPlay & Cast", "Built-in AirPlay 2 receiver & per-TV name"},
            {"↻", "System", "Software updates and factory defaults"},
    };

    private final LauncherPrefs prefs;
    private final Map<String, String> heroLabels;
    private final Map<String, String> utilLabels;
    private final Map<String, String[]> utilCatalogPkgs;
    private final Set<String> heroPkgs;
    private final SettingsChangeListener listener;

    private final List<LinearLayout> navItems = new ArrayList<>();
    private final List<GradientDrawable> navBgs = new ArrayList<>();
    private final List<TextView> navLabels = new ArrayList<>();
    private final List<TextView> navIcons = new ArrayList<>();

    private int activeCategory = 0;
    private TextView paneTitleView;
    private TextView paneSubView;
    private ScrollView contentScroll;
    private LinearLayout contentPane;

    private LinearLayout heroOrderContainer;
    private LinearLayout utilOrderContainer;
    private TextView cityValueView;
    private TextView tvNameValueView;

    public LauncherSettingsDialog(Context context, LauncherPrefs prefs,
                                  Map<String, String> heroLabels,
                                  Map<String, String> utilLabels,
                                  Map<String, String[]> utilCatalogPkgs,
                                  Set<String> heroPkgs,
                                  SettingsChangeListener listener) {
        super(context, android.R.style.Theme_DeviceDefault_NoActionBar);
        this.prefs = prefs;
        this.heroLabels = heroLabels;
        this.utilLabels = utilLabels;
        this.utilCatalogPkgs = utilCatalogPkgs;
        this.heroPkgs = heroPkgs == null ? new HashSet<>() : heroPkgs;
        this.listener = listener;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        // Backdrop scrim (generous floating margins like tvOS)
        FrameLayout scrim = new FrameLayout(getContext());
        scrim.setBackgroundColor(0xCC040508);
        scrim.setPadding(dp(72), dp(42), dp(72), dp(42));

        // Floating 2-pane neutral charcoal-obsidian frosted glass modal
        LinearLayout modal = new LinearLayout(getContext());
        modal.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable modalBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xF21C1E24, 0xF514161B}
        );
        modalBg.setCornerRadius(dp(26));
        modalBg.setStroke(dp(1), 0x26FFFFFF);
        modal.setBackground(modalBg);
        modal.setClipToOutline(true);

        // --- LEFT SIDEBAR RAIL ---
        LinearLayout sidebar = new LinearLayout(getContext());
        sidebar.setOrientation(LinearLayout.VERTICAL);
        sidebar.setPadding(dp(22), dp(28), dp(18), dp(22));
        sidebar.setBackgroundColor(0x500C0D11);

        // Sidebar Header
        LinearLayout brandRow = new LinearLayout(getContext());
        brandRow.setOrientation(LinearLayout.HORIZONTAL);
        brandRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(getContext());
        title.setText("Customize");
        title.setTextColor(0xFFF8FAFC);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 23);
        title.setTypeface(TF_MEDIUM);
        brandRow.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView verBadge = new TextView(getContext());
        verBadge.setText("v" + UpdateManager.getCurrentVersionName(getContext()));
        verBadge.setTextColor(0xAACBD5E1);
        verBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        verBadge.setTypeface(TF_MEDIUM);
        verBadge.setPadding(dp(9), dp(3), dp(9), dp(3));
        GradientDrawable vBg = new GradientDrawable();
        vBg.setCornerRadius(dp(99));
        vBg.setColor(0x1EFFFFFF);
        verBadge.setBackground(vBg);
        brandRow.addView(verBadge);

        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.bottomMargin = dp(22);
        brLp.leftMargin = dp(6);
        brLp.rightMargin = dp(4);
        sidebar.addView(brandRow, brLp);

        // Sidebar Navigation Items
        navItems.clear();
        navBgs.clear();
        navLabels.clear();
        navIcons.clear();
        for (int i = 0; i < CATEGORIES.length; i++) {
            final int idx = i;
            LinearLayout nav = new LinearLayout(getContext());
            nav.setId(View.generateViewId());
            nav.setOrientation(LinearLayout.HORIZONTAL);
            nav.setGravity(Gravity.CENTER_VERTICAL);
            nav.setPadding(dp(14), dp(12), dp(14), dp(12));
            nav.setFocusable(true);
            nav.setClickable(true);

            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(14));
            nav.setBackground(bg);

            TextView icon = new TextView(getContext());
            icon.setText(CATEGORIES[i][0]);
            icon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            icon.setGravity(Gravity.CENTER);
            nav.addView(icon, new LinearLayout.LayoutParams(dp(24), ViewGroup.LayoutParams.WRAP_CONTENT));

            TextView lbl = new TextView(getContext());
            lbl.setText(CATEGORIES[i][1]);
            lbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            lbl.setTypeface(TF_MEDIUM);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lLp.leftMargin = dp(10);
            nav.addView(lbl, lLp);

            nav.setOnClickListener(v -> selectCategory(idx));
            nav.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    selectCategory(idx);
                } else {
                    updateNavStyles();
                }
            });

            navItems.add(nav);
            navBgs.add(bg);
            navLabels.add(lbl);
            navIcons.add(icon);

            LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nLp.bottomMargin = dp(6);
            sidebar.addView(nav, nLp);
        }

        // Lock Up/Down navigation cleanly within the sidebar rail
        for (int i = 0; i < navItems.size(); i++) {
            LinearLayout cur = navItems.get(i);
            cur.setNextFocusUpId(i > 0 ? navItems.get(i - 1).getId() : cur.getId());
            cur.setNextFocusDownId(i < navItems.size() - 1 ? navItems.get(i + 1).getId() : cur.getId());
            cur.setNextFocusLeftId(cur.getId());
        }

        // Sidebar bottom spacer + hint
        sidebar.addView(new View(getContext()), new LinearLayout.LayoutParams(1, 0, 1f));

        TextView hint = new TextView(getContext());
        hint.setText("▲▼ Category  ·  ▶ Edit\nBack to close");
        hint.setTextColor(0x66CBD5E1);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        hint.setLineSpacing(dp(3), 1f);
        hint.setPadding(dp(8), 0, dp(4), 0);
        sidebar.addView(hint);

        modal.addView(sidebar, new LinearLayout.LayoutParams(dp(248), ViewGroup.LayoutParams.MATCH_PARENT));

        // Subtle vertical glass divider
        View divider = new View(getContext());
        divider.setBackgroundColor(0x18FFFFFF);
        modal.addView(divider, new LinearLayout.LayoutParams(dp(1), ViewGroup.LayoutParams.MATCH_PARENT));

        // --- RIGHT CONTENT PANE ---
        LinearLayout rightCol = new LinearLayout(getContext());
        rightCol.setOrientation(LinearLayout.VERTICAL);
        rightCol.setPadding(dp(34), dp(26), dp(34), dp(22));

        paneTitleView = new TextView(getContext());
        paneTitleView.setTextColor(0xFFF8FAFC);
        paneTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
        paneTitleView.setTypeface(TF_MEDIUM);
        rightCol.addView(paneTitleView);

        paneSubView = new TextView(getContext());
        paneSubView.setTextColor(0x88CBD5E1);
        paneSubView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        paneSubView.setTypeface(TF_REGULAR);
        LinearLayout.LayoutParams psLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        psLp.topMargin = dp(2);
        psLp.bottomMargin = dp(18);
        rightCol.addView(paneSubView, psLp);

        contentScroll = new ScrollView(getContext());
        contentScroll.setVerticalScrollBarEnabled(false);
        contentScroll.setVerticalFadingEdgeEnabled(true);
        contentScroll.setFadingEdgeLength(dp(24));

        contentPane = new LinearLayout(getContext());
        contentPane.setOrientation(LinearLayout.VERTICAL);
        contentPane.setPadding(0, dp(2), 0, dp(16));
        contentScroll.addView(contentPane, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        rightCol.addView(contentScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        modal.addView(rightCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        scrim.addView(modal, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(scrim);

        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
        }

        selectCategory(0);
        navItems.get(0).post(() -> navItems.get(0).requestFocus());
    }

    private void selectCategory(int idx) {
        if (idx < 0 || idx >= CATEGORIES.length) return;
        boolean changed = (activeCategory != idx) || contentPane.getChildCount() == 0;
        activeCategory = idx;
        updateNavStyles();
        if (!changed) return;

        paneTitleView.setText(CATEGORIES[idx][1]);
        paneSubView.setText(CATEGORIES[idx][2]);
        contentPane.removeAllViews();
        contentScroll.scrollTo(0, 0);

        switch (idx) {
            case 0:
                heroOrderContainer = new LinearLayout(getContext());
                heroOrderContainer.setOrientation(LinearLayout.VERTICAL);
                contentPane.addView(heroOrderContainer);
                rebuildHeroOrderList(null);
                break;
            case 1:
                utilOrderContainer = new LinearLayout(getContext());
                utilOrderContainer.setOrientation(LinearLayout.VERTICAL);
                contentPane.addView(utilOrderContainer);
                rebuildUtilOrderList(null);
                break;
            case 2:
                buildWeatherPane();
                break;
            case 3:
                buildDisplayPane();
                break;
            case 4:
                buildRemotePane();
                break;
            case 5:
                buildAirPlayPane();
                break;
            case 6:
                buildSystemPane();
                break;
        }
        wireRightPaneFocus();
    }

    /**
     * Ensures crisp, predictable tvOS D-pad navigation:
     * - Pressing Right from the active sidebar tab always lands on the first control in the right pane
     * - Pressing Left from the leftmost control of ANY row always returns to the active sidebar tab
     *   (preventing accidental category switches when navigating back to the sidebar)
     */
    private void wireRightPaneFocus() {
        if (activeCategory < 0 || activeCategory >= navItems.size()) return;
        int activeNavId = navItems.get(activeCategory).getId();

        List<List<View>> rowFocusables = new ArrayList<>();
        collectFocusableRows(contentPane, rowFocusables);

        if (rowFocusables.isEmpty()) return;

        // Right from active sidebar tab -> first focusable control in right pane
        View firstControl = rowFocusables.get(0).get(0);
        ensureViewId(firstControl);
        navItems.get(activeCategory).setNextFocusRightId(firstControl.getId());

        for (int r = 0; r < rowFocusables.size(); r++) {
            List<View> row = rowFocusables.get(r);
            for (int c = 0; c < row.size(); c++) {
                View v = row.get(c);
                ensureViewId(v);
            }
            // Leftmost item -> always back to active sidebar tab
            row.get(0).setNextFocusLeftId(activeNavId);
            // Rightmost item -> stay put
            View lastInRow = row.get(row.size() - 1);
            lastInRow.setNextFocusRightId(lastInRow.getId());
            // Horizontal links within multi-chip rows
            for (int c = 0; c < row.size(); c++) {
                if (c > 0) row.get(c).setNextFocusLeftId(row.get(c - 1).getId());
                if (c < row.size() - 1) row.get(c).setNextFocusRightId(row.get(c + 1).getId());
            }
            // Vertical links between rows (clamped at top and bottom; align from right so missing ◀ on row 0 stays aligned)
            List<View> prevRow = (r > 0) ? rowFocusables.get(r - 1) : null;
            List<View> nextRow = (r < rowFocusables.size() - 1) ? rowFocusables.get(r + 1) : null;
            for (int c = 0; c < row.size(); c++) {
                View v = row.get(c);
                int fromRight = row.size() - 1 - c;
                if (prevRow != null) {
                    int targetIdx = Math.max(0, prevRow.size() - 1 - fromRight);
                    View upTarget = prevRow.get(targetIdx);
                    ensureViewId(upTarget);
                    v.setNextFocusUpId(upTarget.getId());
                } else {
                    v.setNextFocusUpId(v.getId());
                }
                if (nextRow != null) {
                    int targetIdx = Math.max(0, nextRow.size() - 1 - fromRight);
                    View downTarget = nextRow.get(targetIdx);
                    ensureViewId(downTarget);
                    v.setNextFocusDownId(downTarget.getId());
                } else {
                    v.setNextFocusDownId(v.getId());
                }
            }
        }
    }

    private static void ensureViewId(View v) {
        if (v.getId() == View.NO_ID) {
            v.setId(View.generateViewId());
        }
    }

    private static void collectFocusableRows(ViewGroup container, List<List<View>> out) {
        if (container == null) return;
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (child.isFocusable()) {
                List<View> single = new ArrayList<>();
                single.add(child);
                out.add(single);
            } else if (child instanceof LinearLayout && ((LinearLayout) child).getOrientation() == LinearLayout.HORIZONTAL) {
                LinearLayout row = (LinearLayout) child;
                List<View> rowChips = new ArrayList<>();
                for (int j = 0; j < row.getChildCount(); j++) {
                    View grand = row.getChildAt(j);
                    if (grand.getVisibility() == View.VISIBLE && grand.isFocusable()) {
                        rowChips.add(grand);
                    }
                }
                if (!rowChips.isEmpty()) {
                    out.add(rowChips);
                }
            } else if (child instanceof ViewGroup) {
                collectFocusableRows((ViewGroup) child, out);
            }
        }
    }

    private void updateNavStyles() {
        for (int i = 0; i < navItems.size(); i++) {
            boolean active = (i == activeCategory);
            boolean focused = navItems.get(i).hasFocus();
            GradientDrawable bg = navBgs.get(i);
            TextView lbl = navLabels.get(i);
            TextView icon = navIcons.get(i);

            if (focused) {
                bg.setColor(0x34FFFFFF);
                bg.setStroke(dp(1), 0xB3FFFFFF);
                lbl.setTextColor(0xFFFFFFFF);
                icon.setTextColor(0xFFFFFFFF);
            } else if (active) {
                bg.setColor(0x1CFFFFFF);
                bg.setStroke(dp(1), 0x26FFFFFF);
                lbl.setTextColor(0xFFF8FAFC);
                icon.setTextColor(0xFFE2E8F0);
            } else {
                bg.setColor(0x00000000);
                bg.setStroke(0, 0);
                lbl.setTextColor(0x88CBD5E1);
                icon.setTextColor(0x66CBD5E1);
            }
        }
    }

    // --- CATEGORY PANES ---

    private void buildWeatherPane() {
        contentPane.addView(buildToggleRow("Show Weather", "Display temperature & forecast pill in top bar",
                prefs.isShowWeather(), checked -> {
                    prefs.setShowWeather(checked);
                    listener.onWeatherPrefsChanged(false);
                }));
        contentPane.addView(buildToggleRow("Live Weather Atmosphere", "Golden-hour sun glow, rain, snow, clouds & starry nights",
                prefs.isWeatherEffectsEnabled(), checked -> {
                    prefs.setWeatherEffectsEnabled(checked);
                    listener.onWeatherPrefsChanged(false);
                }));
        contentPane.addView(buildChoiceRow("Temperature Unit", "Switch between Fahrenheit and Celsius",
                prefs.isUseFahrenheit() ? "°F" : "°C", valueView -> {
                    boolean next = !prefs.isUseFahrenheit();
                    prefs.setUseFahrenheit(next);
                    valueView.setText(next ? "°F" : "°C");
                    listener.onWeatherPrefsChanged(false);
                }));
        contentPane.addView(buildCityRow());
    }

    private void buildDisplayPane() {
        contentPane.addView(buildChoiceRow("Backdrop", "Obsidian (lightest) or the animated Sylva 3D forest",
                backdropLabel(prefs.getBackdropStyle()), valueView -> {
                    int next = prefs.getBackdropStyle() == LauncherPrefs.BACKDROP_SYLVA
                            ? LauncherPrefs.BACKDROP_OBSIDIAN : LauncherPrefs.BACKDROP_SYLVA;
                    prefs.setBackdropStyle(next);
                    valueView.setText(backdropLabel(next));
                    listener.onDisplayPrefsChanged();
                }));
        contentPane.addView(buildToggleRow("Ambient Focus Glow", "Subtle color aura behind focused card (off = pure OLED black)",
                prefs.isAmbientGlowEnabled(), checked -> {
                    prefs.setAmbientGlowEnabled(checked);
                    listener.onDisplayPrefsChanged();
                }));
        contentPane.addView(buildToggleRow("Night Auto-Dim (10 PM – 6 AM)", "Softens screen brightness late at night for dark-room viewing",
                prefs.isNightDimEnabled(), checked -> {
                    prefs.setNightDimEnabled(checked);
                    listener.onDisplayPrefsChanged();
                }));
        contentPane.addView(buildChoiceRow("Clock Format", "Follow system setting, 12-hour, or 24-hour",
                clockModeLabel(prefs.getClockMode()), valueView -> {
                    int next = (prefs.getClockMode() + 1) % 3;
                    prefs.setClockMode(next);
                    valueView.setText(clockModeLabel(next));
                    listener.onDisplayPrefsChanged();
                }));
        contentPane.addView(buildToggleRow("Show VPN Status Pill", "Live VPN status indicator in the top bar",
                prefs.isShowVpnPill(), checked -> {
                    prefs.setShowVpnPill(checked);
                    listener.onDisplayPrefsChanged();
                }));
        contentPane.addView(buildToggleRow("Show AirPlay Pill", "Quick AirPlay status & toggle pill in the top bar",
                prefs.isShowAirPlayPill(), checked -> {
                    prefs.setShowAirPlayPill(checked);
                    listener.onDisplayPrefsChanged();
                }));
        contentPane.addView(buildChoiceRow("Auto-Start Ambient After", "Start screensaver after inactivity on Home",
                idleMinutesLabel(prefs.getIdleScreensaverMinutes()), valueView -> {
                    int next = nextIdleMinutes(prefs.getIdleScreensaverMinutes());
                    prefs.setIdleScreensaverMinutes(next);
                    valueView.setText(idleMinutesLabel(next));
                    listener.onDisplayPrefsChanged();
                }));
        contentPane.addView(buildChoiceRow("Screensaver Play Duration", "How long screensaver runs before TV sleeps",
                durationMinutesLabel(prefs.getScreensaverDurationMinutes()), valueView -> {
                    int next = nextDurationMinutes(prefs.getScreensaverDurationMinutes());
                    prefs.setScreensaverDurationMinutes(next);
                    valueView.setText(durationMinutesLabel(next));
                }));
    }

    private void buildRemotePane() {
        for (int i = 0; i < LauncherPrefs.REMOTE_BUTTON_KEYS.length; i++) {
            final int key = LauncherPrefs.REMOTE_BUTTON_KEYS[i];
            final String name = LauncherPrefs.REMOTE_BUTTON_NAMES[i];
            contentPane.addView(buildChoiceRow(name, "What this remote button opens (if your remote has it)",
                    remoteButtonLabel(prefs.getRemoteButtonTarget(key)),
                    valueView -> showRemoteButtonPicker(key, name, valueView)));
        }
        contentPane.addView(buildChoiceRow("Hold Home Button", "Action when holding the remote Home button",
                holdHomeLabel(prefs.getHoldHomeMode()), valueView -> {
                    int next = (prefs.getHoldHomeMode() + 1) % 3;
                    prefs.setHoldHomeMode(next);
                    valueView.setText(holdHomeLabel(next));
                }));
    }

    private void buildAirPlayPane() {
        contentPane.addView(buildTvNameRow());
        contentPane.addView(buildToggleRow("Built-in AirPlay Receiver", "Always-hidden AirPlay 2 receiver (auto-returns to Home on stop)",
                prefs.isAirPlayEnabled(), checked -> {
                    prefs.setAirPlayEnabled(checked);
                    if (checked) {
                        EmbeddedAirPlayService.ensureRunning(getContext());
                    } else {
                        EmbeddedAirPlayService.stop(getContext());
                    }
                    listener.onDisplayPrefsChanged();
                }));
        contentPane.addView(buildChoiceRow("Google Cast (Built-in)", "Managed by Chromecast / Android TV OS in the background",
                "System", v -> {
                    try {
                        getContext().startActivity(new Intent(Settings.ACTION_CAST_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (Exception ignored) {
                        try {
                            getContext().startActivity(new Intent(Settings.ACTION_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        } catch (Exception ignored2) {}
                    }
                }));
    }

    private void buildSystemPane() {
        contentPane.addView(buildToggleRow("Auto-Check for Updates", "Periodically check GitHub Releases for new launcher versions",
                prefs.isAutoUpdateEnabled(), checked -> prefs.setAutoUpdateEnabled(checked)));
        String ver = UpdateManager.getCurrentVersionName(getContext());
        contentPane.addView(buildChoiceRow("Check for Updates Now", "Current version: v" + ver + "  ·  GitHub Releases",
                "Check", v -> {
                    dismiss();
                    listener.onCheckForUpdatesNow();
                }, 0xFF34D399));
        contentPane.addView(buildActionRow("Reset All Settings to Defaults", "Restore original order, weather & display options (keeps TV name)",
                "Reset", () -> {
                    prefs.resetDefaults();
                    listener.onLayoutPrefsChanged();
                    listener.onDisplayPrefsChanged();
                    listener.onWeatherPrefsChanged(true);
                    dismiss();
                }));
    }

    // --- HERO CARDS & MORE APPS LISTS ---

    private void rebuildHeroOrderList(String focusId) {
        if (heroOrderContainer == null) return;
        heroOrderContainer.removeAllViews();
        List<String> order = prefs.getHeroOrder();
        for (int i = 0; i < order.size(); i++) {
            final int idx = i;
            final String id = order.get(i);
            String label = resolveHeroDisplayName(id);

            LinearLayout row = buildRowContainer();

            View appIcon = buildAppIconBadge(id);
            if (appIcon != null) {
                LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(28), dp(28));
                iLp.rightMargin = dp(12);
                row.addView(appIcon, iLp);
            }

            TextView name = new TextView(getContext());
            name.setText(label);
            name.setTextColor(0xFFF8FAFC);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            name.setTypeface(TF_MEDIUM);
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            View changeBtn = buildSmallChip("Change", true, () -> showHeroAppPicker(idx));
            row.addView(changeBtn);

            View editTextBtn = buildSmallChip("Label", true, () -> promptEditHeroText(id, label));
            row.addView(editTextBtn, chipMarginLp());

            View leftBtn = buildSmallChip("◀", i > 0, () -> {
                if (idx > 0) {
                    Collections.swap(order, idx, idx - 1);
                    prefs.setHeroOrder(order);
                    listener.onLayoutPrefsChanged();
                    rebuildHeroOrderList(id);
                }
            });
            row.addView(leftBtn, chipMarginLp());

            View rightBtn = buildSmallChip("▶", i < order.size() - 1, () -> {
                if (idx < order.size() - 1) {
                    Collections.swap(order, idx, idx + 1);
                    prefs.setHeroOrder(order);
                    listener.onLayoutPrefsChanged();
                    rebuildHeroOrderList(id);
                }
            });
            row.addView(rightBtn, chipMarginLp());

            boolean canRemove = order.size() > LauncherPrefs.MIN_HERO_COUNT;
            View removeBtn = buildSmallChip("Remove", canRemove, () -> {
                if (order.size() > LauncherPrefs.MIN_HERO_COUNT) {
                    order.remove(idx);
                    prefs.setHeroOrder(order);
                    listener.onLayoutPrefsChanged();
                    rebuildHeroOrderList(order.get(Math.min(idx, order.size() - 1)));
                }
            });
            row.addView(removeBtn, chipMarginLp());

            heroOrderContainer.addView(row, rowMarginLp());

            if (id.equals(focusId)) {
                changeBtn.post(changeBtn::requestFocus);
            }
        }

        if (order.size() < LauncherPrefs.MAX_HERO_COUNT) {
            View addRow = buildChoiceRow(
                    "Add Hero Card",
                    "Add another app to Watch Now (" + order.size() + " of " + LauncherPrefs.MAX_HERO_COUNT + ")",
                    "+ Add",
                    v -> showHeroAppPicker(-1),
                    0xFF34D399);
            heroOrderContainer.addView(addRow);
        }
        wireRightPaneFocus();
    }

    private void rebuildUtilOrderList(String focusId) {
        if (utilOrderContainer == null) return;
        utilOrderContainer.removeAllViews();
        // Detected automatically: installed TV apps, most launched first. Only visibility is manual.
        List<MoreAppsResolver.Entry> entries = MoreAppsResolver.resolve(
                getContext(), prefs, utilCatalogPkgs, heroPkgs, true);
        int shown = 0;
        for (MoreAppsResolver.Entry e : entries) {
            final String id = e.id;
            final boolean hidden = e.hidden;
            String label = utilLabels.containsKey(id) ? utilLabels.get(id) : e.label;
            boolean inRow = !hidden && shown < MoreAppsResolver.MAX_VISIBLE;
            if (inRow) shown++;

            LinearLayout row = buildRowContainer();

            View appIcon = buildAppIconBadge(id);
            if (appIcon != null) {
                LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(dp(26), dp(26));
                iLp.rightMargin = dp(12);
                row.addView(appIcon, iLp);
            }

            TextView name = new TextView(getContext());
            String uses = e.launches == 1 ? "1 launch" : e.launches + " launches";
            name.setText((inRow ? shown + ".  " : "") + label + "   ·  " + uses
                    + (!hidden && !inRow ? "  ·  in All Apps" : ""));
            name.setTextColor(inRow ? 0xFFF8FAFC : 0x66CBD5E1);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            name.setTypeface(TF_MEDIUM);
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            View actionBtn = buildSmallChip(hidden ? "Hidden" : "Shown", true, () -> {
                prefs.setUtilHidden(id, !hidden);
                listener.onLayoutPrefsChanged();
                rebuildUtilOrderList(id);
            });
            row.addView(actionBtn, chipMarginLp());

            utilOrderContainer.addView(row, rowMarginLp());

            if (id.equals(focusId)) {
                actionBtn.post(actionBtn::requestFocus);
            }
        }

        View addUtilRow = buildChoiceRow(
                "Add App to More Apps",
                "For apps without a TV icon (TV apps are added automatically)",
                "+ Add",
                v -> showUtilAppPicker(),
                0xFF34D399);
        utilOrderContainer.addView(addUtilRow);
        wireRightPaneFocus();
    }

    // --- DIALOGS & PICKERS (DARK THEME) ---

    private AlertDialog.Builder darkAlertBuilder() {
        return new AlertDialog.Builder(getContext(), AlertDialog.THEME_DEVICE_DEFAULT_DARK);
    }

    private void promptEditHeroText(String id, String titleName) {
        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(12), dp(24), dp(4));

        EditText badgeInput = new EditText(getContext());
        badgeInput.setHint("Badge (e.g. CAMERAS, STREAMING)");
        badgeInput.setText(prefs.getCustomHeroBadge(id));
        box.addView(badgeInput);

        EditText subInput = new EditText(getContext());
        subInput.setHint("Subtitle (e.g. Live security feeds)");
        subInput.setText(prefs.getCustomHeroSubtitle(id));
        box.addView(subInput);

        darkAlertBuilder()
                .setTitle("Customize " + titleName)
                .setMessage("Leave blank to use default badge/subtitle.")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    prefs.setCustomHeroBadge(id, badgeInput.getText().toString());
                    prefs.setCustomHeroSubtitle(id, subInput.getText().toString());
                    listener.onLayoutPrefsChanged();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private String resolveHeroDisplayName(String id) {
        if (heroLabels.containsKey(id)) return heroLabels.get(id);
        try {
            PackageManager pm = getContext().getPackageManager();
            CharSequence cs = pm.getApplicationLabel(pm.getApplicationInfo(id, 0));
            if (cs != null && cs.length() > 0) return cs.toString();
        } catch (Exception ignored) {}
        return id;
    }

    private String resolveUtilDisplayName(String id) {
        if (utilLabels.containsKey(id)) return utilLabels.get(id);
        try {
            PackageManager pm = getContext().getPackageManager();
            CharSequence cs = pm.getApplicationLabel(pm.getApplicationInfo(id, 0));
            if (cs != null && cs.length() > 0) return cs.toString();
        } catch (Exception ignored) {}
        return id;
    }

    private void showHeroAppPicker(int slotIndex) {
        PackageManager pm = getContext().getPackageManager();
        String selfPkg = getContext().getPackageName();

        List<String> optionIds = new ArrayList<>();
        List<String> optionLabels = new ArrayList<>();

        for (String builtInId : LauncherPrefs.DEFAULT_HERO_IDS) {
            optionIds.add(builtInId);
            String title = heroLabels.containsKey(builtInId) ? heroLabels.get(builtInId) : builtInId;
            optionLabels.add(title + "  (Preset)");
        }

        Map<String, String> installed = new LinkedHashMap<>();
        collectLaunchableApps(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, selfPkg, installed);
        collectLaunchableApps(pm, Intent.CATEGORY_LAUNCHER, selfPkg, installed);

        List<Map.Entry<String, String>> sorted = new ArrayList<>(installed.entrySet());
        Collections.sort(sorted, Comparator.comparing(e -> e.getValue().toLowerCase()));
        for (Map.Entry<String, String> e : sorted) {
            optionIds.add(e.getKey());
            optionLabels.add(e.getValue());
        }

        CharSequence[] items = optionLabels.toArray(new CharSequence[0]);
        String dialogTitle = (slotIndex < 0)
                ? "Add Watch Now Hero App"
                : "Choose Hero Slot " + (slotIndex + 1);
        darkAlertBuilder()
                .setTitle(dialogTitle)
                .setItems(items, (dialog, which) -> {
                    String picked = optionIds.get(which);
                    List<String> order = prefs.getHeroOrder();
                    int existingIdx = order.indexOf(picked);
                    if (slotIndex < 0) {
                        if (existingIdx < 0 && order.size() < LauncherPrefs.MAX_HERO_COUNT) {
                            order.add(picked);
                        }
                    } else if (existingIdx >= 0 && existingIdx != slotIndex) {
                        Collections.swap(order, existingIdx, slotIndex);
                    } else if (slotIndex < order.size()) {
                        order.set(slotIndex, picked);
                    }
                    prefs.setHeroOrder(order);
                    listener.onLayoutPrefsChanged();
                    rebuildHeroOrderList(picked);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showUtilAppPicker() {
        PackageManager pm = getContext().getPackageManager();
        String selfPkg = getContext().getPackageName();
        Map<String, String> installed = new LinkedHashMap<>();
        collectLaunchableApps(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, selfPkg, installed);
        collectLaunchableApps(pm, Intent.CATEGORY_LAUNCHER, selfPkg, installed);

        List<Map.Entry<String, String>> sorted = new ArrayList<>(installed.entrySet());
        Collections.sort(sorted, Comparator.comparing(e -> e.getValue().toLowerCase()));

        List<String> pkgs = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (Map.Entry<String, String> e : sorted) {
            pkgs.add(e.getKey());
            labels.add(e.getValue());
        }

        darkAlertBuilder()
                .setTitle("Add App to More Apps")
                .setItems(labels.toArray(new CharSequence[0]), (dialog, which) -> {
                    String pkg = pkgs.get(which);
                    List<String> order = prefs.getUtilOrder();
                    if (!order.contains(pkg)) {
                        order.add(pkg);
                        prefs.setUtilOrder(order);
                    }
                    prefs.setUtilHidden(pkg, false);
                    listener.onLayoutPrefsChanged();
                    rebuildUtilOrderList(pkg);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showRemoteButtonPicker(int keyCode, String buttonName, TextView valueView) {
        PackageManager pm = getContext().getPackageManager();
        Map<String, String> installed = new LinkedHashMap<>();
        collectLaunchableApps(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, getContext().getPackageName(), installed);
        collectLaunchableApps(pm, Intent.CATEGORY_LAUNCHER, getContext().getPackageName(), installed);
        List<Map.Entry<String, String>> sorted = new ArrayList<>(installed.entrySet());
        Collections.sort(sorted, Comparator.comparing(e -> e.getValue().toLowerCase()));

        List<String> pkgs = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        pkgs.add("");
        labels.add("TV default (don't remap)");
        if (HomeButtonService.remoteTargetIntent(getContext(), LauncherPrefs.ANDROID_TV_SETTINGS) != null) {
            pkgs.add(LauncherPrefs.ANDROID_TV_SETTINGS);
            labels.add(remoteButtonLabel(LauncherPrefs.ANDROID_TV_SETTINGS));
        }
        if (HomeButtonService.remoteTargetIntent(getContext(), LauncherPrefs.ASRAF_TV_LIVE) != null) {
            pkgs.add(LauncherPrefs.ASRAF_TV_LIVE);
            labels.add(remoteButtonLabel(LauncherPrefs.ASRAF_TV_LIVE));
        }
        for (Map.Entry<String, String> e : sorted) {
            pkgs.add(e.getKey());
            labels.add(e.getValue());
        }
        int checked = Math.max(0, pkgs.indexOf(prefs.getRemoteButtonTarget(keyCode)));

        darkAlertBuilder()
                .setTitle(buttonName)
                .setSingleChoiceItems(labels.toArray(new CharSequence[0]), checked, (dialog, which) -> {
                    prefs.setRemoteButtonTarget(keyCode, pkgs.get(which));
                    valueView.setText(remoteButtonLabel(pkgs.get(which)));
                    dialog.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private String remoteButtonLabel(String pkg) {
        if (pkg == null || pkg.isEmpty()) return "TV default";
        if (LauncherPrefs.ANDROID_TV_SETTINGS.equals(pkg)) {
            return "Android TV Settings";
        }
        if (LauncherPrefs.ASRAF_TV_LIVE.equals(pkg)) {
            return HomeButtonService.remoteTargetIntent(getContext(), pkg) != null
                    ? "Asraf TV · Live TV" : "Not installed";
        }
        PackageManager pm = getContext().getPackageManager();
        try {
            CharSequence cs = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            return cs != null && cs.length() > 0 ? cs.toString() : pkg;
        } catch (PackageManager.NameNotFoundException e) {
            return "Not installed";
        }
    }

    private static void collectLaunchableApps(PackageManager pm, String category,
                                              String selfPkg, Map<String, String> out) {
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(category);
        List<ResolveInfo> list = pm.queryIntentActivities(intent, 0);
        if (list == null) return;
        for (ResolveInfo ri : list) {
            if (ri.activityInfo == null || ri.activityInfo.packageName == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(selfPkg) || out.containsKey(pkg)) continue;
            CharSequence cs = ri.loadLabel(pm);
            String label = (cs != null && cs.length() > 0) ? cs.toString() : pkg;
            out.put(pkg, label);
        }
    }

    private View buildTvNameRow() {
        LinearLayout row = buildRowContainer();

        LinearLayout textCol = new LinearLayout(getContext());
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(getContext());
        title.setText("TV / AirPlay Name");
        title.setTextColor(0xFFF8FAFC);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(TF_MEDIUM);
        textCol.addView(title);

        tvNameValueView = new TextView(getContext());
        tvNameValueView.setText(prefs.getTvName() + "  ·  Preserved across updates");
        tvNameValueView.setTextColor(0x88CBD5E1);
        tvNameValueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvNameValueView.setTypeface(TF_REGULAR);
        textCol.addView(tvNameValueView);

        row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(buildSmallChip("Rename", true, this::promptTvName));
        row.setLayoutParams(rowMarginLp());
        return row;
    }

    private void promptTvName() {
        EditText input = new EditText(getContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setHint(LauncherPrefs.DEFAULT_TV_NAME);
        input.setText(prefs.getTvName());
        input.setSelection(input.getText().length());

        darkAlertBuilder()
                .setTitle("TV / AirPlay Name")
                .setMessage("Displayed on iPhone/Mac AirPlay (saved per TV across updates):")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) name = LauncherPrefs.DEFAULT_TV_NAME;
                    prefs.setTvName(name);
                    if (tvNameValueView != null) {
                        tvNameValueView.setText(name + "  ·  Preserved across updates");
                    }
                    try {
                        Settings.Global.putString(getContext().getContentResolver(), Settings.Global.DEVICE_NAME, name);
                    } catch (Throwable ignored) {}
                    if (prefs.isAirPlayEnabled()) {
                        EmbeddedAirPlayService.restart(getContext());
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private View buildCityRow() {
        LinearLayout row = buildRowContainer();

        LinearLayout textCol = new LinearLayout(getContext());
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(getContext());
        title.setText("Weather Location");
        title.setTextColor(0xFFF8FAFC);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(TF_MEDIUM);
        textCol.addView(title);

        cityValueView = new TextView(getContext());
        cityValueView.setText(describeCity());
        cityValueView.setTextColor(0x88CBD5E1);
        cityValueView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cityValueView.setTypeface(TF_REGULAR);
        textCol.addView(cityValueView);

        row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(buildSmallChip("Set City", true, this::promptCustomCity));
        row.addView(buildSmallChip("Auto IP", true, () -> {
            prefs.setCustomCity("");
            prefs.clearSavedLocation();
            cityValueView.setText("Auto (refreshing…)");
            listener.onWeatherPrefsChanged(true);
        }), chipMarginLp());

        row.setLayoutParams(rowMarginLp());
        return row;
    }

    private String describeCity() {
        String custom = prefs.getCustomCity();
        String resolved = prefs.getResolvedCity();
        if (!TextUtils.isEmpty(custom)) {
            return "Custom: " + (TextUtils.isEmpty(resolved) ? custom : resolved);
        }
        return TextUtils.isEmpty(resolved) ? "Auto (IP-based)" : "Auto: " + resolved;
    }

    private void promptCustomCity() {
        EditText input = new EditText(getContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setHint("e.g. New York, London, Toronto");
        input.setText(prefs.getCustomCity());
        input.setSelection(input.getText().length());

        darkAlertBuilder()
                .setTitle("Weather City")
                .setMessage("Enter a city name (useful if VPN changes your IP location):")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    String city = input.getText().toString().trim();
                    prefs.setCustomCity(city);
                    if (cityValueView != null) {
                        cityValueView.setText(TextUtils.isEmpty(city) ? "Auto (refreshing…)" : "Custom: " + city);
                    }
                    listener.onWeatherPrefsChanged(true);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // --- SLEEK GLASS CONTROLS ---

    private interface ToggleCallback {
        void onToggle(boolean checked);
    }

    private interface ChoiceCallback {
        void onClick(TextView valueView);
    }

    /**
     * Real iOS/tvOS-style sliding pill toggle switch row.
     */
    private View buildToggleRow(String titleText, String subtitleText, boolean initial, ToggleCallback cb) {
        final boolean[] state = new boolean[]{initial};
        LinearLayout row = buildRowContainer();
        row.setFocusable(true);
        row.setClickable(true);

        final GradientDrawable rowBg = createRowBg(false);
        row.setBackground(rowBg);

        LinearLayout textCol = new LinearLayout(getContext());
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(getContext());
        title.setText(titleText);
        title.setTextColor(0xFFF8FAFC);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(TF_MEDIUM);
        textCol.addView(title);

        TextView sub = new TextView(getContext());
        sub.setText(subtitleText);
        sub.setTextColor(0x88CBD5E1);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sub.setTypeface(TF_REGULAR);
        textCol.addView(sub);

        row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Sliding pill switch (Apple green #34C759)
        final FrameLayout track = new FrameLayout(getContext());
        final GradientDrawable trackBg = new GradientDrawable();
        trackBg.setCornerRadius(dp(99));
        trackBg.setColor(initial ? 0xFF34C759 : 0x33FFFFFF);
        track.setBackground(trackBg);

        final View thumb = new View(getContext());
        GradientDrawable thumbBg = new GradientDrawable();
        thumbBg.setShape(GradientDrawable.OVAL);
        thumbBg.setColor(0xFFFFFFFF);
        thumb.setBackground(thumbBg);

        int trackW = dp(44);
        int trackH = dp(24);
        int thumbD = dp(18);
        int pad = dp(3);
        FrameLayout.LayoutParams thumbLp = new FrameLayout.LayoutParams(thumbD, thumbD, Gravity.CENTER_VERTICAL);
        thumbLp.leftMargin = pad;
        thumb.setTranslationX(initial ? (trackW - thumbD - pad * 2) : 0);
        track.addView(thumb, thumbLp);

        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(trackW, trackH);
        tLp.leftMargin = dp(14);
        row.addView(track, tLp);

        row.setOnFocusChangeListener((v, hasFocus) -> {
            rowBg.setColor(hasFocus ? 0x26FFFFFF : 0x10FFFFFF);
            rowBg.setStroke(dp(hasFocus ? 2 : 1), hasFocus ? 0xCCFFFFFF : 0x1AFFFFFF);
            v.animate().scaleX(hasFocus ? 1.012f : 1.0f).scaleY(hasFocus ? 1.012f : 1.0f).setDuration(100).start();
        });

        row.setOnClickListener(v -> {
            state[0] = !state[0];
            trackBg.setColor(state[0] ? 0xFF34C759 : 0x33FFFFFF);
            thumb.animate()
                    .translationX(state[0] ? (trackW - thumbD - pad * 2) : 0)
                    .setDuration(140)
                    .start();
            cb.onToggle(state[0]);
        });

        row.setLayoutParams(rowMarginLp());
        return row;
    }

    private View buildChoiceRow(String titleText, String subtitleText, String initialVal, ChoiceCallback cb) {
        return buildChoiceRow(titleText, subtitleText, initialVal, cb, 0xFF93C5FD);
    }

    private View buildChoiceRow(String titleText, String subtitleText, String initialVal,
                                ChoiceCallback cb, int valColor) {
        LinearLayout row = buildRowContainer();
        row.setFocusable(true);
        row.setClickable(true);

        final GradientDrawable bg = createRowBg(false);
        row.setBackground(bg);

        LinearLayout textCol = new LinearLayout(getContext());
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(getContext());
        title.setText(titleText);
        title.setTextColor(0xFFF8FAFC);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(TF_MEDIUM);
        textCol.addView(title);

        TextView sub = new TextView(getContext());
        sub.setText(subtitleText);
        sub.setTextColor(0x88CBD5E1);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        sub.setTypeface(TF_REGULAR);
        textCol.addView(sub);

        row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView val = new TextView(getContext());
        val.setText(initialVal);
        val.setTextColor(valColor);
        val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        val.setTypeface(TF_MEDIUM);
        val.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable valBg = new GradientDrawable();
        valBg.setCornerRadius(dp(99));
        valBg.setColor(0x16FFFFFF);
        val.setBackground(valBg);
        row.addView(val);

        row.setOnFocusChangeListener((v, hasFocus) -> {
            bg.setColor(hasFocus ? 0x26FFFFFF : 0x10FFFFFF);
            bg.setStroke(dp(hasFocus ? 2 : 1), hasFocus ? 0xCCFFFFFF : 0x1AFFFFFF);
            v.animate().scaleX(hasFocus ? 1.012f : 1.0f).scaleY(hasFocus ? 1.012f : 1.0f).setDuration(100).start();
        });
        row.setOnClickListener(v -> cb.onClick(val));
        row.setLayoutParams(rowMarginLp());
        return row;
    }

    private View buildActionRow(String titleText, String subtitleText, String actionLabel, Runnable action) {
        return buildChoiceRow(titleText, subtitleText, actionLabel, v -> action.run(), 0xFFF87171);
    }

    private View buildSmallChip(String text, boolean enabled, Runnable onClick) {
        TextView chip = new TextView(getContext());
        chip.setText(text);
        chip.setTextColor(enabled ? 0xFFE2E8F0 : 0x40CBD5E1);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        chip.setTypeface(TF_MEDIUM);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(13), 0, dp(13), 0);
        chip.setFocusable(enabled);
        chip.setClickable(enabled);
        chip.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32)));

        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(99));
        bg.setColor(enabled ? 0x18FFFFFF : 0x08FFFFFF);
        bg.setStroke(dp(1), enabled ? 0x24FFFFFF : 0x0EFFFFFF);
        chip.setBackground(bg);

        if (enabled) {
            chip.setOnFocusChangeListener((v, hasFocus) -> {
                bg.setColor(hasFocus ? 0x3CFFFFFF : 0x18FFFFFF);
                bg.setStroke(dp(hasFocus ? 2 : 1), hasFocus ? 0xE6FFFFFF : 0x24FFFFFF);
                chip.setTextColor(hasFocus ? 0xFFFFFFFF : 0xFFE2E8F0);
            });
            chip.setOnClickListener(v -> onClick.run());
        }
        return chip;
    }

    private View buildAppIconBadge(String id) {
        String pkg = findInstalledPackageForId(id);
        if (pkg == null) return null;
        try {
            Drawable icon = getContext().getPackageManager().getApplicationIcon(pkg);
            ImageView iv = new ImageView(getContext());
            iv.setImageDrawable(icon);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(7));
            bg.setColor(0x22FFFFFF);
            iv.setBackground(bg);
            iv.setClipToOutline(true);
            return iv;
        } catch (Exception ignored) {
            return null;
        }
    }

    private boolean isAppInstalledForId(String id) {
        return findInstalledPackageForId(id) != null;
    }

    private String findInstalledPackageForId(String id) {
        String[] candidates = resolveCandidatePackagesForId(id);
        if (candidates == null) return null;
        PackageManager pm = getContext().getPackageManager();
        for (String pkg : candidates) {
            try {
                pm.getPackageInfo(pkg, 0);
                return pkg;
            } catch (Exception ignored) {}
        }
        return null;
    }

    private static String[] resolveCandidatePackagesForId(String id) {
        if (id == null) return null;
        if (id.contains(".")) return new String[]{id};
        switch (id) {
            case "smarttube": return new String[]{"org.smarttube.stable", "org.smarttube.beta"};
            case "farzietv": return new String[]{"com.farzie.tv"};
            case "brodystv": return new String[]{"tv.brodys.free"};
            case "primevideo": return new String[]{"com.amazon.amazonvideo.livingroom"};
            case "asraftv": return new String[]{"com.asraf.tv"};
            case "yodesi": return new String[]{"com.ome.yodesi"};
            case "tapovision": return new String[]{"com.tapovision.tv"};
            case "spotify": return new String[]{"com.spotify.tv.android"};
            case "netflix": return new String[]{"com.netflix.ninja"};
            case "youtube": return new String[]{"com.google.android.youtube.tv"};
            case "einthusan": return new String[]{"com.app.einthusan"};
            case "aksports": return new String[]{"app.aksports.live"};
            case "adguardvpn": return new String[]{"com.adguard.vpn"};
            case "surfshark": return new String[]{"com.surfshark.vpnclient.android"};
            case "mxplayer": return new String[]{"com.mxtech.videoplayer.pro", "com.mxtech.videoplayer.ad"};
            case "playstore": return new String[]{"com.android.vending"};
            default: return null;
        }
    }

    private LinearLayout.LayoutParams chipMarginLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        lp.leftMargin = dp(8);
        return lp;
    }

    private LinearLayout buildRowContainer() {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(13), dp(18), dp(13));
        row.setBackground(createRowBg(false));
        return row;
    }

    private GradientDrawable createRowBg(boolean focused) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(focused ? 0x26FFFFFF : 0x10FFFFFF);
        bg.setStroke(dp(focused ? 2 : 1), focused ? 0xCCFFFFFF : 0x1AFFFFFF);
        return bg;
    }

    private LinearLayout.LayoutParams rowMarginLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(9);
        return lp;
    }

    private static String backdropLabel(int style) {
        switch (style) {
            case LauncherPrefs.BACKDROP_SYLVA: return "Sylva 3D";
            default: return "Obsidian";
        }
    }

    private static String clockModeLabel(int mode) {
        switch (mode) {
            case LauncherPrefs.CLOCK_12H: return "12-Hour";
            case LauncherPrefs.CLOCK_24H: return "24-Hour";
            default: return "Auto";
        }
    }

    private static String holdHomeLabel(int mode) {
        switch (mode) {
            case LauncherPrefs.HOLD_HOME_LAUNCHER_SETTINGS: return "Launcher Settings";
            case LauncherPrefs.HOLD_HOME_OFF: return "Off";
            default: return "Android Settings";
        }
    }

    private static int nextIdleMinutes(int cur) {
        if (cur == 5) return 10;
        if (cur == 10) return 15;
        if (cur == 15) return 0;
        return 5;
    }

    private static String idleMinutesLabel(int mins) {
        return mins <= 0 ? "Off" : (mins + " min");
    }

    private static int nextDurationMinutes(int cur) {
        if (cur == 15) return 30;
        if (cur == 30) return 60;
        if (cur == 60) return 120;
        if (cur == 120) return 240;
        if (cur == 240) return 0;
        return 15;
    }

    private static String durationMinutesLabel(int mins) {
        if (mins <= 0) return "Always On";
        if (mins < 60) return mins + " min";
        int hrs = mins / 60;
        return hrs == 1 ? "1 hour" : (hrs + " hours");
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getContext().getResources().getDisplayMetrics()));
    }
}
