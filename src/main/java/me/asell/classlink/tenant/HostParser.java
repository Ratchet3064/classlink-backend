package me.asell.classlink.tenant;

import java.util.Locale;

/**
 * Works out what a host name points to. Examples with base domain "class.asell.me":
 *   class.asell.me        -> PLATFORM            (landing page + institute sign-up)
 *   royal.class.asell.me  -> INSTITUTE "royal"
 *   a.b.class.asell.me    -> UNKNOWN             (only one level of subdomain)
 *   example.com           -> UNKNOWN
 * In dev the base domain is "localhost", so royal.localhost -> INSTITUTE "royal".
 */
public final class HostParser {

    public enum Kind { PLATFORM, INSTITUTE, UNKNOWN }

    /** slug is only set when kind is INSTITUTE. */
    public record Host(Kind kind, String slug) {
    }

    private HostParser() {
    }

    /** @param serverName the host without port, e.g. from request.getServerName() */
    public static Host parse(String serverName, String baseDomain) {
        if (serverName == null || serverName.isBlank()) {
            return new Host(Kind.UNKNOWN, null);
        }
        String host = serverName.toLowerCase(Locale.ROOT);
        String base = baseDomain.toLowerCase(Locale.ROOT);

        if (host.equals(base)) {
            return new Host(Kind.PLATFORM, null);
        }
        String suffix = "." + base;
        if (host.endsWith(suffix)) {
            String slug = host.substring(0, host.length() - suffix.length());
            if (!slug.isEmpty() && !slug.contains(".")) {
                return new Host(Kind.INSTITUTE, slug);
            }
        }
        return new Host(Kind.UNKNOWN, null);
    }
}
