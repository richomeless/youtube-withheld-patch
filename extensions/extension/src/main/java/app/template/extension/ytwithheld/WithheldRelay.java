package app.template.extension.ytwithheld;

import android.util.Log;

/**
 * Rewrites YouTube Innertube API request URLs so they go through the user's own
 * relay (for example a Cloudflare Worker they deploy themselves) instead of
 * directly to Google. The relay then fetches the original host from its own
 * country, so channels and videos withheld in the user's country are served.
 *
 * Only API hosts are rewritten. Video streaming (googlevideo) and images stay
 * direct, so no video traffic passes through the relay.
 *
 * The relay URL is baked in at patch time by the patch option; the default
 * empty value disables rewriting completely. No relay is bundled: routing
 * other people's traffic through someone else's server would violate their
 * privacy, so every user supplies their own.
 */
public final class WithheldRelay {

    private static final String TAG = "YTWithheld";

    private WithheldRelay() {
    }

    /** Replaced at patch time with the relay URL from the patch options. */
    public static String getRelayUrl() {
        return "";
    }

    private static volatile boolean loggedFirstRewrite;

    /**
     * Called from the Cronet request builder constructor with the original
     * request URL. Returns the URL the request should actually use.
     */
    public static String rewriteUrl(String url) {
        try {
            String relay = getRelayUrl();
            if (relay == null || relay.trim().isEmpty() || url == null) {
                return url;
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

            if (!isRelayedHost(host, path)) {
                return url;
            }

            String base = relay.trim();
            while (base.endsWith("/")) {
                base = base.substring(0, base.length() - 1);
            }
            String rewritten = base + "/__yt_relay__/" + host + pathAndQuery;

            if (!loggedFirstRewrite) {
                loggedFirstRewrite = true;
                // Host and path only: the query can carry keys and tokens.
                Log.i(TAG, "relay active, first rewritten request: " + host + path);
            }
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
}
