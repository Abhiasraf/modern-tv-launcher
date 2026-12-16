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
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.asraf.launcher.airplay.EmbeddedAirPlayService;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * D-pad friendly OLED settings overlay for rearranging/changing hero cards, apps, weather, updates, and display preferences.
 */
public class LauncherSettingsDialog extends Dialog {

    public interface SettingsChangeListener {
        void onLayoutPrefsChanged();
        void onWeatherPrefsChanged(boolean forceLocationRefresh);
        void onDisplayPrefsChanged();
        void onCheckForUpdatesNow();
    }

    private static final Typeface TF_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface TF_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);

    private final LauncherPrefs prefs;
    private final Map<String, String> heroLabels;
    private final Map<String, String> utilLabels;
    private final SettingsChangeListener listener;

    private LinearLayout heroOrderContainer;
    private LinearLayout utilOrderContainer;
    private TextView cityValueView;
    private TextView tvNameValueView;

    public LauncherSettingsDialog(Context context, LauncherPrefs prefs,
                                  Map<String, String> heroLabels,
                                  Map<String, String> utilLabels,
                                  SettingsChangeListener listener) {
        super(context, android.R.style.Theme_DeviceDefault_NoActionBar);
        this.prefs = prefs;
        this.heroLabels = heroLabels;
        this.utilLabels = utilLabels;
        this.listener = listener;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xEE06070B);
        root.setPadding(dp(56), dp(32), dp(56), dp(28));

        // Header
        LinearLayout header = new LinearLayout(getContext());
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(getContext());
        title.setText("LAUNCHER SETTINGS");
        title.setTextColor(0xFFF8FAFC);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setLetterSpacing(0.14f);
        title.setTypeface(TF_MEDIUM);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView hint = new TextView(getContext());
        hint.setText("Changes apply immediately  ·  Back to close");
        hint.setTextColor(0x88CBD5E1);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setTypeface(TF_REGULAR);
        header.addView(hint);

        LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headerLp.bottomMargin = dp(20);
        root.addView(header, headerLp);

        ScrollView scroll = new ScrollView(getContext());
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout body = new LinearLayout(getContext());
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, dp(4), 0, dp(24));

        // --- Section 1: Rearrange & Change Watch Now Hero Cards (2–4) ---
        body.addView(buildSectionTitle("WATCH NOW HERO CARDS (2–4)"));
        heroOrderContainer = new LinearLayout(getContext());
        heroOrderContainer.setOrientation(LinearLayout.VERTICAL);
        body.addView(heroOrderContainer);
        rebuildHeroOrderList(null);

        // --- Section 2: Rearrange & Toggle More Apps ---
        body.addView(buildSectionTitle("MORE APPS ORDER & VISIBILITY"));
        utilOrderContainer = new LinearLayout(getContext());
        utilOrderContainer.setOrientation(LinearLayout.VERTICAL);
        body.addView(utilOrderContainer);
        rebuildUtilOrderList(null);

        // --- Section 3: Weather ---
        body.addView(buildSectionTitle("WEATHER"));
        body.addView(buildToggleRow("Show Weather", "Display current temperature & condition in top bar",
                prefs.isShowWeather(), checked -> {
                    prefs.setShowWeather(checked);
                    listener.onWeatherPrefsChanged(false);
                }));
        body.addView(buildToggleRow("Ambient Weather Hints", "Subtle rain, snow, clouds, sun & wind effects",
                prefs.isWeatherEffectsEnabled(), checked -> {
                    prefs.setWeatherEffectsEnabled(checked);
                    listener.onWeatherPrefsChanged(false);
                }));
        body.addView(buildChoiceRow("Temperature Unit", "Switch between Fahrenheit and Celsius",
                prefs.isUseFahrenheit() ? "°F" : "°C", valueView -> {
                    boolean next = !prefs.isUseFahrenheit();
                    prefs.setUseFahrenheit(next);
                    valueView.setText(next ? "°F" : "°C");
                    listener.onWeatherPrefsChanged(false);
                }));
        body.addView(buildCityRow());

        // --- Section 4: Display & Interface ---
        body.addView(buildSectionTitle("DISPLAY & INTERFACE"));
        body.addView(buildToggleRow("Ambient Focus Glow", "Color aura behind the focused card (off = pure OLED black)",
                prefs.isAmbientGlowEnabled(), checked -> {
                    prefs.setAmbientGlowEnabled(checked);
                    listener.onDisplayPrefsChanged();
                }));
        body.addView(buildToggleRow("Night Auto-Dim (10 PM – 6 AM)", "Softens screen brightness late at night for dark-room OLED viewing",
                prefs.isNightDimEnabled(), checked -> {
                    prefs.setNightDimEnabled(checked);
                    listener.onDisplayPrefsChanged();
                }));
        body.addView(buildChoiceRow("Clock Format", "Follow system setting, 12-hour, or 24-hour",
                clockModeLabel(prefs.getClockMode()), valueView -> {
                    int next = (prefs.getClockMode() + 1) % 3;
                    prefs.setClockMode(next);
                    valueView.setText(clockModeLabel(next));
                    listener.onDisplayPrefsChanged();
                }));
        body.addView(buildToggleRow("Show VPN Status Pill", "Live Surfshark VPN indicator in top bar",
                prefs.isShowVpnPill(), checked -> {
                    prefs.setShowVpnPill(checked);
                    listener.onDisplayPrefsChanged();
                }));
        body.addView(buildToggleRow("Hide Uninstalled Apps", "Hide missing More Apps pills instead of dimming them",
                prefs.isHideUninstalled(), checked -> {
                    prefs.setHideUninstalled(checked);
                    listener.onLayoutPrefsChanged();
                }));
        body.addView(buildChoiceRow("Hold Home Button", "Action when tapping & holding the remote Home button",
                holdHomeLabel(prefs.getHoldHomeMode()), valueView -> {
                    int next = (prefs.getHoldHomeMode() + 1) % 3;
                    prefs.setHoldHomeMode(next);
                    valueView.setText(holdHomeLabel(next));
                }));

        // --- Section 5: AirPlay & Cast ---
        body.addView(buildSectionTitle("AIRPLAY & CAST"));
        body.addView(buildTvNameRow());
        body.addView(buildToggleRow("Built-in AirPlay Receiver", "Always-hidden AirPlay 2 receiver (auto-returns to Home on disconnect)",
                prefs.isAirPlayEnabled(), checked -> {
                    prefs.setAirPlayEnabled(checked);
                    if (checked) {
                        EmbeddedAirPlayService.ensureRunning(getContext());
                    } else {
                        EmbeddedAirPlayService.stop(getContext());
                    }
                }));
        body.addView(buildChoiceRow("Google Cast (Built-in)", "Managed by Chromecast / Android TV OS in the background",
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

        // --- Section 6: Screensaver & Sleep ---
        body.addView(buildSectionTitle("SCREENSAVER & SLEEP"));
        body.addView(buildChoiceRow("Auto-Start Ambient After", "Start Ambient screensaver after inactivity on Home",
                idleMinutesLabel(prefs.getIdleScreensaverMinutes()), valueView -> {
                    int next = nextIdleMinutes(prefs.getIdleScreensaverMinutes());
                    prefs.setIdleScreensaverMinutes(next);
                    valueView.setText(idleMinutesLabel(next));
                    listener.onDisplayPrefsChanged();
                }));
        body.addView(buildChoiceRow("Screensaver Play Duration", "How long screensaver stays on before TV sleeps",
                durationMinutesLabel(prefs.getScreensaverDurationMinutes()), valueView -> {
                    int next = nextDurationMinutes(prefs.getScreensaverDurationMinutes());
                    prefs.setScreensaverDurationMinutes(next);
                    valueView.setText(durationMinutesLabel(next));
                }));

        // --- Section 6: Updates ---
        body.addView(buildSectionTitle("UPDATES"));
        body.addView(buildToggleRow("Auto-Check for Updates", "Periodically check GitHub Releases for new launcher versions",
                prefs.isAutoUpdateEnabled(), checked -> prefs.setAutoUpdateEnabled(checked)));
        String ver = UpdateManager.getCurrentVersionName(getContext());
        body.addView(buildChoiceRow("Check for Updates Now", "Current version: v" + ver + "  ·  GitHub Releases",
                "Check", v -> {
                    dismiss();
                    listener.onCheckForUpdatesNow();
                }, 0xFF34D399));

        // --- Section 6: Reset ---
        body.addView(buildSectionTitle("RESET"));
        body.addView(buildActionRow("Reset All Settings to Defaults", "Restore original order, weather & display options",
                "Reset", () -> {
                    prefs.resetDefaults();
                    listener.onLayoutPrefsChanged();
                    listener.onDisplayPrefsChanged();
                    listener.onWeatherPrefsChanged(true);
                    dismiss();
                }));

        scroll.addView(body, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);

        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
        }

        // Focus first interactive item
        body.post(() -> {
            View first = heroOrderContainer.getChildCount() > 0 ? heroOrderContainer.getChildAt(0) : null;
            if (first != null) first.requestFocus();
        });
    }

    private void rebuildHeroOrderList(String focusId) {
        heroOrderContainer.removeAllViews();
        List<String> order = prefs.getHeroOrder();
        for (int i = 0; i < order.size(); i++) {
            final int idx = i;
            final String id = order.get(i);
            String label = resolveHeroDisplayName(id);

            LinearLayout row = buildRowContainer();

            TextView name = new TextView(getContext());
            name.setText((i + 1) + ".  " + label);
            name.setTextColor(0xFFF8FAFC);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            name.setTypeface(TF_MEDIUM);
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            View changeBtn = buildSmallChip("Change App", true, () -> showHeroAppPicker(idx));
            row.addView(changeBtn);

            View editTextBtn = buildSmallChip("Label", true, () -> promptEditHeroText(id, label));
            LinearLayout.LayoutParams etLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
            etLp.leftMargin = dp(8);
            row.addView(editTextBtn, etLp);

            View leftBtn = buildSmallChip("◀", i > 0, () -> {
                if (idx > 0) {
                    Collections.swap(order, idx, idx - 1);
                    prefs.setHeroOrder(order);
                    listener.onLayoutPrefsChanged();
                    rebuildHeroOrderList(id);
                }
            });
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
            lLp.leftMargin = dp(8);
            row.addView(leftBtn, lLp);

            View rightBtn = buildSmallChip("▶", i < order.size() - 1, () -> {
                if (idx < order.size() - 1) {
                    Collections.swap(order, idx, idx + 1);
                    prefs.setHeroOrder(order);
                    listener.onLayoutPrefsChanged();
                    rebuildHeroOrderList(id);
                }
            });
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
            rLp.leftMargin = dp(8);
            row.addView(rightBtn, rLp);

            boolean canRemove = order.size() > LauncherPrefs.MIN_HERO_COUNT;
            View removeBtn = buildSmallChip("Remove", canRemove, () -> {
                if (order.size() > LauncherPrefs.MIN_HERO_COUNT) {
                    order.remove(idx);
                    prefs.setHeroOrder(order);
                    listener.onLayoutPrefsChanged();
                    rebuildHeroOrderList(order.get(Math.min(idx, order.size() - 1)));
                }
            });
            LinearLayout.LayoutParams rmLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
            rmLp.leftMargin = dp(8);
            row.addView(removeBtn, rmLp);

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

        new AlertDialog.Builder(getContext())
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
        } catch (Exception ignored) {
        }
        return id;
    }

    private void showHeroAppPicker(int slotIndex) {
        PackageManager pm = getContext().getPackageManager();
        String selfPkg = getContext().getPackageName();

        List<String> optionIds = new ArrayList<>();
        List<String> optionLabels = new ArrayList<>();

        // Built-in styled hero presets first
        for (String builtInId : LauncherPrefs.DEFAULT_HERO_IDS) {
            optionIds.add(builtInId);
            String title = heroLabels.containsKey(builtInId) ? heroLabels.get(builtInId) : builtInId;
            optionLabels.add(title + "  (Preset)");
        }

        // All installed TV / launchable apps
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
        new AlertDialog.Builder(getContext())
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

    private void rebuildUtilOrderList(String focusId) {
        utilOrderContainer.removeAllViews();
        List<String> order = prefs.getUtilOrder();
        for (int i = 0; i < order.size(); i++) {
            final int idx = i;
            final String id = order.get(i);
            boolean isDefault = LauncherPrefs.DEFAULT_UTIL_IDS.contains(id);
            String label = resolveUtilDisplayName(id);
            boolean hidden = prefs.isUtilHidden(id);

            LinearLayout row = buildRowContainer();

            TextView name = new TextView(getContext());
            name.setText((i + 1) + ".  " + label);
            name.setTextColor(hidden ? 0x66CBD5E1 : 0xFFF8FAFC);
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            name.setTypeface(TF_MEDIUM);
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            View leftBtn = buildSmallChip("◀", i > 0, () -> {
                if (idx > 0) {
                    Collections.swap(order, idx, idx - 1);
                    prefs.setUtilOrder(order);
                    listener.onLayoutPrefsChanged();
                    rebuildUtilOrderList(id);
                }
            });
            row.addView(leftBtn);

            View rightBtn = buildSmallChip("▶", i < order.size() - 1, () -> {
                if (idx < order.size() - 1) {
                    Collections.swap(order, idx, idx + 1);
                    prefs.setUtilOrder(order);
                    listener.onLayoutPrefsChanged();
                    rebuildUtilOrderList(id);
                }
            });
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
            rLp.leftMargin = dp(8);
            row.addView(rightBtn, rLp);

            View actionBtn;
            if (isDefault) {
                actionBtn = buildSmallChip(hidden ? "Hidden" : "Shown", true, () -> {
                    prefs.setUtilHidden(id, !hidden);
                    listener.onLayoutPrefsChanged();
                    rebuildUtilOrderList(id);
                });
            } else {
                actionBtn = buildSmallChip("Remove", true, () -> {
                    order.remove(idx);
                    prefs.setUtilOrder(order);
                    listener.onLayoutPrefsChanged();
                    rebuildUtilOrderList(order.isEmpty() ? null : order.get(Math.min(idx, order.size() - 1)));
                });
            }
            LinearLayout.LayoutParams vLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
            vLp.leftMargin = dp(8);
            row.addView(actionBtn, vLp);

            utilOrderContainer.addView(row, rowMarginLp());

            if (id.equals(focusId)) {
                actionBtn.post(actionBtn::requestFocus);
            }
        }

        View addUtilRow = buildChoiceRow(
                "Add App to More Apps",
                "Pin any installed TV app to the bottom More Apps bar",
                "+ Add",
                v -> showUtilAppPicker(),
                0xFF34D399);
        utilOrderContainer.addView(addUtilRow);
    }

    private String resolveUtilDisplayName(String id) {
        if (utilLabels.containsKey(id)) return utilLabels.get(id);
        try {
            PackageManager pm = getContext().getPackageManager();
            CharSequence cs = pm.getApplicationLabel(pm.getApplicationInfo(id, 0));
            if (cs != null && cs.length() > 0) return cs.toString();
        } catch (Exception ignored) {
        }
        return id;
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

        new AlertDialog.Builder(getContext())
                .setTitle("Add App to More Apps")
                .setItems(labels.toArray(new CharSequence[0]), (dialog, which) -> {
                    String pkg = pkgs.get(which);
                    List<String> order = prefs.getUtilOrder();
                    if (!order.contains(pkg)) {
                        order.add(pkg);
                        prefs.setUtilOrder(order);
                        listener.onLayoutPrefsChanged();
                        rebuildUtilOrderList(pkg);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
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

        View renameBtn = buildSmallChip("Rename", true, this::promptTvName);
        row.addView(renameBtn);

        row.setLayoutParams(rowMarginLp());
        return row;
    }

    private void promptTvName() {
        EditText input = new EditText(getContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setHint(LauncherPrefs.DEFAULT_TV_NAME);
        input.setText(prefs.getTvName());
        input.setSelection(input.getText().length());

        new AlertDialog.Builder(getContext())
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

        View setCityBtn = buildSmallChip("Set City", true, this::promptCustomCity);
        row.addView(setCityBtn);

        View autoBtn = buildSmallChip("Auto IP", true, () -> {
            prefs.setCustomCity("");
            prefs.clearSavedLocation();
            cityValueView.setText("Auto (refreshing…)");
            listener.onWeatherPrefsChanged(true);
        });
        LinearLayout.LayoutParams autoLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
        autoLp.leftMargin = dp(8);
        row.addView(autoBtn, autoLp);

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

        new AlertDialog.Builder(getContext())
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

    private interface ToggleCallback {
        void onToggle(boolean checked);
    }

    private interface ChoiceCallback {
        void onClick(TextView valueView);
    }

    private View buildToggleRow(String titleText, String subtitleText, boolean initial, ToggleCallback cb) {
        final boolean[] state = new boolean[]{initial};
        return buildChoiceRow(titleText, subtitleText, initial ? "ON" : "OFF", valueView -> {
            state[0] = !state[0];
            valueView.setText(state[0] ? "ON" : "OFF");
            valueView.setTextColor(state[0] ? 0xFF34D399 : 0xFF94A3B8);
            cb.onToggle(state[0]);
        }, initial ? 0xFF34D399 : 0xFF94A3B8);
    }

    private View buildChoiceRow(String titleText, String subtitleText, String initialVal, ChoiceCallback cb) {
        return buildChoiceRow(titleText, subtitleText, initialVal, cb, 0xFF6C8CFF);
    }

    private View buildChoiceRow(String titleText, String subtitleText, String initialVal,
                                ChoiceCallback cb, int valColor) {
        LinearLayout row = buildRowContainer();
        row.setFocusable(true);
        row.setClickable(true);

        GradientDrawable bg = createRowBg(false);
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
        val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        val.setTypeface(TF_MEDIUM);
        val.setPadding(dp(12), dp(6), dp(12), dp(6));
        row.addView(val);

        row.setOnFocusChangeListener((v, hasFocus) -> {
            bg.setColor(hasFocus ? 0x28FFFFFF : 0x12FFFFFF);
            bg.setStroke(hasFocus ? dp(2) : dp(1), hasFocus ? 0xFF6C8CFF : 0x1FFFFFFF);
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
        chip.setTextColor(enabled ? 0xFFE2E8F0 : 0x44CBD5E1);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        chip.setTypeface(TF_MEDIUM);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(14), 0, dp(14), 0);
        chip.setFocusable(enabled);
        chip.setClickable(enabled);
        chip.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(99));
        bg.setColor(enabled ? 0x1CFFFFFF : 0x0AFFFFFF);
        bg.setStroke(dp(1), enabled ? 0x26FFFFFF : 0x10FFFFFF);
        chip.setBackground(bg);

        if (enabled) {
            chip.setOnFocusChangeListener((v, hasFocus) -> {
                bg.setColor(hasFocus ? 0x38FFFFFF : 0x1CFFFFFF);
                bg.setStroke(hasFocus ? dp(2) : dp(1), hasFocus ? 0xFF6C8CFF : 0x26FFFFFF);
                chip.setTextColor(hasFocus ? 0xFFFFFFFF : 0xFFE2E8F0);
            });
            chip.setOnClickListener(v -> onClick.run());
        }
        return chip;
    }

    private TextView buildSectionTitle(String text) {
        TextView tv = new TextView(getContext());
        tv.setText(text);
        tv.setTextColor(0x996C8CFF);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setLetterSpacing(0.18f);
        tv.setTypeface(TF_MEDIUM);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(18);
        lp.bottomMargin = dp(8);
        lp.leftMargin = dp(4);
        tv.setLayoutParams(lp);
        return tv;
    }

    private LinearLayout buildRowContainer() {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(12), dp(18), dp(12));
        row.setBackground(createRowBg(false));
        return row;
    }

    private GradientDrawable createRowBg(boolean focused) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(focused ? 0x28FFFFFF : 0x12FFFFFF);
        bg.setStroke(focused ? dp(2) : dp(1), focused ? 0xFF6C8CFF : 0x1FFFFFFF);
        return bg;
    }

    private LinearLayout.LayoutParams rowMarginLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        return lp;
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
