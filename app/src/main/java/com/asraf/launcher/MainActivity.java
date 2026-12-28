package com.asraf.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.net.NetworkInterface;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final String PKG_SMARTTUBE = "org.smarttube.stable";
    private static final String PKG_SMARTTUBE_BETA = "org.smarttube.beta";
    private static final String PKG_YODESI = "com.ome.yodesi";
    private static final String PKG_ASRAFTV = "com.asraf.tv";
    private static final String PKG_FARZIETV = "com.farzie.tv";
    private static final String PKG_BRODYSTV = "tv.brodys.free";
    private static final String PKG_PRIMEVIDEO = "com.amazon.amazonvideo.livingroom";
    private static final String PKG_SPOTIFY = "com.spotify.tv.android";
    private static final String PKG_NETFLIX = "com.netflix.ninja";
    private static final String PKG_EINTHUSAN = "com.app.einthusan";
    private static final String PKG_AKSPORTS = "app.aksports.live";
    private static final String PKG_ADGUARD_VPN = "com.adguard.vpn";
    private static final String PKG_TAPOVISION = "com.tapovision.tv";
    private static final String PKG_YOUTUBE = "com.google.android.youtube.tv";
    private static final String PKG_SURFSHARK = "com.surfshark.vpnclient.android";
    private static final String PKG_MXPLAYER_PRO = "com.mxtech.videoplayer.pro";
    private static final String PKG_MXPLAYER = "com.mxtech.videoplayer.ad";
    private static final String PKG_PLAYSTORE = "com.android.vending";

    private static final int[][] CUSTOM_HERO_PALETTES = new int[][]{
            // {gradTop, gradBottom, accent, aura}
            {0xFF0E2925, 0xFF071312, 0xFF34D399, 0xFF0F766E}, // Emerald
            {0xFF2B1C0E, 0xFF130D07, 0xFFFBBF24, 0xFFB45309}, // Amber
            {0xFF1E1438, 0xFF0D091A, 0xFFA78BFA, 0xFF6D28D9}, // Violet
            {0xFF0E2238, 0xFF07101A, 0xFF38BDF8, 0xFF0284C7}  // Sky
    };
    private static final long WEATHER_REFRESH_MS = 30L * 60L * 1000L;

    private static final Typeface TF_LIGHT = Typeface.create("sans-serif-light", Typeface.NORMAL);
    private static final Typeface TF_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final Typeface TF_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface TF_MEDIUM_BOLD = Typeface.create("sans-serif-medium", Typeface.BOLD);

    private final Interpolator moveInterpolator = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    private final Interpolator springSettleInterpolator = new PathInterpolator(0.16f, 1f, 0.3f, 1f);
    private final List<View> heroCardViews = new ArrayList<>();
    private final List<View> dockItemViews = new ArrayList<>();
    private boolean clockInitialized = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor();
    private final List<DynamicBinding> dynamicBindings = new ArrayList<>();
    private final Set<Network> activeVpnNetworks = Collections.synchronizedSet(new HashSet<>());
    private final Set<Network> activeInternetNetworks = Collections.synchronizedSet(new HashSet<>());

    private final Map<String, HeroSpec> heroCatalog = new LinkedHashMap<>();
    private final Map<String, UtilitySpec> utilCatalog = new LinkedHashMap<>();
    private List<String> shownUtilIds = new ArrayList<>();
    private Set<String> lastHeroPackages;

    private LauncherPrefs prefs;
    private AmbientBackdropView backdrop;
    // Optional animated backdrops, created only while selected so they cost nothing otherwise.
    private FrameLayout backdropHost;
    private SurfaceView sylvaView;
    private LoopingVideoPlayer sylvaPlayer;
    private boolean homeResumed;
    private WeatherEffectView weatherEffectView;
    private View nightDimOverlay;
    private VideoScreensaverDialog activeScreensaver;
    private LinearLayout heroRow;
    private LinearLayout utilRow;
    private RollingClockView clockView;
    private TextView dateView;
    private LinearLayout weatherBox;
    private TextView weatherSymbolView;
    private TextView weatherTempView;
    private TextView weatherDetailView;
    private TextView vpnDot;
    private TextView vpnLabel;
    private View vpnPill;
    private RefractiveGlassDrawable vpnPillBg;
    private TextView airPlayDot;
    private TextView airPlayLabel;
    private View airPlayPill;
    private RefractiveGlassDrawable airPlayPillBg;
    private View offlinePill;
    private TextView updatePill;
    private View firstHeroCard;
    private AllAppsDialog allAppsDialog;
    private LauncherSettingsDialog settingsDialog;
    private WeatherForecastDialog forecastDialog;
    private WeatherManager.WeatherData currentWeather;
    private UpdateManager.ReleaseInfo pendingUpdate;
    private boolean updateInProgress;

    private SimpleDateFormat timeFmt;
    private SimpleDateFormat dateFmt;
    private Locale cachedLocale;
    private boolean cached24Hour;

    private boolean vpnCallbackRegistered;
    private boolean internetCallbackRegistered;
    private boolean packageReceiverRegistered;
    private boolean vpnActive;
    // A split-tunnel VPN (e.g. Surfshark routing only some apps) is invisible to the
    // ConnectivityManager callbacks of apps it doesn't carry, so the launcher also checks
    // for a VPN tunnel interface. Local only: reads interface state, no network traffic.
    private volatile boolean vpnTunnelUp;
    private static final long VPN_RECHECK_MS = 10_000L;
    private final Runnable vpnTunnelChecker = new Runnable() {
        @Override
        public void run() {
            checkVpnTunnelAsync();
            handler.postDelayed(this, VPN_RECHECK_MS);
        }
    };

    private final Runnable clockTicker = new Runnable() {
        @Override
        public void run() {
            updateClock();
            scheduleNextClockTick();
        }
    };

    private final Runnable weatherTicker = new Runnable() {
        @Override
        public void run() {
            refreshWeatherAsync(false);
            handler.postDelayed(this, WEATHER_REFRESH_MS);
        }
    };

    private final Runnable idleAmbientRunnable = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || isDestroyed()) return;
            if ((allAppsDialog != null && allAppsDialog.isShowing())
                    || (settingsDialog != null && settingsDialog.isShowing())
                    || (forecastDialog != null && forecastDialog.isShowing())
                    || (activeScreensaver != null && activeScreensaver.isShowing())) {
                return;
            }
            launchAmbientScreensaver();
        }
    };

    private final BroadcastReceiver packageReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // New or removed apps join/leave More Apps automatically.
            refreshMoreAppsIfChanged();
        }
    };

    private final ConnectivityManager.NetworkCallback vpnCallback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onAvailable(Network network) {
            activeVpnNetworks.add(network);
            handler.post(MainActivity.this::refreshVpnUi);
        }

        @Override
        public void onLost(Network network) {
            activeVpnNetworks.remove(network);
            handler.post(MainActivity.this::refreshVpnUi);
        }
    };

    private final ConnectivityManager.NetworkCallback internetCallback = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onAvailable(Network network) {
            activeInternetNetworks.add(network);
            handler.post(() -> updateOfflineUi(activeInternetNetworks.isEmpty()));
        }

        @Override
        public void onLost(Network network) {
            activeInternetNetworks.remove(network);
            handler.post(() -> updateOfflineUi(activeInternetNetworks.isEmpty()));
        }
    };

    private static class DynamicBinding {
        final String[] candidatePkgs;
        final String fallbackLabel;
        final boolean isUtility;
        final boolean compactHero;
        final View containerView;
        final TextView labelView;
        final ImageView iconView;
        final FrameLayout iconWrap;
        volatile String resolvedPkg;

        DynamicBinding(String[] candidatePkgs, String fallbackLabel, boolean isUtility,
                       boolean compactHero, View containerView, TextView labelView,
                       ImageView iconView, FrameLayout iconWrap) {
            this.candidatePkgs = candidatePkgs;
            this.fallbackLabel = fallbackLabel;
            this.isUtility = isUtility;
            this.compactHero = compactHero;
            this.containerView = containerView;
            this.labelView = labelView;
            this.iconView = iconView;
            this.iconWrap = iconWrap;
            this.resolvedPkg = candidatePkgs[0];
        }
    }

    private static class ResolvedAppInfo {
        final DynamicBinding binding;
        final String resolvedPkg;
        final boolean installed;
        final String label;
        final Drawable icon;

        ResolvedAppInfo(DynamicBinding binding, String resolvedPkg, boolean installed,
                        String label, Drawable icon) {
            this.binding = binding;
            this.resolvedPkg = resolvedPkg;
            this.installed = installed;
            this.label = label;
            this.icon = icon;
        }
    }

    private static class HeroSpec {
        final String id;
        final String[] candidatePkgs;
        final String title;
        final String badge;
        final String subtitle;
        final int gradTop;
        final int gradBottom;
        final int accent;
        final int aura;

        HeroSpec(String id, String[] candidatePkgs, String title, String badge, String subtitle,
                 int gradTop, int gradBottom, int accent, int aura) {
            this.id = id;
            this.candidatePkgs = candidatePkgs;
            this.title = title;
            this.badge = badge;
            this.subtitle = subtitle;
            this.gradTop = gradTop;
            this.gradBottom = gradBottom;
            this.accent = accent;
            this.aura = aura;
        }
    }

    private static class UtilitySpec {
        final String id;
        final String[] candidatePkgs;
        final String label;
        final int accent;
        final int aura;

        UtilitySpec(String id, String[] candidatePkgs, String label, int accent, int aura) {
            this.id = id;
            this.candidatePkgs = candidatePkgs;
            this.label = label;
            this.accent = accent;
            this.aura = aura;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Prevent TV from sleeping in 20 min while launcher is active; screensaver handles sleep schedule
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = new LauncherPrefs(this);
        initCatalogs();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF06070B);
        root.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        backdropHost = new FrameLayout(this);
        root.addView(backdropHost, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        backdrop = new AmbientBackdropView(this);
        backdrop.setGlowEnabled(prefs.isAmbientGlowEnabled());
        backdrop.setTransparentBase(prefs.getBackdropStyle() != LauncherPrefs.BACKDROP_OBSIDIAN);
        root.addView(backdrop, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        weatherEffectView = new WeatherEffectView(this);
        weatherEffectView.setEffectEnabled(prefs.isShowWeather() && prefs.isWeatherEffectsEnabled());
        root.addView(weatherEffectView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(48), dp(28), dp(48), dp(26));
        content.setClipChildren(false);
        content.setClipToPadding(false);

        // 1. Minimalist Top Bar (Clock + Date + Weather | VPN + Customize + Settings)
        content.addView(buildTopBar(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Spacer
        content.addView(new View(this), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.7f));

        // 2. Hero Section Label
        TextView heroLabel = new TextView(this);
        heroLabel.setText("WATCH NOW");
        heroLabel.setTextColor(0x88CBD5E1);
        heroLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        heroLabel.setLetterSpacing(0.18f);
        heroLabel.setTypeface(TF_MEDIUM);
        LinearLayout.LayoutParams hlLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlLp.bottomMargin = dp(12);
        hlLp.leftMargin = dp(4);
        content.addView(heroLabel, hlLp);

        // 3. Centerpiece: 3 Large Hero Cards
        heroRow = new LinearLayout(this);
        heroRow.setOrientation(LinearLayout.HORIZONTAL);
        heroRow.setClipChildren(false);
        heroRow.setClipToPadding(false);
        content.addView(heroRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Bottom Spacer
        content.addView(new View(this), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 4. Bottom Utility Bar
        TextView utilLabel = new TextView(this);
        utilLabel.setText("MORE APPS");
        utilLabel.setTextColor(0x66CBD5E1);
        utilLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        utilLabel.setLetterSpacing(0.18f);
        utilLabel.setTypeface(TF_MEDIUM);
        LinearLayout.LayoutParams ulLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ulLp.bottomMargin = dp(8);
        ulLp.leftMargin = dp(4);
        content.addView(utilLabel, ulLp);

        HorizontalScrollView utilScroll = new HorizontalScrollView(this);
        utilScroll.setHorizontalScrollBarEnabled(false);
        utilScroll.setHorizontalFadingEdgeEnabled(true);
        utilScroll.setFadingEdgeLength(dp(24));
        utilScroll.setClipChildren(false);
        utilScroll.setClipToPadding(false);
        utilScroll.setPadding(dp(4), dp(8), dp(4), dp(6));

        utilRow = new LinearLayout(this);
        utilRow.setOrientation(LinearLayout.HORIZONTAL);
        utilRow.setGravity(Gravity.CENTER_VERTICAL);
        utilRow.setPadding(dp(5), dp(4), dp(5), dp(4));
        utilRow.setClipChildren(false);
        utilRow.setClipToPadding(false);
        // Avoid invisible black elevation shadows on the dark OLED backdrop (saves HWUI GPU pass)
        RefractiveGlassDrawable dockBarBg = new RefractiveGlassDrawable(
                dp(99), dpF(1f), dpF(1.5f),
                0x8A0B0D14, 0x8A0B0D14, 0, false);
        dockBarBg.setBorderBeamEnabled(false);
        utilRow.setBackground(dockBarBg);

        utilScroll.addView(utilRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        content.addView(utilScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(content, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        nightDimOverlay = new View(this);
        nightDimOverlay.setBackgroundColor(0x3A000000);
        nightDimOverlay.setClickable(false);
        nightDimOverlay.setFocusable(false);
        nightDimOverlay.setVisibility(View.GONE);
        root.addView(nightDimOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);

        rebuildAppRows();
        applyDisplayPrefs();
        updateVpnUi(false);

        // Show cached weather immediately if available
        currentWeather = WeatherManager.getCached(prefs);
        applyWeatherUi();

        registerPackageReceiver();
        refreshWeatherAsync(false);
        com.asraf.launcher.airplay.EmbeddedAirPlayService.ensureRunning(this);

        if (firstHeroCard != null) {
            firstHeroCard.post(() -> firstHeroCard.requestFocus());
        }
        if (getIntent() != null && HomeButtonService.ACTION_OPEN_LAUNCHER_SETTINGS.equals(getIntent().getAction())) {
            handler.post(this::showLauncherSettingsDialog);
        }
    }

    private void initCatalogs() {
        heroCatalog.put("smarttube", new HeroSpec(
                "smarttube",
                new String[]{PKG_SMARTTUBE, PKG_SMARTTUBE_BETA},
                "SmartTube", "AD-FREE",
                "Ad-free YouTube · 4K HDR",
                0xFF280D12, 0xFF10080C, 0xFFFF4D5E, 0xFFB91C1C));
        heroCatalog.put("yodesi", new HeroSpec(
                "yodesi",
                new String[]{PKG_YODESI},
                "YoDesi", "DESI TV",
                "Indian TV serials & shows",
                0xFF2B0B20, 0xFF100811, 0xFFF453B8, 0xFFDB2777));
        heroCatalog.put("asraftv", new HeroSpec(
                "asraftv",
                new String[]{PKG_ASRAFTV},
                "AsrafTV", "CINEMA",
                "Movies, live TV & series",
                0xFF101938, 0xFF0A0D1C, 0xFF6C8CFF, 0xFF4F46E5));
        heroCatalog.put("farzietv", new HeroSpec(
                "farzietv",
                new String[]{PKG_FARZIETV},
                "Farzie TV", "LIVE TV",
                "Movies, live TV & series",
                0xFF2B0B20, 0xFF100811, 0xFFF472B6, 0xFFDB2777));
        heroCatalog.put("brodystv", new HeroSpec(
                "brodystv",
                new String[]{PKG_BRODYSTV},
                "Brody's TV", "STREAMING",
                "Live channels & on-demand",
                0xFF2B1C0E, 0xFF130D07, 0xFFFBBF24, 0xFFB45309));
        heroCatalog.put("primevideo", new HeroSpec(
                "primevideo",
                new String[]{PKG_PRIMEVIDEO},
                "Prime Video", "PRIME",
                "Originals, movies & sports",
                0xFF0E2238, 0xFF07101A, 0xFF38BDF8, 0xFF0284C7));

        utilCatalog.put("tapovision", new UtilitySpec("tapovision", new String[]{PKG_TAPOVISION}, "Tapo Vision", 0xFFA78BFA, 0xFF6D28D9));
        utilCatalog.put("spotify", new UtilitySpec("spotify", new String[]{PKG_SPOTIFY}, "Spotify", 0xFF1DB954, 0xFF15803D));
        utilCatalog.put("netflix", new UtilitySpec("netflix", new String[]{PKG_NETFLIX}, "Netflix", 0xFFE50914, 0xFF991B1B));
        utilCatalog.put("youtube", new UtilitySpec("youtube", new String[]{PKG_YOUTUBE}, "YouTube", 0xFFFF4D5E, 0xFFB91C1C));
        utilCatalog.put("einthusan", new UtilitySpec("einthusan", new String[]{PKG_EINTHUSAN}, "Einthusan", 0xFFF59E0B, 0xFFB45309));
        utilCatalog.put("aksports", new UtilitySpec("aksports", new String[]{PKG_AKSPORTS}, "AK Sports", 0xFF38BDF8, 0xFF0369A1));
        utilCatalog.put("surfshark", new UtilitySpec("surfshark", new String[]{PKG_SURFSHARK}, "Surfshark VPN", 0xFF2DD4BF, 0xFF0F766E));
        utilCatalog.put("adguardvpn", new UtilitySpec("adguardvpn", new String[]{PKG_ADGUARD_VPN}, "AdGuard VPN", 0xFF34D399, 0xFF0F766E));
        utilCatalog.put("mxplayer", new UtilitySpec("mxplayer", new String[]{PKG_MXPLAYER_PRO, PKG_MXPLAYER}, "MX Player", 0xFF60A5FA, 0xFF1D4ED8));
        utilCatalog.put("playstore", new UtilitySpec("playstore", new String[]{PKG_PLAYSTORE}, "Play Store", 0xFF34D399, 0xFF047857));
    }

    private void rebuildAppRows() {
        dynamicBindings.clear();
        heroCardViews.clear();
        dockItemViews.clear();
        heroRow.removeAllViews();
        utilRow.removeAllViews();
        firstHeroCard = null;

        List<String> heroOrder = prefs.getHeroOrder();
        int heroCount = heroOrder.size();
        boolean compactHeroes = heroCount >= 4;
        Set<String> activeHeroPackages = new HashSet<>();
        for (int i = 0; i < heroCount; i++) {
            HeroSpec spec = resolveHeroSpec(heroOrder.get(i), i);
            Collections.addAll(activeHeroPackages, spec.candidatePkgs);
            float focalX = Math.max(0.16f, Math.min(0.84f, (i + 0.5f) / heroCount));
            View card = buildHeroCard(spec, focalX, compactHeroes, i, heroCount);
            if (firstHeroCard == null) firstHeroCard = card;
            heroCardViews.add(card);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(248), 1f);
            if (i > 0) lp.leftMargin = dp(compactHeroes ? 14 : 20);
            heroRow.addView(card, lp);
        }

        // More Apps: installed TV apps, most-launched first, minus Watch Now and hidden apps.
        lastHeroPackages = activeHeroPackages;
        shownUtilIds = MoreAppsResolver.visibleIds(this, prefs, utilCatalogPackages(), activeHeroPackages);
        List<UtilitySpec> visibleUtils = new ArrayList<>();
        for (String id : shownUtilIds) {
            visibleUtils.add(resolveUtilSpec(id));
        }

        int totalDockItems = visibleUtils.size() + 1; // +1 for All Apps
        for (int i = 0; i < visibleUtils.size(); i++) {
            float dockFocalX = Math.max(0.12f, Math.min(0.88f, (i + 0.5f) / totalDockItems));
            View pill = buildUtilityPill(visibleUtils.get(i), dockFocalX, i, totalDockItems);
            dockItemViews.add(pill);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
            if (i > 0) lp.leftMargin = dp(4);
            utilRow.addView(pill, lp);
        }

        if (!visibleUtils.isEmpty()) {
            View dockSep = new View(this);
            dockSep.setBackgroundColor(0x1EFFFFFF);
            LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(dp(1), dp(18));
            sepLp.leftMargin = dp(6);
            sepLp.rightMargin = dp(6);
            utilRow.addView(dockSep, sepLp);
        }

        float allAppsFocalX = Math.max(0.12f, Math.min(0.88f, (totalDockItems - 0.5f) / totalDockItems));
        View allAppsPill = buildAllAppsPill(allAppsFocalX, totalDockItems - 1, totalDockItems);
        dockItemViews.add(allAppsPill);
        LinearLayout.LayoutParams allAppsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
        utilRow.addView(allAppsPill, allAppsLp);

        refreshAppsAsync();
    }

    private HeroSpec resolveHeroSpec(String id, int slotIndex) {
        String customBadge = prefs.getCustomHeroBadge(id);
        String customSub = prefs.getCustomHeroSubtitle(id);

        HeroSpec builtIn = heroCatalog.get(id);
        if (builtIn != null) {
            if (TextUtils.isEmpty(customBadge) && TextUtils.isEmpty(customSub)) {
                return builtIn;
            }
            return new HeroSpec(
                    builtIn.id, builtIn.candidatePkgs, builtIn.title,
                    TextUtils.isEmpty(customBadge) ? builtIn.badge : customBadge,
                    TextUtils.isEmpty(customSub) ? builtIn.subtitle : customSub,
                    builtIn.gradTop, builtIn.gradBottom, builtIn.accent, builtIn.aura);
        }

        if (PKG_TAPOVISION.equals(id)) {
            return new HeroSpec(
                    id, new String[]{id}, "Asraf Command Center",
                    TextUtils.isEmpty(customBadge) ? "CAMERAS" : customBadge,
                    TextUtils.isEmpty(customSub) ? "Live feeds & controls" : customSub,
                    0xFF1E1438, 0xFF0D091A, 0xFFA78BFA, 0xFF6D28D9);
        }

        int paletteIdx = Math.abs(id.hashCode() + slotIndex) % CUSTOM_HERO_PALETTES.length;
        int[] p = CUSTOM_HERO_PALETTES[paletteIdx];
        return new HeroSpec(
                id,
                new String[]{id},
                id,
                TextUtils.isEmpty(customBadge) ? "PINNED" : customBadge,
                TextUtils.isEmpty(customSub) ? "Quick launch" : customSub,
                p[0], p[1], p[2], p[3]);
    }

    Map<String, String[]> utilCatalogPackages() {
        Map<String, String[]> m = new LinkedHashMap<>();
        for (UtilitySpec u : utilCatalog.values()) m.put(u.id, u.candidatePkgs);
        return m;
    }

    /** Re-sort More Apps if usage or installed apps changed; only called when Home comes back. */
    private void refreshMoreAppsIfChanged() {
        if (utilRow == null || lastHeroPackages == null) return;
        List<String> now = MoreAppsResolver.visibleIds(this, prefs, utilCatalogPackages(), lastHeroPackages);
        if (now.equals(shownUtilIds)) {
            refreshAppsAsync();
        } else {
            rebuildAppRows();
        }
    }

    private UtilitySpec resolveUtilSpec(String id) {
        UtilitySpec builtIn = utilCatalog.get(id);
        if (builtIn != null) return builtIn;
        int paletteIdx = Math.abs(id.hashCode()) % CUSTOM_HERO_PALETTES.length;
        int[] p = CUSTOM_HERO_PALETTES[paletteIdx];
        return new UtilitySpec(id, new String[]{id}, id, p[2], p[3]);
    }

    private void applyDisplayPrefs() {
        backdrop.setGlowEnabled(prefs.isAmbientGlowEnabled());
        backdrop.setTransparentBase(prefs.getBackdropStyle() != LauncherPrefs.BACKDROP_OBSIDIAN);
        applyBackdropStyle();
        vpnPill.setVisibility(prefs.isShowVpnPill() ? View.VISIBLE : View.GONE);
        if (airPlayPill != null) {
            airPlayPill.setVisibility(prefs.isShowAirPlayPill() ? View.VISIBLE : View.GONE);
            updateAirPlayPillState();
        }
        updateClock();
        updateNightDim();
        resetIdleTimer();
    }

    /** Create the selected animated backdrop and tear down the other, freeing its memory. */
    private void applyBackdropStyle() {
        if (backdropHost == null) return;
        int style = prefs.getBackdropStyle();
        if (style != LauncherPrefs.BACKDROP_SYLVA && sylvaView != null) {
            releaseSylvaPlayer();
            backdropHost.removeView(sylvaView);
            sylvaView = null;
        }
        if (style == LauncherPrefs.BACKDROP_SYLVA && sylvaView == null) {
            sylvaView = buildSylvaView();
            backdropHost.addView(sylvaView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    /**
     * Sylva backdrop: a pre-rendered seamless loop of the 3D scene (tools/sylva-render), played by
     * the hardware video decoder on its own surface behind the window. Every frame was rendered once,
     * offline, so the TV's GPU never draws the scene.
     */
    private SurfaceView buildSylvaView() {
        SurfaceView sv = new SurfaceView(this);
        sv.setFocusable(false);
        sv.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
                startSylvaPlayer(holder);
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
                releaseSylvaPlayer();
            }
        });
        return sv;
    }

    private void startSylvaPlayer(SurfaceHolder holder) {
        releaseSylvaPlayer();
        sylvaPlayer = new LoopingVideoPlayer(this, R.raw.sylva_loop, holder.getSurface());
        sylvaPlayer.setPaused(!homeResumed);
        sylvaPlayer.start();
    }

    private void releaseSylvaPlayer() {
        if (sylvaPlayer == null) return;
        sylvaPlayer.release();
        sylvaPlayer = null;
    }

    private void updateNightDim() {
        if (nightDimOverlay == null) return;
        boolean dim = false;
        if (prefs.isNightDimEnabled()) {
            int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            dim = (hour >= 22 || hour < 6);
        }
        nightDimOverlay.setVisibility(dim ? View.VISIBLE : View.GONE);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null && HomeButtonService.ACTION_OPEN_LAUNCHER_SETTINGS.equals(intent.getAction())) {
            if (allAppsDialog != null && allAppsDialog.isShowing()) {
                allAppsDialog.dismiss();
            }
            showLauncherSettingsDialog();
            return;
        }
        if (allAppsDialog != null && allAppsDialog.isShowing()) {
            allAppsDialog.dismiss();
        }
        if (settingsDialog != null && settingsDialog.isShowing()) {
            settingsDialog.dismiss();
        }
        if (getCurrentFocus() == null && firstHeroCard != null) {
            firstHeroCard.requestFocus();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        registerVpnCallback();
        refreshMoreAppsIfChanged();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateClock();
        scheduleNextClockTick();
        weatherEffectView.setActive(true);
        handler.removeCallbacks(weatherTicker);
        if (!WeatherManager.isCacheFresh(prefs)) {
            refreshWeatherAsync(false);
        }
        handler.postDelayed(weatherTicker, WEATHER_REFRESH_MS);
        String justUpdated = UpdateManager.consumeJustUpdatedVersion(this);
        if (justUpdated != null) {
            Toast.makeText(this, "Launcher updated to v" + justUpdated, Toast.LENGTH_SHORT).show();
        }
        if (UpdateManager.hasPendingSilentUpdate()) {
            updatePill.setText("Update Ready");
            updatePill.setVisibility(View.VISIBLE);
        } else if (UpdateManager.shouldAutoCheck(prefs)) {
            checkForUpdatesAsync(false);
        }
        com.asraf.launcher.airplay.EmbeddedAirPlayService.ensureRunning(this);
        resetIdleTimer();
        handler.removeCallbacks(vpnTunnelChecker);
        handler.post(vpnTunnelChecker);
        homeResumed = true;
        if (sylvaPlayer != null) sylvaPlayer.setPaused(false);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(vpnTunnelChecker);
        homeResumed = false;
        if (sylvaPlayer != null) sylvaPlayer.setPaused(true);
        handler.removeCallbacks(clockTicker);
        handler.removeCallbacks(weatherTicker);
        handler.removeCallbacks(idleAmbientRunnable);
        weatherEffectView.setActive(false);
    }

    @Override
    protected void onStop() {
        super.onStop();
        unregisterVpnCallback();
        if (!isChangingConfigurations()) {
            UpdateManager.installPendingSilently(this);
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        releaseSylvaPlayer();
        if (allAppsDialog != null && allAppsDialog.isShowing()) {
            allAppsDialog.dismiss();
        }
        if (settingsDialog != null && settingsDialog.isShowing()) {
            settingsDialog.dismiss();
        }
        if (forecastDialog != null && forecastDialog.isShowing()) {
            forecastDialog.dismiss();
        }
        if (activeScreensaver != null && activeScreensaver.isShowing()) {
            activeScreensaver.dismiss();
        }
        unregisterPackageReceiver();
        ioExecutor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        resetIdleTimer();
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        resetIdleTimer();
        return super.dispatchTouchEvent(ev);
    }

    private void resetIdleTimer() {
        handler.removeCallbacks(idleAmbientRunnable);
        int idleMins = prefs.getIdleScreensaverMinutes();
        if (idleMins > 0) {
            handler.postDelayed(idleAmbientRunnable, idleMins * 60_000L);
        }
    }

    private void launchVideoScreensaver(int rawResId, boolean enableAudio) {
        if (activeScreensaver != null && activeScreensaver.isShowing()) return;
        activeScreensaver = new VideoScreensaverDialog(this, prefs, currentWeather,
                rawResId, enableAudio);
        activeScreensaver.setOnDismissListener(d -> {
            activeScreensaver = null;
            resetIdleTimer();
        });
        activeScreensaver.show();
    }

    private void launchAmbientScreensaver() {
        launchVideoScreensaver(R.raw.screensaver_ambient, false);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void registerPackageReceiver() {
        if (packageReceiverRegistered) return;
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_REPLACED);
        filter.addDataScheme("package");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(packageReceiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(packageReceiver, filter);
        }
        packageReceiverRegistered = true;
    }

    private void unregisterPackageReceiver() {
        if (!packageReceiverRegistered) return;
        try {
            unregisterReceiver(packageReceiver);
        } catch (Exception ignored) {
        }
        packageReceiverRegistered = false;
    }

    private void registerVpnCallback() {
        if (vpnCallbackRegistered) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return;
            activeVpnNetworks.clear();
            Network active = cm.getActiveNetwork();
            if (active != null) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(active);
                if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    activeVpnNetworks.add(active);
                }
            }
            refreshVpnUi();

            NetworkRequest request = new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    .build();
            cm.registerNetworkCallback(request, vpnCallback);
            vpnCallbackRegistered = true;

            activeInternetNetworks.clear();
            if (active != null) {
                NetworkCapabilities caps = cm.getNetworkCapabilities(active);
                if (caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                    activeInternetNetworks.add(active);
                }
            }
            updateOfflineUi(activeInternetNetworks.isEmpty());
            NetworkRequest netReq = new NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build();
            cm.registerNetworkCallback(netReq, internetCallback);
            internetCallbackRegistered = true;
        } catch (Exception ignored) {
        }
    }

    private void unregisterVpnCallback() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                if (vpnCallbackRegistered) cm.unregisterNetworkCallback(vpnCallback);
                if (internetCallbackRegistered) cm.unregisterNetworkCallback(internetCallback);
            }
        } catch (Exception ignored) {
        }
        vpnCallbackRegistered = false;
        internetCallbackRegistered = false;
    }

    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setClipChildren(false);

        // Left: Clock + Date + Weather
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.HORIZONTAL);
        left.setGravity(Gravity.BOTTOM);

        clockView = new RollingClockView(this);
        clockView.setClockStyle(0xFFF4F3F8, 32f, TF_LIGHT);
        left.addView(clockView);

        dateView = new TextView(this);
        dateView.setTextColor(0x99E6E0E9);
        dateView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        dateView.setLetterSpacing(0.14f);
        dateView.setTypeface(TF_REGULAR);
        LinearLayout.LayoutParams dateLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dateLp.leftMargin = dp(14);
        dateLp.bottomMargin = dp(5);
        left.addView(dateView, dateLp);

        // Clickable Weather Capsule (Refractive Glass Tier 2)
        weatherBox = new LinearLayout(this);
        weatherBox.setOrientation(LinearLayout.HORIZONTAL);
        weatherBox.setGravity(Gravity.CENTER_VERTICAL);
        weatherBox.setPadding(dp(14), 0, dp(14), 0);
        weatherBox.setFocusable(true);
        weatherBox.setClickable(true);
        // Avoid invisible black elevation shadow on dark OLED backdrop
        weatherBox.setVisibility(View.GONE);

        RefractiveGlassDrawable weatherBg = createGlassCapsule(0xFF38BDF8);
        weatherBox.setBackground(weatherBg);

        weatherBox.setOnFocusChangeListener((v, hasFocus) -> {
            weatherBg.setFocused(hasFocus);
            animateScale(v, hasFocus ? 1.05f : 1.0f);
            if (hasFocus) backdrop.animateTo(0xFF0284C7, 0.32f, 0.12f);
        });
        weatherBox.setOnClickListener(v -> showWeatherForecastDialog());

        weatherSymbolView = new TextView(this);
        weatherSymbolView.setTextColor(0xFFF4F3F8);
        weatherSymbolView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        weatherBox.addView(weatherSymbolView);

        weatherTempView = new TextView(this);
        weatherTempView.setTextColor(0xFFF4F3F8);
        weatherTempView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        weatherTempView.setTypeface(TF_MEDIUM);
        weatherTempView.setFontFeatureSettings("tnum");
        LinearLayout.LayoutParams tempLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tempLp.leftMargin = dp(6);
        weatherBox.addView(weatherTempView, tempLp);

        weatherDetailView = new TextView(this);
        weatherDetailView.setTextColor(0xAAE6E0E9);
        weatherDetailView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        weatherDetailView.setTypeface(TF_REGULAR);
        weatherDetailView.setSingleLine(true);
        weatherDetailView.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams detLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        detLp.leftMargin = dp(8);
        weatherBox.addView(weatherDetailView, detLp);

        LinearLayout.LayoutParams wbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        wbLp.leftMargin = dp(16);
        wbLp.bottomMargin = dp(1);
        left.addView(weatherBox, wbLp);

        bar.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Right: Offline Pill (when offline) + Update Pill + VPN Pill + Customize Pill + Settings Pill
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.HORIZONTAL);
        right.setGravity(Gravity.CENTER_VERTICAL);
        right.setClipChildren(false);

        offlinePill = buildOfflinePill();
        offlinePill.setVisibility(View.GONE);
        LinearLayout.LayoutParams offLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        offLp.rightMargin = dp(10);
        right.addView(offlinePill, offLp);

        updatePill = buildUpdatePill();
        updatePill.setVisibility(View.GONE);
        LinearLayout.LayoutParams updLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        updLp.rightMargin = dp(10);
        right.addView(updatePill, updLp);

        airPlayPill = buildAirPlayPill();
        right.addView(airPlayPill, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));

        vpnPill = buildVpnPill();
        LinearLayout.LayoutParams vpnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        vpnLp.leftMargin = dp(10);
        right.addView(vpnPill, vpnLp);

        View customizePill = buildTopActionPill("Customize", this::showLauncherSettingsDialog, 0.84f);
        LinearLayout.LayoutParams custLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        custLp.leftMargin = dp(10);
        right.addView(customizePill, custLp);

        View settingsPill = buildTopActionPill("Settings", () -> {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            } catch (Exception e) {
                Toast.makeText(this, "Could not open Settings", Toast.LENGTH_SHORT).show();
            }
        }, 0.90f);
        LinearLayout.LayoutParams setLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(36));
        setLp.leftMargin = dp(10);
        right.addView(settingsPill, setLp);

        View powerPill = buildPowerIconPill();
        LinearLayout.LayoutParams powLp = new LinearLayout.LayoutParams(
                dp(36), dp(36));
        powLp.leftMargin = dp(10);
        right.addView(powerPill, powLp);

        bar.addView(right, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return bar;
    }

    private View buildAirPlayPill() {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(12), 0, dp(12), 0);
        pill.setFocusable(true);
        pill.setClickable(true);
        // Avoid invisible black elevation shadow on dark OLED backdrop

        airPlayDot = new TextView(this);
        airPlayDot.setText("●");
        airPlayDot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 7);
        pill.addView(airPlayDot);

        airPlayLabel = new TextView(this);
        airPlayLabel.setText("AirPlay");
        airPlayLabel.setTextColor(0xD8F4F3F8);
        airPlayLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        airPlayLabel.setTypeface(TF_MEDIUM);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lblLp.leftMargin = dp(6);
        pill.addView(airPlayLabel, lblLp);

        airPlayPillBg = createGlassCapsule(0xFF38BDF8);
        pill.setBackground(airPlayPillBg);
        updateAirPlayPillState();

        pill.setOnFocusChangeListener((v, hasFocus) -> {
            airPlayPillBg.setFocused(hasFocus);
            airPlayLabel.setTextColor(hasFocus ? 0xFFFFFFFF : (prefs.isAirPlayEnabled() ? 0xD8F4F3F8 : 0x77CBD5E1));
            animateScale(v, hasFocus ? 1.05f : 1.0f);
            if (hasFocus) {
                backdrop.animateTo(prefs.isAirPlayEnabled() ? 0xFF0369A1 : 0xFF991B1B, 0.64f, 0.12f);
            }
        });
        pill.setOnClickListener(v -> {
            boolean next = !prefs.isAirPlayEnabled();
            prefs.setAirPlayEnabled(next);
            if (next) {
                com.asraf.launcher.airplay.EmbeddedAirPlayService.restart(this);
                Toast.makeText(this, "AirPlay ON · " + prefs.getTvName(), Toast.LENGTH_SHORT).show();
            } else {
                com.asraf.launcher.airplay.EmbeddedAirPlayService.stop(this);
                Toast.makeText(this, "AirPlay OFF", Toast.LENGTH_SHORT).show();
            }
            updateAirPlayPillState();
            if (v.hasFocus()) {
                backdrop.animateTo(next ? 0xFF0369A1 : 0xFF991B1B, 0.64f, 0.12f);
            }
        });
        pill.setOnLongClickListener(v -> {
            prefs.setAirPlayEnabled(true);
            com.asraf.launcher.airplay.EmbeddedAirPlayService.restart(this);
            updateAirPlayPillState();
            Toast.makeText(this, "AirPlay refreshed · " + prefs.getTvName(), Toast.LENGTH_SHORT).show();
            return true;
        });
        return pill;
    }

    private void updateAirPlayPillState() {
        if (airPlayDot == null || airPlayLabel == null || airPlayPillBg == null) return;
        boolean on = prefs.isAirPlayEnabled();
        airPlayDot.setTextColor(on ? 0xFF38BDF8 : 0xFFF87171);
        airPlayLabel.setText("AirPlay");
        airPlayLabel.setTextColor(on ? 0xD8F4F3F8 : 0x77CBD5E1);
        airPlayPillBg.setInsetRingColor(on ? 0x6638BDF8 : 0x55F87171);
        airPlayPillBg.invalidateSelf();
    }

    private View buildVpnPill() {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(14), 0, dp(14), 0);
        pill.setFocusable(true);
        pill.setClickable(true);
        // Avoid invisible black elevation shadow on dark OLED backdrop

        vpnDot = new TextView(this);
        vpnDot.setText("●");
        vpnDot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 8);
        pill.addView(vpnDot);

        vpnLabel = new TextView(this);
        vpnLabel.setText("VPN OFF");
        vpnLabel.setTextColor(0xD8F4F3F8);
        vpnLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        vpnLabel.setTypeface(TF_MEDIUM);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lblLp.leftMargin = dp(7);
        pill.addView(vpnLabel, lblLp);

        vpnPillBg = createGlassCapsule(0xFFF87171);
        vpnPillBg.setInsetRingColor(0x66F87171);
        pill.setBackground(vpnPillBg);

        pill.setOnFocusChangeListener((v, hasFocus) -> {
            vpnPillBg.setFocused(hasFocus);
            vpnLabel.setTextColor(hasFocus ? 0xFFFFFFFF : 0xD8F4F3F8);
            animateScale(v, hasFocus ? 1.05f : 1.0f);
            if (hasFocus) {
                backdrop.animateTo(vpnActive ? 0xFF0F766E : 0xFF991B1B, 0.72f, 0.12f);
            }
        });
        pill.setOnClickListener(v -> {
            PackageManager pm = getPackageManager();
            if (pm.getLeanbackLaunchIntentForPackage(PKG_SURFSHARK) != null
                    || pm.getLaunchIntentForPackage(PKG_SURFSHARK) != null) {
                launchPackage(PKG_SURFSHARK, "Surfshark VPN");
            } else {
                launchPackage(PKG_ADGUARD_VPN, "AdGuard VPN");
            }
        });
        return pill;
    }

    private View buildPowerIconPill() {
        FrameLayout pill = new FrameLayout(this);
        pill.setFocusable(true);
        pill.setClickable(true);
        // Avoid invisible black elevation shadow on dark OLED backdrop

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_power);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(dp(15), dp(15));
        iconLp.gravity = Gravity.CENTER;
        pill.addView(icon, iconLp);

        RefractiveGlassDrawable pillBg = createGlassCapsule(0xFFE8A855);
        pill.setBackground(pillBg);

        pill.setOnFocusChangeListener((v, hasFocus) -> {
            pillBg.setFocused(hasFocus);
            animateScale(v, hasFocus ? 1.06f : 1.0f);
            if (hasFocus) backdrop.animateTo(0xFFB45309, 0.94f, 0.12f);
        });
        pill.setOnClickListener(v -> showPowerMenu());
        return pill;
    }

    private View buildTopActionPill(String label, Runnable action, float focalX) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(0xD8F4F3F8);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(TF_MEDIUM);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(15), 0, dp(15), 0);
        tv.setFocusable(true);
        tv.setClickable(true);
        // Avoid invisible black elevation shadow on dark OLED backdrop

        RefractiveGlassDrawable pillBg = createGlassCapsule(0xFFD0BCFF);
        tv.setBackground(pillBg);

        tv.setOnFocusChangeListener((v, hasFocus) -> {
            pillBg.setFocused(hasFocus);
            tv.setTextColor(hasFocus ? 0xFFFFFFFF : 0xD8F4F3F8);
            animateScale(v, hasFocus ? 1.05f : 1.0f);
            if (hasFocus) backdrop.animateTo(0xFF4F46E5, focalX, 0.12f);
        });
        tv.setOnClickListener(v -> action.run());
        return tv;
    }

    private View buildOfflinePill() {
        TextView tv = new TextView(this);
        tv.setText("● Offline");
        tv.setTextColor(0xFFFBBF24);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(TF_MEDIUM_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(14), 0, dp(14), 0);
        tv.setFocusable(true);
        tv.setClickable(true);

        GradientDrawable pillBg = createPillBackground();
        pillBg.setColor(0x22F59E0B);
        pillBg.setStroke(dp(1), 0x88FBBF24);
        tv.setBackground(pillBg);

        tv.setOnFocusChangeListener((v, hasFocus) -> {
            pillBg.setColor(hasFocus ? 0xFFF59E0B : 0x22F59E0B);
            pillBg.setStroke(hasFocus ? dp(2) : dp(1), hasFocus ? 0xFFF8FAFC : 0x88FBBF24);
            tv.setTextColor(hasFocus ? 0xFF06070B : 0xFFFBBF24);
            animateScale(v, hasFocus ? 1.06f : 1.0f);
        });
        tv.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
            } catch (Exception e) {
                try {
                    startActivity(new Intent(Settings.ACTION_SETTINGS));
                } catch (Exception ignored) {
                }
            }
        });
        return tv;
    }

    private void updateOfflineUi(boolean offline) {
        if (offlinePill != null) {
            offlinePill.setVisibility(offline ? View.VISIBLE : View.GONE);
        }
    }

    private TextView buildUpdatePill() {
        TextView tv = new TextView(this);
        tv.setText("Update");
        tv.setTextColor(0xFF34D399);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setTypeface(TF_MEDIUM_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(14), 0, dp(14), 0);
        tv.setFocusable(true);
        tv.setClickable(true);

        GradientDrawable pillBg = createPillBackground();
        pillBg.setColor(0x2210B981);
        pillBg.setStroke(dp(1), 0x8834D399);
        tv.setBackground(pillBg);

        tv.setOnFocusChangeListener((v, hasFocus) -> {
            pillBg.setColor(hasFocus ? 0xFF10B981 : 0x2210B981);
            pillBg.setStroke(hasFocus ? dp(2) : dp(1), hasFocus ? 0xFFF8FAFC : 0x8834D399);
            tv.setTextColor(hasFocus ? 0xFF06070B : 0xFF34D399);
            animateScale(v, hasFocus ? 1.06f : 1.0f);
            if (hasFocus) backdrop.animateTo(0xFF0F766E, 0.70f);
        });
        tv.setOnClickListener(v -> {
            if (pendingUpdate != null) {
                downloadAndInstallUpdate(pendingUpdate, true);
            }
        });
        return tv;
    }

    private View buildHeroCard(HeroSpec spec, float focalX, boolean compact, int heroIndex, int heroCount) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(compact ? 18 : 22), dp(20), dp(compact ? 18 : 22), dp(18));
        card.setFocusable(true);
        card.setClickable(true);
        // Avoid invisible black elevation shadow on dark OLED backdrop

        // Top row: App icon in Studio Glass frame + quiet uppercase Hallmark label (no pill-in-pill)
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        ImageView iconView = new ImageView(this);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout iconWrap = new FrameLayout(this);
        GradientDrawable iconBg = new GradientDrawable();
        iconBg.setColor(0x16FFFFFF);
        iconBg.setStroke(dp(1), 0x1EFFFFFF);
        iconBg.setCornerRadius(dp(14));
        iconWrap.setBackground(iconBg);
        iconWrap.setPadding(dp(8), dp(8), dp(8), dp(8));
        iconWrap.addView(iconView, new FrameLayout.LayoutParams(dp(38), dp(38)));
        topRow.addView(iconWrap, new LinearLayout.LayoutParams(dp(54), dp(54)));

        topRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        TextView badge = new TextView(this);
        badge.setText(spec.badge);
        badge.setTextColor(spec.accent);
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 9 : 10);
        badge.setLetterSpacing(compact ? 0.11f : 0.16f);
        badge.setTypeface(TF_MEDIUM);
        badge.setSingleLine(true);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        badgeLp.leftMargin = dp(6);
        topRow.addView(badge, badgeLp);

        card.addView(topRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Flexible middle spacer
        card.addView(new View(this), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Title
        TextView title = new TextView(this);
        title.setText(spec.title);
        title.setTextColor(0xFFF4F3F8);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 20 : 25);
        title.setTypeface(TF_MEDIUM);
        title.setMaxLines(compact ? 2 : 1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(title);

        DynamicBinding binding = new DynamicBinding(spec.candidatePkgs, spec.title, false, compact, card, title, iconView, iconWrap);
        dynamicBindings.add(binding);

        // Subtitle
        TextView subtitle = new TextView(this);
        subtitle.setText(spec.subtitle);
        subtitle.setTextColor(0xAAE6E0E9);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(4);
        subLp.bottomMargin = dp(14);
        card.addView(subtitle, subLp);

        // Hairline editorial footer (1dp divider + Open ->)
        View footerDivider = new View(this);
        footerDivider.setBackgroundColor(0x16FFFFFF);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        divLp.bottomMargin = dp(10);
        card.addView(footerDivider, divLp);

        LinearLayout footerRow = new LinearLayout(this);
        footerRow.setOrientation(LinearLayout.HORIZONTAL);
        footerRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView cta = new TextView(this);
        cta.setText("Open");
        cta.setTextColor(0xB3E6E0E9);
        cta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        cta.setTypeface(TF_MEDIUM);
        footerRow.addView(cta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = new TextView(this);
        arrow.setText("→");
        arrow.setTextColor(0x77E6E0E9);
        arrow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        footerRow.addView(arrow);

        card.addView(footerRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Refractive Cinema GlassDrawable
        RefractiveGlassDrawable cardBg = new RefractiveGlassDrawable(
                dp(20), dpF(1f), dpF(1.75f),
                0x9E0D0F16, 0xD4141824,
                spec.accent, true);
        card.setBackground(cardBg);

        card.setOnFocusChangeListener((v, hasFocus) -> {
            cardBg.setFocused(hasFocus);
            cta.setTextColor(hasFocus ? 0xFFFFFFFF : 0xB3E6E0E9);
            arrow.setTextColor(hasFocus ? spec.accent : 0x77E6E0E9);
            v.setTranslationZ(hasFocus ? dp(8) : 0f);
            if (hasFocus) {
                applyHeroAccordionFocus(heroIndex);
                backdrop.animateTo(spec.aura, focalX);
            } else {
                handler.post(this::resetHeroAccordionIfUnfocused);
            }
        });

        attachEdgeBump(card, heroIndex == 0, heroIndex == heroCount - 1);

        card.setOnClickListener(v -> launchPackage(binding.resolvedPkg, spec.title));
        card.setOnLongClickListener(v -> {
            showHeroQuickMenu(spec.id, binding.resolvedPkg, title.getText().toString());
            return true;
        });

        return card;
    }

    private View buildUtilityPill(UtilitySpec spec, float dockFocalX, int dockIndex, int totalDockItems) {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(10), 0, dp(13), 0);
        pill.setFocusable(true);
        pill.setClickable(true);

        ImageView icon = new ImageView(this);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        pill.addView(icon, new LinearLayout.LayoutParams(dp(22), dp(22)));

        TextView label = new TextView(this);
        label.setText(spec.label);
        label.setTextColor(0xC8E6E0E9);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        label.setTypeface(TF_MEDIUM);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(8);
        pill.addView(label, lp);

        DynamicBinding binding = new DynamicBinding(spec.candidatePkgs, spec.label, true, false, pill, label, icon, null);
        dynamicBindings.add(binding);

        RefractiveGlassDrawable focusBg = createDockItemDrawable(spec.accent);
        pill.setBackground(null);

        pill.setOnFocusChangeListener((v, hasFocus) -> {
            focusBg.setFocused(hasFocus);
            pill.setBackground(hasFocus ? focusBg : null);
            label.setTextColor(hasFocus ? 0xFFFFFFFF : 0xC8E6E0E9);
            if (hasFocus) {
                applyDockWaveFocus(dockIndex);
                backdrop.animateTo(spec.aura, dockFocalX, 0.86f);
            } else {
                handler.post(this::resetDockWaveIfUnfocused);
            }
        });
        attachEdgeBump(pill, dockIndex == 0, dockIndex == totalDockItems - 1);
        pill.setOnClickListener(v -> launchPackage(binding.resolvedPkg, spec.label));
        pill.setOnLongClickListener(v -> {
            showUtilQuickMenu(spec.id, binding.resolvedPkg, label.getText().toString());
            return true;
        });

        return pill;
    }

    private View buildAllAppsPill(float dockFocalX, int dockIndex, int totalDockItems) {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(10), 0, dp(13), 0);
        pill.setFocusable(true);
        pill.setClickable(true);

        ImageView icon = new ImageView(this);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setImageResource(R.drawable.ic_apps_grid);
        pill.addView(icon, new LinearLayout.LayoutParams(dp(20), dp(20)));

        TextView label = new TextView(this);
        label.setText("All Apps");
        label.setTextColor(0xC8E6E0E9);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        label.setTypeface(TF_MEDIUM);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(8);
        pill.addView(label, lp);

        RefractiveGlassDrawable focusBg = createDockItemDrawable(0xFF7C5CFF);
        pill.setBackground(null);

        pill.setOnFocusChangeListener((v, hasFocus) -> {
            focusBg.setFocused(hasFocus);
            pill.setBackground(hasFocus ? focusBg : null);
            label.setTextColor(hasFocus ? 0xFFFFFFFF : 0xC8E6E0E9);
            if (hasFocus) {
                applyDockWaveFocus(dockIndex);
                backdrop.animateTo(0xFF4F46E5, dockFocalX, 0.86f);
            } else {
                handler.post(this::resetDockWaveIfUnfocused);
            }
        });
        attachEdgeBump(pill, dockIndex == 0, dockIndex == totalDockItems - 1);
        pill.setOnClickListener(v -> showAllAppsDialog());

        return pill;
    }

    private void showPowerMenu() {
        CharSequence[] items = new CharSequence[]{
                "Fireplace Screensaver",
                "Ambient Screensaver",
                "OLED Clock Screensaver",
                "Sleep TV",
                "Power / Restart Menu"
        };
        new AlertDialog.Builder(this)
                .setTitle("TV Power & Screensavers")
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        launchVideoScreensaver(R.raw.screensaver_fireplace, true);
                    } else if (which == 1) {
                        launchAmbientScreensaver();
                    } else if (which == 2) {
                        OledScreensaverDialog oled = new OledScreensaverDialog(this, prefs, currentWeather, false);
                        oled.setOnDismissListener(dd -> resetIdleTimer());
                        oled.show();
                    } else if (which == 3) {
                        if (!HomeButtonService.triggerSleep()) {
                            Toast.makeText(this, "Enable Home Button Shortcut in Accessibility for Sleep",
                                    Toast.LENGTH_SHORT).show();
                        }
                    } else if (which == 4) {
                        if (!HomeButtonService.triggerPowerDialog()) {
                            try {
                                startActivity(new Intent(Settings.ACTION_DEVICE_INFO_SETTINGS));
                            } catch (Exception ignored) {
                            }
                        }
                    }
                })
                .show();
    }

    private void showWeatherForecastDialog() {
        if (currentWeather == null) return;
        if (forecastDialog != null && forecastDialog.isShowing()) return;
        forecastDialog = new WeatherForecastDialog(this, currentWeather, prefs.isUseFahrenheit(),
                () -> {
                    Toast.makeText(this, "Refreshing weather…", Toast.LENGTH_SHORT).show();
                    refreshWeatherAsync(false);
                });
        forecastDialog.show();
    }

    private void showHeroQuickMenu(String heroId, String resolvedPkg, String displayName) {
        List<String> order = prefs.getHeroOrder();
        int idx = order.indexOf(heroId);
        List<String> options = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        if (idx > 0) {
            options.add("Move Left");
            actions.add(() -> {
                Collections.swap(order, idx, idx - 1);
                prefs.setHeroOrder(order);
                rebuildAppRows();
            });
        }
        if (idx >= 0 && idx < order.size() - 1) {
            options.add("Move Right");
            actions.add(() -> {
                Collections.swap(order, idx, idx + 1);
                prefs.setHeroOrder(order);
                rebuildAppRows();
            });
        }
        if (order.size() > LauncherPrefs.MIN_HERO_COUNT && idx >= 0) {
            options.add("Remove from Watch Now");
            actions.add(() -> {
                order.remove(idx);
                prefs.setHeroOrder(order);
                rebuildAppRows();
            });
        }
        boolean preferIconNow = prefs.isPreferAppIcon(resolvedPkg);
        options.add(preferIconNow ? "Use TV Banner Logo" : "Use Standard App Icon");
        actions.add(() -> {
            prefs.setPreferAppIcon(resolvedPkg, !preferIconNow);
            refreshAppsAsync();
        });
        options.add("Customize Launcher…");
        actions.add(this::showLauncherSettingsDialog);
        options.add("App Info");
        actions.add(() -> openAppInfo(resolvedPkg));

        new AlertDialog.Builder(this)
                .setTitle(displayName)
                .setItems(options.toArray(new CharSequence[0]), (d, which) -> actions.get(which).run())
                .show();
    }

    private void showUtilQuickMenu(String utilId, String resolvedPkg, String displayName) {
        List<String> heroOrder = prefs.getHeroOrder();

        List<String> options = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        if (heroOrder.size() < LauncherPrefs.MAX_HERO_COUNT) {
            options.add("Pin to Watch Now");
            actions.add(() -> {
                String targetHeroId = resolvedPkg;
                if (!heroOrder.contains(targetHeroId)) {
                    heroOrder.add(targetHeroId);
                    prefs.setHeroOrder(heroOrder);
                    rebuildAppRows();
                }
            });
        }
        // Order is automatic (most-used first), so the menu only offers hiding.
        options.add("Hide from More Apps");
        actions.add(() -> {
            prefs.setUtilHidden(utilId, true);
            rebuildAppRows();
        });
        options.add("App Info");
        actions.add(() -> openAppInfo(resolvedPkg));

        new AlertDialog.Builder(this)
                .setTitle(displayName)
                .setItems(options.toArray(new CharSequence[0]), (d, which) -> actions.get(which).run())
                .show();
    }

    private void showAllAppsDialog() {
        if (allAppsDialog != null && allAppsDialog.isShowing()) {
            return;
        }
        allAppsDialog = new AllAppsDialog(this, ioExecutor, this::launchPackage, this::openAppInfo);
        allAppsDialog.show();
    }

    private void showLauncherSettingsDialog() {
        if (settingsDialog != null && settingsDialog.isShowing()) {
            return;
        }
        Map<String, String> heroNames = new HashMap<>();
        for (HeroSpec h : heroCatalog.values()) heroNames.put(h.id, h.title);
        Map<String, String> utilNames = new HashMap<>();
        for (UtilitySpec u : utilCatalog.values()) utilNames.put(u.id, u.label);

        settingsDialog = new LauncherSettingsDialog(this, prefs, heroNames, utilNames,
                utilCatalogPackages(), lastHeroPackages,
                new LauncherSettingsDialog.SettingsChangeListener() {
                    @Override
                    public void onLayoutPrefsChanged() {
                        rebuildAppRows();
                    }

                    @Override
                    public void onWeatherPrefsChanged(boolean forceLocationRefresh) {
                        applyWeatherUi();
                        if (prefs.isShowWeather()) {
                            refreshWeatherAsync(forceLocationRefresh);
                        }
                    }

                    @Override
                    public void onDisplayPrefsChanged() {
                        applyDisplayPrefs();
                    }

                    @Override
                    public void onCheckForUpdatesNow() {
                        checkForUpdatesAsync(true);
                    }
                });
        settingsDialog.show();
    }

    private void checkForUpdatesAsync(boolean userInitiated) {
        if (updateInProgress) return;
        if (userInitiated) {
            Toast.makeText(this, "Checking GitHub for updates…", Toast.LENGTH_SHORT).show();
        }
        ioExecutor.execute(() -> {
            UpdateManager.ReleaseInfo info = UpdateManager.checkLatestBlocking(this, prefs);
            handler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (info != null) {
                    pendingUpdate = info;
                    updatePill.setText("Update " + info.tagName);
                    updatePill.setVisibility(View.VISIBLE);
                    if (userInitiated || prefs.isAutoUpdateEnabled()) {
                        downloadAndInstallUpdate(info, userInitiated);
                    }
                } else if (userInitiated) {
                    Toast.makeText(this,
                            "You're up to date (v" + UpdateManager.getCurrentVersionName(this) + ")",
                            Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void downloadAndInstallUpdate(UpdateManager.ReleaseInfo info, boolean userInitiated) {
        if (updateInProgress) return;
        updateInProgress = true;
        updatePill.setText("Updating " + info.tagName + "…");
        updatePill.setVisibility(View.VISIBLE);
        if (userInitiated) {
            Toast.makeText(this, "Downloading " + info.tagName + "…", Toast.LENGTH_SHORT).show();
        }

        ioExecutor.execute(() -> {
            java.io.File apk = UpdateManager.downloadApkBlocking(
                    this,
                    info.apkUrl,
                    info.versionName,
                    pct -> handler.post(() -> {
                        if (!isFinishing() && !isDestroyed()) {
                            updatePill.setText("Updating " + pct + "%");
                        }
                    }));
            handler.post(() -> {
                updateInProgress = false;
                if (isFinishing() || isDestroyed()) return;
                if (apk == null || !apk.exists()) {
                    updatePill.setText("Update " + info.tagName);
                    if (userInitiated) {
                        Toast.makeText(this, "Update download failed", Toast.LENGTH_SHORT).show();
                    }
                    return;
                }

                boolean canSilent = UpdateManager.canInstallSilently(this);
                if (!userInitiated && canSilent) {
                    // Stage silently; installs automatically in background when user leaves Home
                    UpdateManager.stagePendingSilentUpdate(apk, info.tagName);
                    updatePill.setText("Update Ready");
                    updatePill.setVisibility(View.VISIBLE);
                    return;
                }

                if (!userInitiated && !UpdateManager.hasInstallPermission(this)) {
                    // Don't abruptly yank user into Settings on a background check;
                    // let them click the pill once to grant Unknown Sources.
                    updatePill.setText("Update " + info.tagName);
                    updatePill.setVisibility(View.VISIBLE);
                    return;
                }

                updatePill.setText("Installing…");
                if (userInitiated) {
                    Toast.makeText(this, "Installing " + info.tagName + "…", Toast.LENGTH_SHORT).show();
                }
                ioExecutor.execute(() -> {
                    try {
                        boolean committed = UpdateManager.installNow(this, apk, true);
                        handler.post(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            if (!committed) {
                                updatePill.setText("Update " + info.tagName);
                                Toast.makeText(this,
                                        "Allow 'Install unknown apps' for Home, then click Update once",
                                        Toast.LENGTH_LONG).show();
                            }
                        });
                    } catch (Exception e) {
                        handler.post(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            updatePill.setText("Update " + info.tagName);
                            Toast.makeText(this, "Update failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                        });
                    }
                });
            });
        });
    }

    private void refreshWeatherAsync(boolean forceLocationRefresh) {
        if (!prefs.isShowWeather()) return;
        ioExecutor.execute(() -> {
            WeatherManager.WeatherData data = WeatherManager.fetchBlocking(prefs, forceLocationRefresh);
            if (data != null) {
                handler.post(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    currentWeather = data;
                    applyWeatherUi();
                });
            }
        });
    }

    private void applyWeatherUi() {
        boolean show = prefs.isShowWeather();
        if (!show || currentWeather == null) {
            weatherBox.setVisibility(View.GONE);
            weatherEffectView.setEffectEnabled(false);
            return;
        }

        weatherBox.setVisibility(View.VISIBLE);
        weatherSymbolView.setText(currentWeather.getSymbol());
        weatherTempView.setText(currentWeather.formatTemp(prefs.isUseFahrenheit()));
        String detail = currentWeather.getLabel();
        if (!TextUtils.isEmpty(currentWeather.city)) {
            detail = detail + " · " + currentWeather.city;
        }
        weatherDetailView.setText(detail);

        boolean effects = prefs.isWeatherEffectsEnabled();
        weatherEffectView.setEffectEnabled(effects);
        if (effects) {
            weatherEffectView.setWeather(
                    currentWeather.condition, currentWeather.windy, currentWeather.cloudCoverPct);
        }
    }

    private RefractiveGlassDrawable createGlassCapsule(int toneColor) {
        return new RefractiveGlassDrawable(
                dp(99), dpF(1f), dpF(1.5f),
                0x9E0D0F16, 0xD4181D2B,
                toneColor, false);
    }

    private RefractiveGlassDrawable createDockItemDrawable(int toneColor) {
        return new RefractiveGlassDrawable(
                dp(99), dpF(1f), dpF(1.75f),
                0x00000000, 0xD4141824,
                toneColor, true);
    }

    private GradientDrawable createPillBackground() {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(99));
        return bg;
    }

    private void animateScale(View v, float target) {
        v.animate()
                .scaleX(target)
                .scaleY(target)
                .setDuration(300)
                .setInterpolator(moveInterpolator)
                .start();
    }

    /** Calm Image Accordion: focused hero gently swells & lifts while neighbors soften. */
    private void applyHeroAccordionFocus(int focusedIdx) {
        for (int i = 0; i < heroCardViews.size(); i++) {
            View card = heroCardViews.get(i);
            int d = Math.abs(i - focusedIdx);
            float targetScale = (d == 0) ? 1.045f : (d == 1 ? 0.982f : 0.968f);
            float targetLift = (d == 0) ? -dp(4) : 0f;
            float targetAlpha = (d == 0) ? 1.0f : (d == 1 ? 0.88f : 0.82f);
            card.animate()
                    .scaleX(targetScale)
                    .scaleY(targetScale)
                    .translationY(targetLift)
                    .alpha(targetAlpha)
                    .setDuration(340)
                    .setInterpolator(moveInterpolator)
                    .start();
        }
    }

    private void resetHeroAccordionIfUnfocused() {
        for (View card : heroCardViews) {
            if (card.hasFocus()) return;
        }
        for (View card : heroCardViews) {
            card.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .translationY(0f)
                    .alpha(1.0f)
                    .setDuration(320)
                    .setInterpolator(moveInterpolator)
                    .start();
        }
    }

    /** Calm Compact Magnifying Dock: focused tile gently swells & lifts with subtle neighbor falloff. */
    private void applyDockWaveFocus(int focusedIdx) {
        for (int i = 0; i < dockItemViews.size(); i++) {
            View item = dockItemViews.get(i);
            int d = Math.abs(i - focusedIdx);
            float targetScale = (d == 0) ? 1.08f : (d == 1 ? 1.025f : 0.99f);
            float targetLift = (d == 0) ? -dpF(3f) : (d == 1 ? -dpF(1f) : 0f);
            float targetAlpha = (d == 0) ? 1.0f : (d == 1 ? 0.94f : 0.86f);
            item.animate()
                    .scaleX(targetScale)
                    .scaleY(targetScale)
                    .translationY(targetLift)
                    .alpha(targetAlpha)
                    .setDuration(300)
                    .setInterpolator(moveInterpolator)
                    .start();
        }
    }

    private void resetDockWaveIfUnfocused() {
        for (View item : dockItemViews) {
            if (item.hasFocus()) return;
        }
        for (View item : dockItemViews) {
            item.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .translationY(0f)
                    .alpha(1.0f)
                    .setDuration(280)
                    .setInterpolator(moveInterpolator)
                    .start();
        }
    }

    /** GSAP CustomWiggle equivalent: crisp damped horizontal bump at row edges. */
    private void attachEdgeBump(View view, boolean isFirst, boolean isLast) {
        view.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (isFirst && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                triggerEdgeBump(v, -1f);
                return true;
            }
            if (isLast && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                triggerEdgeBump(v, 1f);
                return true;
            }
            return false;
        });
    }

    private void triggerEdgeBump(View v, float dir) {
        float px = dp(8) * dir;
        android.animation.ObjectAnimator.ofFloat(
                        v, View.TRANSLATION_X, 0f, px, -px * 0.65f, px * 0.35f, 0f)
                .setDuration(260)
                .start();
    }

    private void updateClock() {
        Locale locale = Locale.getDefault();
        int clockMode = prefs.getClockMode();
        boolean is24Hour = (clockMode == LauncherPrefs.CLOCK_24H)
                || (clockMode == LauncherPrefs.CLOCK_AUTO && DateFormat.is24HourFormat(this));
        if (timeFmt == null || !locale.equals(cachedLocale) || is24Hour != cached24Hour) {
            cachedLocale = locale;
            cached24Hour = is24Hour;
            timeFmt = new SimpleDateFormat(is24Hour ? "HH:mm" : "h:mm a", locale);
            dateFmt = new SimpleDateFormat("EEE, MMM d", locale);
        }
        Date now = new Date();
        clockView.setTimeText(timeFmt.format(now), clockInitialized);
        clockInitialized = true;
        dateView.setText(dateFmt.format(now).toUpperCase(locale));
        updateNightDim();
    }

    private void scheduleNextClockTick() {
        handler.removeCallbacks(clockTicker);
        long delayMs = 60000L - (System.currentTimeMillis() % 60000L) + 50L;
        handler.postDelayed(clockTicker, delayMs);
    }

    private void refreshVpnUi() {
        updateVpnUi(!activeVpnNetworks.isEmpty() || vpnTunnelUp);
    }

    private void checkVpnTunnelAsync() {
        ioExecutor.execute(() -> {
            boolean up = hasVpnTunnelInterface();
            handler.post(() -> {
                vpnTunnelUp = up;
                refreshVpnUi();
            });
        });
    }

    private static boolean hasVpnTunnelInterface() {
        try {
            java.util.Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            if (ifaces == null) return false;
            for (NetworkInterface ni : Collections.list(ifaces)) {
                String name = ni.getName();
                if (name == null || !ni.isUp()) continue;
                if ((name.startsWith("tun") || name.startsWith("ppp") || name.startsWith("wg")
                        || name.startsWith("ipsec") || name.startsWith("utun"))
                        && ni.getInetAddresses().hasMoreElements()) {
                    return true;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private void updateVpnUi(boolean active) {
        vpnActive = active;
        vpnDot.setTextColor(active ? 0xFF34D399 : 0xFFF87171);
        vpnLabel.setText(active ? "VPN ON" : "VPN OFF");
        vpnPillBg.setInsetRingColor(active ? 0x7234D399 : 0x66F87171);
    }

    private void refreshAppsAsync() {
        final List<DynamicBinding> snapshot = new ArrayList<>(dynamicBindings);
        ioExecutor.execute(() -> {
            PackageManager pm = getPackageManager();
            List<ResolvedAppInfo> results = new ArrayList<>(snapshot.size());
            for (DynamicBinding b : snapshot) {
                String resolvedPkg = b.candidatePkgs[0];
                boolean installed = false;
                for (String candidate : b.candidatePkgs) {
                    try {
                        pm.getPackageInfo(candidate, 0);
                        resolvedPkg = candidate;
                        installed = true;
                        break;
                    } catch (Exception ignored) {
                    }
                }
                String label = b.fallbackLabel;
                Drawable icon = null;
                if (installed) {
                    try {
                        CharSequence cs = pm.getApplicationLabel(pm.getApplicationInfo(resolvedPkg, 0));
                        if (cs != null && cs.length() > 0) {
                            label = cs.toString();
                        }
                    } catch (Exception ignored) {
                    }
                    try {
                        boolean preferBanner = !b.isUtility && !prefs.isPreferAppIcon(resolvedPkg);
                        icon = loadAppArtwork(pm, resolvedPkg, preferBanner);
                    } catch (Exception ignored) {
                    }
                }
                results.add(new ResolvedAppInfo(b, resolvedPkg, installed, label, icon));
            }
            handler.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                for (ResolvedAppInfo r : results) {
                    r.binding.resolvedPkg = r.resolvedPkg;
                    r.binding.labelView.setText(r.label);
                    if (!r.binding.isUtility && r.binding.iconWrap != null) {
                        if (isWideBanner(r.icon)) {
                            ViewGroup.LayoutParams wrapLp = r.binding.iconWrap.getLayoutParams();
                            wrapLp.width = dp(r.binding.compactHero ? 92 : 108);
                            wrapLp.height = dp(r.binding.compactHero ? 52 : 60);
                            r.binding.iconWrap.setLayoutParams(wrapLp);
                            r.binding.iconWrap.setPadding(0, 0, 0, 0);
                            applyRoundedClip(r.binding.iconWrap, dp(12));
                            FrameLayout.LayoutParams ivLp = new FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                            r.binding.iconView.setLayoutParams(ivLp);
                            r.binding.iconView.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        } else {
                            ViewGroup.LayoutParams wrapLp = r.binding.iconWrap.getLayoutParams();
                            wrapLp.width = dp(54);
                            wrapLp.height = dp(54);
                            r.binding.iconWrap.setLayoutParams(wrapLp);
                            r.binding.iconWrap.setPadding(dp(8), dp(8), dp(8), dp(8));
                            r.binding.iconWrap.setClipToOutline(false);
                            FrameLayout.LayoutParams ivLp = new FrameLayout.LayoutParams(dp(38), dp(38));
                            ivLp.gravity = Gravity.CENTER;
                            r.binding.iconView.setLayoutParams(ivLp);
                            r.binding.iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
                        }
                    }
                    r.binding.iconView.setImageDrawable(r.icon);
                    if (r.binding.isUtility && !r.installed) {
                        r.binding.containerView.setVisibility(View.GONE);
                    } else {
                        r.binding.containerView.setVisibility(View.VISIBLE);
                        r.binding.containerView.setAlpha(r.installed ? 1.0f : 0.45f);
                    }
                }
            });
        });
    }

    static Drawable loadAppArtwork(PackageManager pm, String pkg, boolean preferBanner) {
        ResolveInfo leanbackRi = resolveMainActivity(pm, pkg, Intent.CATEGORY_LEANBACK_LAUNCHER);
        ResolveInfo launcherRi = resolveMainActivity(pm, pkg, Intent.CATEGORY_LAUNCHER);
        ApplicationInfo appInfo = null;
        try {
            appInfo = pm.getApplicationInfo(pkg, 0);
        } catch (Exception ignored) {
        }

        if (preferBanner) {
            Drawable d = loadBannerOrLogo(pm, leanbackRi, appInfo);
            if (d != null) return d;
        }

        if (leanbackRi != null) {
            try {
                Drawable d = leanbackRi.loadIcon(pm);
                if (d != null) return d;
            } catch (Exception ignored) {
            }
        }
        if (launcherRi != null) {
            try {
                Drawable d = launcherRi.loadIcon(pm);
                if (d != null) return d;
            } catch (Exception ignored) {
            }
        }
        try {
            Drawable d = pm.getApplicationIcon(pkg);
            if (d != null) return d;
        } catch (Exception ignored) {
        }
        return loadBannerOrLogo(pm, leanbackRi, appInfo);
    }

    private static Drawable loadBannerOrLogo(PackageManager pm, ResolveInfo leanbackRi, ApplicationInfo appInfo) {
        if (leanbackRi != null && leanbackRi.activityInfo != null) {
            try {
                Drawable b = leanbackRi.activityInfo.loadBanner(pm);
                if (b != null) return b;
            } catch (Exception ignored) {
            }
        }
        if (appInfo != null) {
            try {
                Drawable b = appInfo.loadBanner(pm);
                if (b != null) return b;
            } catch (Exception ignored) {
            }
        }
        if (leanbackRi != null && leanbackRi.activityInfo != null) {
            try {
                Drawable l = leanbackRi.activityInfo.loadLogo(pm);
                if (l != null) return l;
            } catch (Exception ignored) {
            }
        }
        if (appInfo != null) {
            try {
                Drawable l = appInfo.loadLogo(pm);
                if (l != null) return l;
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private static ResolveInfo resolveMainActivity(PackageManager pm, String pkg, String category) {
        try {
            Intent intent = new Intent(Intent.ACTION_MAIN);
            intent.addCategory(category);
            intent.setPackage(pkg);
            List<ResolveInfo> list = pm.queryIntentActivities(intent, 0);
            if (list != null && !list.isEmpty()) {
                return list.get(0);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    static boolean isWideBanner(Drawable d) {
        if (d == null) return false;
        int w = d.getIntrinsicWidth();
        int h = d.getIntrinsicHeight();
        return w > 0 && h > 0 && w > h * 1.25f;
    }

    static void applyRoundedClip(View v, final int radiusPx) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        });
        v.setClipToOutline(true);
    }

    void launchPackage(String pkg, String name) {
        PackageManager pm = getPackageManager();
        Intent intent = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (intent == null) {
            intent = pm.getLaunchIntentForPackage(pkg);
        }
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                startActivity(intent);
                prefs.recordLaunch(pkg);
            } catch (Exception e) {
                Toast.makeText(this, "Could not launch " + name, Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(this, name + " is not installed", Toast.LENGTH_SHORT).show();
        }
    }

    void openAppInfo(String pkg) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", pkg, null));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception ignored) {
        }
    }

    private static int lighten(int color, float factor) {
        int r = Math.min(255, (int) (Color.red(color) * factor));
        int g = Math.min(255, (int) (Color.green(color) * factor));
        int b = Math.min(255, (int) (Color.blue(color) * factor));
        return Color.rgb(r, g, b);
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    private float dpF(float value) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics());
    }
}
