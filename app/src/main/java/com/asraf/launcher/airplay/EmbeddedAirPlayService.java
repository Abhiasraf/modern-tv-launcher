package com.asraf.launcher.airplay;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import android.view.Surface;

import com.asraf.launcher.LauncherPrefs;
import com.asraf.launcher.R;

import java.io.File;
import java.net.NetworkInterface;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.jqssun.airplay.bridge.LogListener;
import io.github.jqssun.airplay.bridge.NativeBridge;
import io.github.jqssun.airplay.bridge.RaopCallbackHandler;

/**
 * Always-hidden background AirPlay 2 receiver embedded directly in Modern TV Launcher.
 * Auto-launches AirPlayPlayerActivity on connect and auto-closes back to the launcher on disconnect.
 */
public final class EmbeddedAirPlayService extends Service implements RaopCallbackHandler, LogListener {

    private static final String TAG = "EmbeddedAirPlay";
    private static final String CHANNEL_ID = "modern_tv_airplay";
    private static final int NOTIF_ID = 7001;
    private static final int DEFAULT_PORT = 7000;

    public static final String ACTION_START = "com.asraf.launcher.airplay.START";
    public static final String ACTION_STOP = "com.asraf.launcher.airplay.STOP";
    public static final String ACTION_RESTART = "com.asraf.launcher.airplay.RESTART";
    public static final String ACTION_REFRESH_MDNS = "com.asraf.launcher.airplay.REFRESH_MDNS";

    private static volatile EmbeddedAirPlayService instance;
    private static volatile int lastVideoWidth = 1920;
    private static volatile int lastVideoHeight = 1080;

    private final SimpleAirPlayVideoDecoder videoDecoder = new SimpleAirPlayVideoDecoder();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicInteger connectionCount = new AtomicInteger(0);
    private final List<NsdManager.RegistrationListener> nsdListeners = new ArrayList<>();

    private long nativeHandle = 0L;
    private int activePort = DEFAULT_PORT;
    private boolean running = false;
    private boolean networkWasLost = false;
    private String lastKnownIp = "";
    private long lastMdnsRefreshMs = 0L;
    private volatile boolean videoPlaybackActive = false;
    private volatile boolean mirroringActive = false;
    private volatile boolean playerOpen = false;
    private volatile float clientVolumeDb = 0f;
    private PowerManager.WakeLock wakeLock;
    private WifiManager.MulticastLock multicastLock;
    private WifiManager.WifiLock wifiLock;
    private NsdManager nsdManager;
    private ConnectivityManager connectivityManager;
    private ConnectivityManager.NetworkCallback networkCallback;
    private BroadcastReceiver screenStateReceiver;

    private final Runnable debouncedMdnsRefresh = () -> {
        if (isScreenOn()) {
            refreshMdnsIfIdle("network/wake");
        }
    };
    private final Runnable delayedWakeStart = () -> {
        if (!isScreenOn()) return;
        LauncherPrefs prefs = new LauncherPrefs(EmbeddedAirPlayService.this);
        if (!prefs.isAirPlayEnabled()) return;
        String tvName = prefs.getTvName();
        promoteToForeground(tvName, true);
        if (!running) {
            Log.i(TAG, "TV powered on — starting AirPlay server");
            startServer(tvName);
        } else {
            refreshMdnsIfIdle("wake");
        }
    };
    private final Runnable delayedRegisterMdns = () -> {
        synchronized (EmbeddedAirPlayService.this) {
            if (running && nativeHandle != 0L) {
                registerNsdEntriesLocked();
            }
        }
    };

    private final Runnable closePlayerRunnable = () -> {
        if (!videoPlaybackActive && !mirroringActive) {
            playerOpen = false;
            Intent close = new Intent(AirPlayPlayerActivity.ACTION_CLOSE);
            close.setPackage(getPackageName());
            sendBroadcast(close);
        }
    };

    public static void ensureRunning(Context context) {
        LauncherPrefs prefs = new LauncherPrefs(context);
        if (!prefs.isAirPlayEnabled()) return;
        Intent i = new Intent(context, EmbeddedAirPlayService.class);
        i.setAction(ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(i);
            } else {
                context.startService(i);
            }
        } catch (Exception e) {
            Log.w(TAG, "Unable to start EmbeddedAirPlayService", e);
        }
    }

    public static void restart(Context context) {
        Intent i = new Intent(context, EmbeddedAirPlayService.class);
        i.setAction(ACTION_RESTART);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(i);
            } else {
                context.startService(i);
            }
        } catch (Exception e) {
            Log.w(TAG, "Unable to restart EmbeddedAirPlayService", e);
        }
    }

    public static void stop(Context context) {
        Intent i = new Intent(context, EmbeddedAirPlayService.class);
        i.setAction(ACTION_STOP);
        try {
            context.startService(i);
        } catch (Exception ignored) {}
    }

    public static void refreshDiscovery(Context context) {
        LauncherPrefs prefs = new LauncherPrefs(context);
        if (!prefs.isAirPlayEnabled()) return;
        Intent i = new Intent(context, EmbeddedAirPlayService.class);
        i.setAction(ACTION_REFRESH_MDNS);
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(i);
            } else {
                context.startService(i);
            }
        } catch (Exception e) {
            Log.w(TAG, "Unable to refresh AirPlay discovery", e);
        }
    }

    public static void attachMirrorSurface(Surface surface) {
        EmbeddedAirPlayService svc = instance;
        if (svc != null && surface != null) {
            svc.videoDecoder.setSurface(surface);
        }
    }

    public static void detachMirrorSurface(Surface surface) {
        EmbeddedAirPlayService svc = instance;
        if (svc != null && surface != null) {
            svc.videoDecoder.clearSurface(surface);
        }
    }

    public static void clearMirrorSurface() {
        EmbeddedAirPlayService svc = instance;
        if (svc != null) {
            svc.videoDecoder.resetSession();
        }
    }

    public static int getLastVideoWidth() {
        return lastVideoWidth;
    }

    public static int getLastVideoHeight() {
        return lastVideoHeight;
    }

    public static void updatePlaybackInfo(float position, float duration, float rate, boolean ready) {
        EmbeddedAirPlayService svc = instance;
        if (svc != null && svc.nativeHandle != 0L) {
            try {
                NativeBridge.INSTANCE.nativeUpdatePlaybackInfo(svc.nativeHandle, position, duration, rate, ready);
            } catch (Exception ignored) {}
        }
    }

    public static void notifyVideoPlaybackEnded() {
        EmbeddedAirPlayService svc = instance;
        if (svc != null) {
            svc.videoPlaybackActive = false;
            svc.scheduleCloseIfIdle();
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        createNotificationChannel();
        registerSystemMonitors();
    }

    private boolean isScreenOn() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        return pm == null || pm.isInteractive();
    }

    private void registerSystemMonitors() {
        // Turn AirPlay off when TV powers off/sleeps, and turn it back on when TV wakes up
        screenStateReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null) return;
                String action = intent.getAction();
                if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                    Log.i(TAG, "TV powered off — pausing AirPlay server until wake");
                    mainHandler.removeCallbacks(delayedWakeStart);
                    mainHandler.removeCallbacks(debouncedMdnsRefresh);
                    mainHandler.removeCallbacks(delayedRegisterMdns);
                    stopServer();
                    LauncherPrefs prefs = new LauncherPrefs(EmbeddedAirPlayService.this);
                    if (prefs.isAirPlayEnabled()) {
                        promoteToForeground(prefs.getTvName(), false);
                    }
                } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                    LauncherPrefs prefs = new LauncherPrefs(EmbeddedAirPlayService.this);
                    if (!prefs.isAirPlayEnabled()) return;
                    mainHandler.removeCallbacks(delayedWakeStart);
                    mainHandler.postDelayed(delayedWakeStart, 1200L);
                }
            }
        };
        try {
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(screenStateReceiver, f, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(screenStateReceiver, f);
            }
        } catch (Exception e) {
            Log.w(TAG, "Failed to register screenStateReceiver", e);
        }

        // Re-announce mDNS only when Wi-Fi/Ethernet actually reconnects after a drop or IP changes
        connectivityManager = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (connectivityManager != null) {
            networkCallback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onLost(Network network) {
                    networkWasLost = true;
                }

                @Override
                public void onAvailable(Network network) {
                    if (networkWasLost) {
                        networkWasLost = false;
                        if (isScreenOn()) {
                            scheduleMdnsRefresh(2000L);
                        }
                    }
                }

                @Override
                public void onLinkPropertiesChanged(Network network, LinkProperties linkProperties) {
                    String newIp = extractIpv4(linkProperties);
                    if (!newIp.isEmpty() && !lastKnownIp.isEmpty() && !newIp.equals(lastKnownIp)) {
                        lastKnownIp = newIp;
                        if (isScreenOn()) {
                            Log.i(TAG, "IP changed to " + newIp + ", restarting AirPlay");
                            mainHandler.postDelayed(() -> restart(EmbeddedAirPlayService.this), 1000L);
                        }
                    } else if (!newIp.isEmpty() && lastKnownIp.isEmpty()) {
                        lastKnownIp = newIp;
                    }
                }
            };
            try {
                NetworkRequest req = new NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                        .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                        .build();
                connectivityManager.registerNetworkCallback(req, networkCallback);
            } catch (Exception e) {
                Log.w(TAG, "Failed to register networkCallback", e);
            }
        }
    }

    private static String extractIpv4(LinkProperties lp) {
        if (lp == null) return "";
        try {
            for (android.net.LinkAddress la : lp.getLinkAddresses()) {
                if (la.getAddress() instanceof java.net.Inet4Address && !la.getAddress().isLoopbackAddress()) {
                    String host = la.getAddress().getHostAddress();
                    if (host != null) return host;
                }
            }
        } catch (Exception ignored) {}
        return "";
    }

    private void scheduleMdnsRefresh(long delayMs) {
        mainHandler.removeCallbacks(debouncedMdnsRefresh);
        mainHandler.postDelayed(debouncedMdnsRefresh, delayMs);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_START;
        LauncherPrefs prefs = new LauncherPrefs(this);

        if (ACTION_STOP.equals(action) || !prefs.isAirPlayEnabled()) {
            mainHandler.removeCallbacks(delayedWakeStart);
            stopServer();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }

        boolean screenOn = isScreenOn();
        promoteToForeground(prefs.getTvName(), screenOn);

        if (!screenOn) {
            // TV is currently off/sleeping; stay in standby until ACTION_SCREEN_ON fires
            if (running) {
                stopServer();
            }
            return START_STICKY;
        }

        if (ACTION_RESTART.equals(action)) {
            stopServer();
            startServer(prefs.getTvName());
        } else if (!running) {
            startServer(prefs.getTvName());
        } else if (ACTION_REFRESH_MDNS.equals(action)) {
            refreshMdnsIfIdle("resume");
        }
        return START_STICKY;
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    "AirPlay Receiver",
                    NotificationManager.IMPORTANCE_MIN
            );
            ch.setShowBadge(false);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private void promoteToForeground(String tvName, boolean active) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        Notification notif = b
                .setContentTitle(tvName)
                .setContentText(active ? "AirPlay ready" : "AirPlay paused (TV off)")
                .setSmallIcon(R.drawable.ic_launcher)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                            | ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIF_ID, notif);
        }
    }

    private synchronized void startServer(String tvName) {
        if (running) return;
        String effectiveName = (tvName == null || tvName.trim().isEmpty())
                ? LauncherPrefs.DEFAULT_TV_NAME : tvName.trim();
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "moderntv:airplay");
                wakeLock.acquire();
            }

            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                multicastLock = wm.createMulticastLock("moderntv_airplay_mdns");
                multicastLock.setReferenceCounted(false);
                multicastLock.acquire();
                @SuppressWarnings("deprecation")
                int wifiMode = (Build.VERSION.SDK_INT >= 29)
                        ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                        : WifiManager.WIFI_MODE_FULL_HIGH_PERF;
                wifiLock = wm.createWifiLock(wifiMode, "moderntv_airplay_wifi");
                wifiLock.setReferenceCounted(false);
                wifiLock.acquire();
            }

            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            int sampleRate = 0;
            int framesPerBurst = 0;
            if (am != null) {
                try { sampleRate = Integer.parseInt(am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)); } catch (Exception ignored) {}
                try { framesPerBurst = Integer.parseInt(am.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)); } catch (Exception ignored) {}
            }
            NativeBridge.INSTANCE.nativeSetDefaultStreamValues(sampleRate, framesPerBurst);

            byte[] hwAddr = getOrCreateHwAddr();
            String keyFile = new File(getFilesDir(), "airplay.pem").getAbsolutePath();
            nativeHandle = NativeBridge.INSTANCE.nativeInit(this, hwAddr, effectiveName, keyFile, true, false);
            if (nativeHandle == 0L) {
                Log.e(TAG, "nativeInit returned 0");
                stopServer();
                return;
            }

            // Configure native Oboe audio engine
            NativeBridge.INSTANCE.nativeServerAudioConfigure(
                    nativeHandle, 40, 95, 0, true, false, true, false, false
            );
            NativeBridge.INSTANCE.nativeServerAudioSetClientGain(nativeHandle, 1.0f);

            // Configure video/features
            NativeBridge.INSTANCE.nativeSetH265Enabled(nativeHandle, true);
            NativeBridge.INSTANCE.nativeSetCodecs(nativeHandle, false, true);
            NativeBridge.INSTANCE.nativeSetHlsEnabled(nativeHandle, true);
            NativeBridge.INSTANCE.nativeSetLang(nativeHandle, Locale.getDefault().toLanguageTag());
            NativeBridge.INSTANCE.nativeSetFeature(nativeHandle, NativeBridge.FT_MIRROR, true);
            NativeBridge.INSTANCE.nativeSetFeature(nativeHandle, NativeBridge.FT_AUDIO, true);
            NativeBridge.INSTANCE.nativeSetPlist(nativeHandle, "maxFPS", 60);
            NativeBridge.INSTANCE.nativeSetPlist(nativeHandle, "overscanned", 0);
            NativeBridge.INSTANCE.nativeSetDisplaySize(nativeHandle, 1920, 1080, 60);

            int port = NativeBridge.INSTANCE.nativeStart(nativeHandle, DEFAULT_PORT);
            if (port < 0) {
                Log.e(TAG, "nativeStart failed on port " + DEFAULT_PORT);
                stopServer();
                return;
            }
            activePort = port;

            // Advertise mDNS services (wait briefly if any previous unregister was just issued)
            nsdManager = (NsdManager) getSystemService(Context.NSD_SERVICE);
            registerNsdEntriesLocked();

            running = true;
            Log.i(TAG, "Embedded AirPlay started as '" + effectiveName + "' on port " + port);
        } catch (Throwable t) {
            Log.e(TAG, "Failed to start EmbeddedAirPlayService", t);
            stopServer();
        }
    }

    private synchronized void refreshMdnsIfIdle(String reason) {
        if (!running || nativeHandle == 0L) return;
        if (videoPlaybackActive || mirroringActive) return;
        long now = System.currentTimeMillis();
        if (now - lastMdnsRefreshMs < 20_000L) return;
        Log.i(TAG, "Refreshing AirPlay mDNS advertisement (" + reason + ")");
        unregisterNsdEntriesLocked();
        // NsdManager.unregisterService is asynchronous; wait 600ms before re-registering to avoid name/active collisions
        mainHandler.removeCallbacks(delayedRegisterMdns);
        mainHandler.postDelayed(delayedRegisterMdns, 600L);
    }

    private void unregisterNsdEntriesLocked() {
        if (nsdManager != null) {
            for (NsdManager.RegistrationListener l : nsdListeners) {
                try { nsdManager.unregisterService(l); } catch (Exception ignored) {}
            }
        }
        nsdListeners.clear();
    }

    private void registerNsdEntriesLocked() {
        if (nativeHandle == 0L) return;
        if (nsdManager == null) {
            nsdManager = (NsdManager) getSystemService(Context.NSD_SERVICE);
        }
        if (nsdManager == null) return;

        if (multicastLock != null && !multicastLock.isHeld()) {
            try { multicastLock.acquire(); } catch (Exception ignored) {}
        }

        Map<String, String> raopTxt = NativeBridge.INSTANCE.nativeGetRaopTxtRecords(nativeHandle);
        Map<String, String> airplayTxt = NativeBridge.INSTANCE.nativeGetAirplayTxtRecords(nativeHandle);
        String raopName = NativeBridge.INSTANCE.nativeGetRaopServiceName(nativeHandle);
        String serverName = NativeBridge.INSTANCE.nativeGetServerName(nativeHandle);

        if (raopName != null && raopTxt != null) {
            registerNsd(raopName, "_raop._tcp", activePort, raopTxt);
        }
        if (serverName != null && airplayTxt != null) {
            registerNsd(serverName, "_airplay._tcp", activePort, airplayTxt);
        }
        lastMdnsRefreshMs = System.currentTimeMillis();
    }

    private void registerNsd(String name, String type, int port, Map<String, String> txt) {
        try {
            NsdServiceInfo info = new NsdServiceInfo();
            info.setServiceName(name);
            info.setServiceType(type);
            info.setPort(port);
            for (Map.Entry<String, String> entry : txt.entrySet()) {
                info.setAttribute(entry.getKey(), entry.getValue());
            }
            NsdManager.RegistrationListener listener = new NsdManager.RegistrationListener() {
                @Override
                public void onServiceRegistered(NsdServiceInfo serviceInfo) {
                    Log.i(TAG, type + " registered: " + serviceInfo.getServiceName());
                }
                @Override
                public void onRegistrationFailed(NsdServiceInfo serviceInfo, int errorCode) {
                    Log.w(TAG, type + " registration failed: " + errorCode);
                }
                @Override
                public void onServiceUnregistered(NsdServiceInfo serviceInfo) {}
                @Override
                public void onUnregistrationFailed(NsdServiceInfo serviceInfo, int errorCode) {}
            };
            nsdManager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener);
            nsdListeners.add(listener);
        } catch (Exception e) {
            Log.w(TAG, "registerNsd error for " + type, e);
        }
    }

    private synchronized void stopServer() {
        boolean wasPlayerOpen = playerOpen;
        running = false;
        videoPlaybackActive = false;
        mirroringActive = false;
        playerOpen = false;
        connectionCount.set(0);
        mainHandler.removeCallbacks(closePlayerRunnable);
        if (wasPlayerOpen) {
            Intent close = new Intent(AirPlayPlayerActivity.ACTION_CLOSE);
            close.setPackage(getPackageName());
            sendBroadcast(close);
        }

        if (nsdManager != null) {
            for (NsdManager.RegistrationListener l : nsdListeners) {
                try { nsdManager.unregisterService(l); } catch (Exception ignored) {}
            }
            nsdListeners.clear();
        }
        if (nativeHandle != 0L) {
            try { NativeBridge.INSTANCE.nativeServerAudioStop(nativeHandle); } catch (Exception ignored) {}
            try { NativeBridge.INSTANCE.nativeStop(nativeHandle); } catch (Exception ignored) {}
            try { NativeBridge.INSTANCE.nativeDestroy(nativeHandle); } catch (Exception ignored) {}
            nativeHandle = 0L;
        }
        videoDecoder.resetSession();
        if (multicastLock != null) {
            try { if (multicastLock.isHeld()) multicastLock.release(); } catch (Exception ignored) {}
            multicastLock = null;
        }
        if (wifiLock != null) {
            try { if (wifiLock.isHeld()) wifiLock.release(); } catch (Exception ignored) {}
            wifiLock = null;
        }
        if (wakeLock != null) {
            try { if (wakeLock.isHeld()) wakeLock.release(); } catch (Exception ignored) {}
            wakeLock = null;
        }
    }

    private byte[] getOrCreateHwAddr() {
        try {
            for (NetworkInterface nif : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                String n = nif.getName();
                if ("wlan0".equals(n) || "eth0".equals(n)) {
                    byte[] mac = nif.getHardwareAddress();
                    if (mac != null && mac.length == 6) return mac;
                }
            }
        } catch (Exception ignored) {}

        LauncherPrefs prefs = new LauncherPrefs(this);
        String saved = prefs.getAirPlayMac();
        if (saved != null && saved.length() == 17) {
            try {
                String[] parts = saved.split(":");
                if (parts.length == 6) {
                    byte[] mac = new byte[6];
                    for (int i = 0; i < 6; i++) mac[i] = (byte) Integer.parseInt(parts[i], 16);
                    return mac;
                }
            } catch (Exception ignored) {}
        }
        byte[] mac = new byte[6];
        new SecureRandom().nextBytes(mac);
        mac[0] = (byte) ((mac[0] & 0xFE) | 0x02);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            if (i > 0) sb.append(':');
            sb.append(String.format(Locale.US, "%02X", mac[i] & 0xFF));
        }
        prefs.setAirPlayMac(sb.toString());
        return mac;
    }

    private void launchPlayer(String videoUrl, float startPos) {
        mainHandler.removeCallbacks(closePlayerRunnable);
        playerOpen = true;
        mainHandler.post(() -> {
            Intent i = new Intent(this, AirPlayPlayerActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            if (videoUrl != null) {
                i.putExtra(AirPlayPlayerActivity.EXTRA_URL, videoUrl);
                i.putExtra(AirPlayPlayerActivity.EXTRA_POSITION, startPos);
            }
            try {
                startActivity(i);
            } catch (Exception e) {
                Log.w(TAG, "Failed to launch AirPlayPlayerActivity", e);
            }
        });
    }

    private void scheduleCloseIfIdle() {
        mainHandler.removeCallbacks(closePlayerRunnable);
        mainHandler.postDelayed(closePlayerRunnable, 400L);
    }

    @Override
    public void onDestroy() {
        mainHandler.removeCallbacks(delayedWakeStart);
        mainHandler.removeCallbacks(debouncedMdnsRefresh);
        mainHandler.removeCallbacks(delayedRegisterMdns);
        if (screenStateReceiver != null) {
            try { unregisterReceiver(screenStateReceiver); } catch (Exception ignored) {}
            screenStateReceiver = null;
        }
        if (connectivityManager != null && networkCallback != null) {
            try { connectivityManager.unregisterNetworkCallback(networkCallback); } catch (Exception ignored) {}
            networkCallback = null;
        }
        stopServer();
        if (instance == this) instance = null;
        super.onDestroy();
    }

    // --- RaopCallbackHandler ---

    @Override
    public void onVideoData(byte[] data, long ntpTimeNs, boolean isH265) {
        if (!mirroringActive) {
            mirroringActive = true;
            if (!playerOpen) {
                launchPlayer(null, 0f);
            }
        }
        videoDecoder.feedFrame(data, ntpTimeNs, isH265);
    }

    @Override
    public void onAudioFormat(int ct, int spf, boolean usingScreen) {
        if (nativeHandle != 0L) {
            NativeBridge.INSTANCE.nativeServerAudioFormat(nativeHandle, ct, spf);
            NativeBridge.INSTANCE.nativeServerAudioStart(nativeHandle);
        }
    }

    @Override
    public void onVideoSize(float srcW, float srcH, float w, float h) {
        int iw = Math.round(w > 0 ? w : srcW);
        int ih = Math.round(h > 0 ? h : srcH);
        if (iw > 0 && ih > 0) {
            lastVideoWidth = iw;
            lastVideoHeight = ih;
            videoDecoder.setResolution(iw, ih);
            Intent i = new Intent(AirPlayPlayerActivity.ACTION_VIDEO_SIZE);
            i.setPackage(getPackageName());
            i.putExtra(AirPlayPlayerActivity.EXTRA_WIDTH, iw);
            i.putExtra(AirPlayPlayerActivity.EXTRA_HEIGHT, ih);
            sendBroadcast(i);
        }
    }

    @Override
    public void onClientVolume(float db) {
        clientVolumeDb = db;
        float gain = db <= -140f ? 0f : (float) Math.pow(10.0, Math.min(0f, db) / 20.0);
        if (nativeHandle != 0L) {
            NativeBridge.INSTANCE.nativeServerAudioSetClientGain(nativeHandle, gain);
        }
    }

    @Override
    public float onClientVolumeQuery() {
        return clientVolumeDb;
    }

    @Override
    public void onAudioTeardown() {
        if (nativeHandle != 0L) {
            NativeBridge.INSTANCE.nativeServerAudioStop(nativeHandle);
        }
    }

    @Override
    public void onConnectionInit() {
        int c = connectionCount.incrementAndGet();
        Log.i(TAG, "AirPlay sender connected (" + c + ")");
    }

    @Override
    public void onConnectionDestroy() {
        int c = Math.max(0, connectionCount.decrementAndGet());
        Log.i(TAG, "AirPlay sender disconnected (" + c + ")");
        if (c == 0) {
            mirroringActive = false;
            videoPlaybackActive = false;
            videoDecoder.resetSession();
            scheduleCloseIfIdle();
        }
    }

    @Override
    public void onConnectionReset(int reason) {
        mirroringActive = false;
        videoDecoder.resetSession();
        scheduleCloseIfIdle();
    }

    @Override
    public void onDisplayPin(String pin) {}

    @Override
    public void onMetadata(byte[] data) {}

    @Override
    public void onCoverArt(byte[] data) {}

    @Override
    public void onProgress(long start, long curr, long end) {}

    @Override
    public void onDacpId(String dacpId, String activeRemote) {}

    @Override
    public void onMirrorRunning(boolean running) {
        Log.i(TAG, "AirPlay mirroring running=" + running);
        mirroringActive = running;
        if (running) {
            launchPlayer(null, 0f);
        } else {
            videoDecoder.resetSession();
            scheduleCloseIfIdle();
        }
    }

    @Override
    public void onVideoPlay(String location, float startPositionSeconds) {
        Log.i(TAG, "AirPlay video play: " + location);
        videoPlaybackActive = true;
        launchPlayer(location, startPositionSeconds);
    }

    @Override
    public void onVideoScrub(float positionSeconds) {
        Intent i = new Intent(AirPlayPlayerActivity.ACTION_VIDEO_SCRUB);
        i.setPackage(getPackageName());
        i.putExtra(AirPlayPlayerActivity.EXTRA_POSITION, positionSeconds);
        sendBroadcast(i);
    }

    @Override
    public void onVideoRate(float rate) {
        Intent i = new Intent(AirPlayPlayerActivity.ACTION_VIDEO_RATE);
        i.setPackage(getPackageName());
        i.putExtra(AirPlayPlayerActivity.EXTRA_RATE, rate);
        sendBroadcast(i);
    }

    @Override
    public void onVideoStop() {
        videoPlaybackActive = false;
        Intent i = new Intent(AirPlayPlayerActivity.ACTION_VIDEO_STOP);
        i.setPackage(getPackageName());
        sendBroadcast(i);
        scheduleCloseIfIdle();
    }

    @Override
    public void onVideoSessionPoll() {}

    @Override
    public void onLog(String msg) {
        Log.d(TAG, msg);
    }
}
