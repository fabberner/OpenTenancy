package org.opentenancy.app;

import java.net.URI;
import java.util.Collection;
import java.util.Locale;

/**
 * Where a navigation of the app's window goes (requirement 120): the saved installations and their logins stay in the
 * app, other web addresses, mailto:, tel: and geo: open in the system, everything else is blocked. The same rule as the
 * start page (src/navigation.ts) and the desktop app; the tests share their cases.
 */
public final class NavigationRules {

    public enum Target { APP, EXTERNAL, BLOCKED }

    private NavigationRules() {
    }

    /**
     * @param url the address the window wants to load
     * @param allowedOrigins origins of the installations and their logins, e.g. {@code https://nas.local:8443}
     */
    public static Target classify(String url, Collection<String> allowedOrigins) {
        URI uri;
        try {
            uri = new URI(url);
        } catch (Exception e) {
            return Target.BLOCKED;
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        switch (scheme) {
            case "mailto", "tel", "geo" -> {
                return Target.EXTERNAL;
            }
            case "http", "https" -> {
                String origin = originOf(uri);
                return origin != null && allowedOrigins.contains(origin) ? Target.APP : Target.EXTERNAL;
            }
            default -> {
                return Target.BLOCKED;
            }
        }
    }

    /** scheme://host[:port], without the default port, as browsers write an origin. */
    static String originOf(URI uri) {
        if (uri.getHost() == null || uri.getRawUserInfo() != null) {
            return null;
        }
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        int port = uri.getPort();
        boolean defaultPort = port == -1 || ("https".equals(scheme) && port == 443) || ("http".equals(scheme) && port == 80);
        return scheme + "://" + uri.getHost().toLowerCase(Locale.ROOT) + (defaultPort ? "" : ":" + port);
    }
}
