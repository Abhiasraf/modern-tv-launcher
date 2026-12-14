package com.asraf.launcher;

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
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;

public class AllAppsDialog extends Dialog {

    public interface AppActionListener {
        void onLaunch(String pkg, String label);
    }

    public interface AppInfoListener {
        void onAppInfo(String pkg);
    }

    private static final int COLUMNS = 5;
    private static final Typeface TF_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface TF_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);

    private final ExecutorService executor;
    private final AppActionListener launchListener;
    private final AppInfoListener infoListener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final DecelerateInterpolator interpolator = new DecelerateInterpolator();

    private LinearLayout gridContainer;
    private TextView statusView;

    private static class AppEntry {
        final String pkg;
        final String label;
        final Drawable icon;

        AppEntry(String pkg, String label, Drawable icon) {
            this.pkg = pkg;
            this.label = label;
            this.icon = icon;
        }
    }

    public AllAppsDialog(Context context, ExecutorService executor,
                         AppActionListener launchListener, AppInfoListener infoListener) {
        super(context, android.R.style.Theme_DeviceDefault_NoActionBar);
        this.executor = executor;
        this.launchListener = launchListener;
        this.infoListener = infoListener;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xEB06070B);
        root.setPadding(dp(48), dp(32), dp(48), dp(28));
        root.setClipChildren(false);
        root.setClipToPadding(false);

        // Header
        LinearLayout header = new LinearLayout(getContext());
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(getContext());
        title.setText("ALL APPS");
        title.setTextColor(0xFFF8FAFC);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setLetterSpacing(0.14f);
        title.setTypeface(TF_MEDIUM);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView hint = new TextView(getContext());
        hint.setText("Hold Select for App Info  ·  Back to close");
        hint.setTextColor(0x88CBD5E1);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setTypeface(TF_REGULAR);
        header.addView(hint);

        LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headerLp.bottomMargin = dp(20);
        root.addView(header, headerLp);

        statusView = new TextView(getContext());
        statusView.setText("Loading apps…");
        statusView.setTextColor(0x99CBD5E1);
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        statusView.setTypeface(TF_REGULAR);
        root.addView(statusView);

        ScrollView scrollView = new ScrollView(getContext());
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.setClipChildren(false);
        scrollView.setClipToPadding(false);
        scrollView.setPadding(dp(6), dp(8), dp(6), dp(8));

        gridContainer = new LinearLayout(getContext());
        gridContainer.setOrientation(LinearLayout.VERTICAL);
        gridContainer.setClipChildren(false);
        gridContainer.setClipToPadding(false);
        scrollView.addView(gridContainer, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(scrollView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);

        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
        }

        loadInstalledAppsAsync();
    }

    private void loadInstalledAppsAsync() {
        final String selfPkg = getContext().getPackageName();
        executor.execute(() -> {
            PackageManager pm = getContext().getPackageManager();
            Map<String, ResolveInfo> byPackage = new LinkedHashMap<>();

            queryLauncherCategory(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, selfPkg, byPackage);
            queryLauncherCategory(pm, Intent.CATEGORY_LAUNCHER, selfPkg, byPackage);

            List<AppEntry> entries = new ArrayList<>(byPackage.size());
            for (Map.Entry<String, ResolveInfo> entry : byPackage.entrySet()) {
                String pkg = entry.getKey();
                ResolveInfo ri = entry.getValue();
                CharSequence cs = ri.loadLabel(pm);
                String label = (cs != null && cs.length() > 0) ? cs.toString() : pkg;
                Drawable icon = null;
                try {
                    boolean preferBanner = !("com.farzie.tv".equals(pkg) || "com.asraf.tv".equals(pkg));
                    icon = MainActivity.loadAppArtwork(pm, pkg, preferBanner);
                } catch (Exception ignored) {
                }
                entries.add(new AppEntry(pkg, label, icon));
            }
            Collections.sort(entries, Comparator.comparing(a -> a.label.toLowerCase()));

            mainHandler.post(() -> {
                if (!isShowing()) return;
                populateGrid(entries);
            });
        });
    }

    private static void queryLauncherCategory(PackageManager pm, String category,
                                              String selfPkg, Map<String, ResolveInfo> out) {
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(category);
        List<ResolveInfo> list = pm.queryIntentActivities(intent, 0);
        if (list == null) return;
        for (ResolveInfo ri : list) {
            if (ri.activityInfo == null || ri.activityInfo.packageName == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(selfPkg)) continue;
            if (!out.containsKey(pkg)) {
                out.put(pkg, ri);
            }
        }
    }

    private void populateGrid(List<AppEntry> entries) {
        gridContainer.removeAllViews();
        if (entries.isEmpty()) {
            statusView.setText("No launchable apps found");
            statusView.setVisibility(View.VISIBLE);
            return;
        }
        statusView.setVisibility(View.GONE);

        View firstTile = null;
        int total = entries.size();
        for (int rowStart = 0; rowStart < total; rowStart += COLUMNS) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setClipChildren(false);
            row.setClipToPadding(false);

            for (int col = 0; col < COLUMNS; col++) {
                int idx = rowStart + col;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(116), 1f);
                if (col > 0) lp.leftMargin = dp(14);
                if (idx < total) {
                    View tile = buildAppTile(entries.get(idx));
                    if (firstTile == null) firstTile = tile;
                    row.addView(tile, lp);
                } else {
                    View spacer = new View(getContext());
                    row.addView(spacer, lp);
                }
            }

            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (rowStart > 0) rowLp.topMargin = dp(14);
            gridContainer.addView(row, rowLp);
        }

        if (firstTile != null) {
            View target = firstTile;
            target.post(target::requestFocus);
        }
    }

    private View buildAppTile(AppEntry entry) {
        LinearLayout tile = new LinearLayout(getContext());
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dp(12), dp(14), dp(12), dp(12));
        tile.setFocusable(true);
        tile.setClickable(true);

        ImageView icon = new ImageView(getContext());
        if (entry.icon != null) {
            icon.setImageDrawable(entry.icon);
        }
        if (MainActivity.isWideBanner(entry.icon)) {
            icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
            MainActivity.applyRoundedClip(icon, dp(10));
            tile.addView(icon, new LinearLayout.LayoutParams(dp(104), dp(58)));
        } else {
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            tile.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }

        TextView label = new TextView(getContext());
        label.setText(entry.label);
        label.setTextColor(0xFFE2E8F0);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        label.setTypeface(TF_MEDIUM);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lblLp.topMargin = dp(10);
        tile.addView(label, lblLp);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(0x16FFFFFF);
        bg.setStroke(dp(1), 0x22FFFFFF);
        tile.setBackground(bg);

        tile.setOnFocusChangeListener((v, hasFocus) -> {
            bg.setColor(hasFocus ? 0x33FFFFFF : 0x16FFFFFF);
            bg.setStroke(hasFocus ? dp(2) : dp(1), hasFocus ? 0xFF6C8CFF : 0x22FFFFFF);
            label.setTextColor(hasFocus ? 0xFFFFFFFF : 0xFFE2E8F0);
            v.animate()
                    .scaleX(hasFocus ? 1.06f : 1.0f)
                    .scaleY(hasFocus ? 1.06f : 1.0f)
                    .setDuration(130)
                    .setInterpolator(interpolator)
                    .start();
        });

        tile.setOnClickListener(v -> {
            dismiss();
            launchListener.onLaunch(entry.pkg, entry.label);
        });
        tile.setOnLongClickListener(v -> {
            dismiss();
            infoListener.onAppInfo(entry.pkg);
            return true;
        });

        return tile;
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getContext().getResources().getDisplayMetrics()));
    }
}
