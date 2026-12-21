package me.asell.classlink.user;

/**
 * What a user may do inside their institute. Checked with @PreAuthorize, e.g.
 * {@code @PreAuthorize("hasAnyRole('OWNER','STAFF')")}. Spring adds the "ROLE_" prefix.
 */
public enum Role {
    OWNER,
    STAFF,
    TEACHER,
    STUDENT,
    PARENT;

    /** The name Spring Security uses for this role, e.g. ROLE_OWNER. */
    public String authority() {
        return "ROLE_" + name();
    }
}
