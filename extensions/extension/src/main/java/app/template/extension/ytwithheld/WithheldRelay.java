package app.template.extension.ytwithheld;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Rewrites YouTube Innertube API request URLs so they go through the user's own
 * relay (for example a Cloudflare Worker they deploy themselves) instead of
 * directly to Google. The relay then fetches the original host from its own
 * country, so channels and videos withheld in the user's country are served.
 *
 * Only API hosts are rewritten. Video streaming (googlevideo) and images stay
 * direct, so no video traffic passes through the relay.
 *
 * The relay URL option stays empty by default at patch time. No relay is
 * bundled: routing other people's traffic through someone else's server would
 * violate their privacy, so every user supplies their own.
 *
 * Settings can be changed at runtime inside YouTube Settings without
 * repatching; changes are persisted in SharedPreferences and take effect
 * immediately for new requests (with an optional Restart button for a clean
 * reload).
 */
public final class WithheldRelay {

    private static final String TAG = "YTWithheld";

    private static final String PREFS_NAME = "yt_withheld_prefs";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_RELAY_URL = "relay_url";
    private static final String KEY_BYPASS_OFFLINE = "bypass_offline";
    private static final String KEY_BYPASS_PLAYER = "bypass_player";

    private static final int MAX_LOG_ENTRIES = 12;

    private static final Object LOCK = new Object();
    private static final ArrayDeque<String> RECENT_LOG = new ArrayDeque<>(MAX_LOG_ENTRIES);

    private static volatile Context appContext;
    private static volatile boolean prefsLoaded;

    private static volatile boolean enabled;
    private static volatile String relayUrl = "";
    private static volatile boolean bypassOffline = true;
    private static volatile boolean bypassPlayer = false;
    private static volatile boolean loggedFirstRewrite;

    private WithheldRelay() {
    }

    /** Replaced at patch time with the relay URL from the patch options. */
    public static String getRelayUrl() {
        return "";
    }

    /** Called from Application.onCreate() and WithheldSettingsActivity.onCreate(). */
    public static void init(Context context) {
        if (context == null) {
            return;
        }
        Context app = context.getApplicationContext();
        if (app == null) {
            app = context;
        }
        synchronized (LOCK) {
            appContext = app;
            if (!prefsLoaded) {
                loadPrefsLocked(app);
            }
        }
    }

    private static void ensureLoaded() {
        if (prefsLoaded) {
            return;
        }
        Context ctx = appContext;
        if (ctx == null) {
            ctx = findApplicationContext();
            if (ctx != null) {
                appContext = ctx;
            }
        }
        if (ctx == null) {
            return;
        }
        synchronized (LOCK) {
            if (!prefsLoaded) {
                loadPrefsLocked(ctx);
            }
        }
    }

    private static Context findApplicationContext() {
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Method method = at.getMethod("currentApplication");
            Object result = method.invoke(null);
            if (result instanceof Context) {
                return (Context) result;
            }
        } catch (Throwable ignored) {
            // Early boot or restricted reflection; caller falls back to patch default.
        }
        return null;
    }

    private static void loadPrefsLocked(Context context) {
        try {
            String patchDefault = getPatchDefaultUrl();
            SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            enabled = sp.getBoolean(KEY_ENABLED, !patchDefault.isEmpty());
            relayUrl = sp.contains(KEY_RELAY_URL)
                    ? normalizeUrl(sp.getString(KEY_RELAY_URL, ""))
                    : patchDefault;
            bypassOffline = sp.getBoolean(KEY_BYPASS_OFFLINE, true);
            bypassPlayer = sp.getBoolean(KEY_BYPASS_PLAYER, false);
            prefsLoaded = true;
        } catch (Throwable t) {
            Log.w(TAG, "Failed to load preferences, using patch default", t);
            String patchDefault = getPatchDefaultUrl();
            enabled = !patchDefault.isEmpty();
            relayUrl = patchDefault;
            bypassOffline = true;
            bypassPlayer = false;
        }
    }

    public static String getPatchDefaultUrl() {
        return normalizeUrl(getRelayUrl());
    }

    public static String normalizeUrl(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()
                || trimmed.equalsIgnoreCase("NONE")
                || trimmed.equalsIgnoreCase("OFF")) {
            return "";
        }
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    /**
     * Validates a user-entered relay URL. Empty is valid (disables relaying).
     * Non-empty URLs must use HTTPS and contain a non-empty host with no spaces.
     */
    public static boolean isValidRelayUrl(String raw) {
        String normalized = normalizeUrl(raw);
        if (normalized.isEmpty()) {
            return true;
        }
        String lower = normalized.toLowerCase(Locale.US);
        if (!lower.startsWith("https://")) {
            return false;
        }
        String rest = normalized.substring("https://".length());
        int slash = rest.indexOf('/');
        String host = slash < 0 ? rest : rest.substring(0, slash);
        if (host.isEmpty()) {
            return false;
        }
        for (int i = 0; i < normalized.length(); i++) {
            if (Character.isWhitespace(normalized.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    public static boolean isEnabled(Context context) {
        init(context);
        ensureLoaded();
        if (!prefsLoaded) {
            return !getPatchDefaultUrl().isEmpty();
        }
        return enabled;
    }

    public static String getEffectiveRelayUrl(Context context) {
        init(context);
        ensureLoaded();
        if (!prefsLoaded) {
            return getPatchDefaultUrl();
        }
        return relayUrl;
    }

    public static boolean isBypassOffline(Context context) {
        init(context);
        ensureLoaded();
        return bypassOffline;
    }

    public static boolean isBypassPlayer(Context context) {
        init(context);
        ensureLoaded();
        return bypassPlayer;
    }

    /** Saves settings synchronously so an immediate process restart keeps them. */
    public static boolean saveSettings(
            Context context,
            boolean newEnabled,
            String newRelayUrl,
            boolean newBypassOffline,
            boolean newBypassPlayer
    ) {
        String normalized = normalizeUrl(newRelayUrl);
        synchronized (LOCK) {
            enabled = newEnabled;
            relayUrl = normalized;
            bypassOffline = newBypassOffline;
            bypassPlayer = newBypassPlayer;
            loggedFirstRewrite = false;
            prefsLoaded = true;
            if (context != null) {
                Context app = context.getApplicationContext();
                appContext = app != null ? app : context;
                SharedPreferences sp = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                return sp.edit()
                        .putBoolean(KEY_ENABLED, newEnabled)
                        .putString(KEY_RELAY_URL, normalized)
                        .putBoolean(KEY_BYPASS_OFFLINE, newBypassOffline)
                        .putBoolean(KEY_BYPASS_PLAYER, newBypassPlayer)
                        .commit();
            }
            return false;
        }
    }

    /** Clears user overrides and reverts to the URL baked in at patch time. */
    public static boolean resetToPatchDefault(Context context) {
        String patchDefault = getPatchDefaultUrl();
        synchronized (LOCK) {
            enabled = !patchDefault.isEmpty();
            relayUrl = patchDefault;
            bypassOffline = true;
            bypassPlayer = false;
            loggedFirstRewrite = false;
            prefsLoaded = true;
            if (context != null) {
                Context app = context.getApplicationContext();
                appContext = app != null ? app : context;
                SharedPreferences sp = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                return sp.edit().clear().commit();
            }
            return false;
        }
    }

    public static List<String> getRecentLogSnapshot() {
        synchronized (RECENT_LOG) {
            return new ArrayList<>(RECENT_LOG);
        }
    }

    public static void clearRecentLog() {
        synchronized (RECENT_LOG) {
            RECENT_LOG.clear();
        }
    }

    private static void recordLog(String action, String host, String path) {
        // Host and path only: never store query strings, keys, tokens, or headers.
        String entry = action + "  " + host + path;
        synchronized (RECENT_LOG) {
            if (RECENT_LOG.size() >= MAX_LOG_ENTRIES) {
                RECENT_LOG.removeLast();
            }
            RECENT_LOG.addFirst(entry);
        }
    }

    /**
     * Called from the Cronet request builder constructor with the original
     * request URL. Returns the URL the request should actually use.
     */
    public static String rewriteUrl(String url) {
        try {
            if (url == null) {
                return null;
            }
            ensureLoaded();

            boolean activeEnabled;
            String base;
            boolean skipOffline;
            boolean skipPlayer;
            if (prefsLoaded) {
                activeEnabled = enabled;
                base = relayUrl;
                skipOffline = bypassOffline;
                skipPlayer = bypassPlayer;
            } else {
                base = getPatchDefaultUrl();
                activeEnabled = !base.isEmpty();
                skipOffline = true;
                skipPlayer = false;
            }

            int schemeEnd = url.indexOf("://");
            if (schemeEnd < 0) {
                return url;
            }
            int hostStart = schemeEnd + 3;
            int pathStart = url.indexOf('/', hostStart);
            String host = pathStart < 0
                    ? url.substring(hostStart)
                    : url.substring(hostStart, pathStart);
            String pathAndQuery = pathStart < 0 ? "/" : url.substring(pathStart);
            String path = pathAndQuery;
            int queryStart = path.indexOf('?');
            if (queryStart >= 0) {
                path = path.substring(0, queryStart);
            }

            if (path.startsWith("/__yt_relay__/")) {
                return url;
            }

            if (!isRelayedHost(host, path)) {
                return url;
            }

            if (!activeEnabled || base == null || base.isEmpty()) {
                recordLog("DIRECT (off)", host, path);
                return url;
            }

            if (skipOffline && isOfflinePath(path)) {
                recordLog("DIRECT (offline)", host, path);
                return url;
            }

            if (skipPlayer && isPlayerPath(path)) {
                recordLog("DIRECT (player)", host, path);
                return url;
            }

            String rewritten = base + "/__yt_relay__/" + host + pathAndQuery;

            if (!loggedFirstRewrite) {
                loggedFirstRewrite = true;
                // Host and path only: the query can carry keys and tokens.
                Log.i(TAG, "relay active, first rewritten request: " + host + path);
            }
            recordLog("RELAY", host, path);
            return rewritten;
        } catch (Throwable t) {
            Log.w(TAG, "rewriteUrl failed, using original URL", t);
            return url;
        }
    }

    private static boolean isRelayedHost(String host, String path) {
        switch (host) {
            case "youtubei.googleapis.com":
            case "youtube.googleapis.com":
                return true;
            case "www.youtube.com":
            case "m.youtube.com":
                // Only the Innertube API paths, not web pages.
                return path.startsWith("/youtubei/");
            default:
                return false;
        }
    }

    private static boolean isOfflinePath(String path) {
        String p = path.toLowerCase(Locale.US);
        return p.startsWith("/youtubei/v1/offline")
                || p.contains("/offline/")
                || p.endsWith("/offline")
                || p.contains("download_action");
    }

    private static boolean isPlayerPath(String path) {
        String p = path.toLowerCase(Locale.US);
        return p.startsWith("/youtubei/v1/player");
    }
}
