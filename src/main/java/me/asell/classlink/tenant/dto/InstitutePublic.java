package me.asell.classlink.tenant.dto;

import java.util.List;
import me.asell.classlink.demo.DemoLogins;
import me.asell.classlink.tenant.Institute;

/**
 * The institute details anyone may see (e.g. on the login page). showRank: may students see their rank?
 * For a demo institute also the public demo logins and their password; for any other: an empty list and null.
 */
public record InstitutePublic(String slug, String name, String studentCodePrefix, boolean showRank, boolean demo,
                              List<DemoLogins.Login> demoLogins, String demoPassword) {

    public static InstitutePublic of(Institute institute) {
        boolean demo = institute.isDemo();
        return new InstitutePublic(institute.getSlug(), institute.getName(), institute.getStudentCodePrefix(),
                institute.isShowRank(), demo,
                demo ? DemoLogins.forSlug(institute.getSlug()) : List.of(),
                demo ? DemoLogins.PASSWORD : null);
    }
}
