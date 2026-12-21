package me.asell.classlink.user.dto;

import me.asell.classlink.user.AppUser;

/** Just enough to show a person in a list or a drop-down (e.g. a class's teacher). */
public record UserSummary(Long id, String fullName) {

    public static UserSummary of(AppUser user) {
        return user == null ? null : new UserSummary(user.getId(), user.getFullName());
    }
}
