package me.asell.classlink.tenant.dto;

import me.asell.classlink.tenant.Institute;

/** The institute details anyone may see (e.g. on the login page). showRank: may students see their rank? */
public record InstitutePublic(String slug, String name, boolean showRank) {

    public static InstitutePublic of(Institute institute) {
        return new InstitutePublic(institute.getSlug(), institute.getName(), institute.isShowRank());
    }
}
