package me.asell.classlink.tenant;

import java.util.Set;

/** Subdomains an institute may not take, because they look official or may be needed later. */
public final class ReservedSlugs {

    private static final Set<String> RESERVED = Set.of(
            "www", "api", "app", "admin", "administrator", "root", "mail", "email", "smtp",
            "ftp", "class", "classlink", "static", "assets", "cdn", "status", "help", "support",
            "docs", "blog", "dev", "test", "staging", "demo", "login", "signup", "account",
            // the demo institutes, created by demo/DemoDataService and not by sign-up
            "vertex", "prism");

    private ReservedSlugs() {
    }

    public static boolean isReserved(String slug) {
        return RESERVED.contains(slug);
    }
}
