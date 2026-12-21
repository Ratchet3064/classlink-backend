package me.asell.classlink.user.dto;

import me.asell.classlink.user.AppUser;
import me.asell.classlink.user.Role;

public record UserResponse(Long id, String fullName, String email, String phone, Role role, boolean active) {

    public static UserResponse of(AppUser user) {
        return new UserResponse(user.getId(), user.getFullName(), user.getEmail(), user.getPhone(),
                user.getRole(), user.isActive());
    }
}
