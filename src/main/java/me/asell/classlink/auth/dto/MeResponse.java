package me.asell.classlink.auth.dto;

import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.dto.InstitutePublic;
import me.asell.classlink.user.AppUser;
import me.asell.classlink.user.Role;

/** Who is logged in, returned by login and GET /api/auth/me. */
public record MeResponse(Long id, String fullName, String email, Role role, InstitutePublic institute) {

    public static MeResponse of(AppUser user, Institute institute) {
        return new MeResponse(user.getId(), user.getFullName(), user.getEmail(), user.getRole(),
                InstitutePublic.of(institute));
    }
}
