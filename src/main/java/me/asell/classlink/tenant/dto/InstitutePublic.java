package me.asell.classlink.tenant.dto;

import me.asell.classlink.tenant.Institute;

/** The institute details anyone may see (e.g. on the login page). */
public record InstitutePublic(String slug, String name) {

    public static InstitutePublic of(Institute institute) {
        return new InstitutePublic(institute.getSlug(), institute.getName());
    }
}
