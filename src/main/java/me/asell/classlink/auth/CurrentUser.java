package me.asell.classlink.auth;

import me.asell.classlink.user.Role;

/**
 * The logged-in user for the current request. Controllers get it with
 * {@code @AuthenticationPrincipal CurrentUser user}.
 */
public record CurrentUser(Long id, Long instituteId, Role role, String fullName) {
}
