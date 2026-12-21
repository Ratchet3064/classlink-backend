package me.asell.classlink.tenant;

import java.util.function.Supplier;

/**
 * Holds the current institute id for the request being handled.
 *
 * A ThreadLocal is a variable with a separate value per thread. Each HTTP request runs on its
 * own thread, so TenantFilter can set the id at the start of a request and every class that
 * runs during that request (including Hibernate) can read it, without passing it around.
 * It MUST be cleared at the end of the request, because threads are reused for later requests.
 */
public final class TenantContext {

    private static final ThreadLocal<Long> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    /** The current institute id, or null on the platform site (no institute). */
    public static Long get() {
        return CURRENT.get();
    }

    public static void set(Long instituteId) {
        CURRENT.set(instituteId);
    }

    public static void clear() {
        CURRENT.remove();
    }

    /**
     * Runs some work as if the request belonged to the given institute, then restores the
     * previous value. Used by sign-up (create the owner inside the new institute) and tests.
     */
    public static <T> T runAs(Long instituteId, Supplier<T> work) {
        Long previous = CURRENT.get();
        CURRENT.set(instituteId);
        try {
            return work.get();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }
}
