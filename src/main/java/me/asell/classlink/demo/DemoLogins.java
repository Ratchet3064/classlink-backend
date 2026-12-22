package me.asell.classlink.demo;

import java.util.List;

/**
 * The public demo logins, shown on the demo institutes' login page and in the README.
 * Not secrets: anyone may use them. The data behind them is rebuilt every night.
 */
public final class DemoLogins {

    /** One password for every demo account (8+ characters, like any password). */
    public static final String PASSWORD = "classlink-demo";

    public record Login(String role, String label, String login) {
    }

    private DemoLogins() {
    }

    /** The buttons for one demo institute, or an empty list for any other slug. */
    public static List<Login> forSlug(String slug) {
        return switch (slug) {
            case DemoDataService.VERTEX_SLUG -> List.of(
                    new Login("OWNER", "Owner", "owner@vertex.example"),
                    new Login("STAFF", "Office", "office@vertex.example"),
                    new Login("TEACHER", "Teacher", "teacher@vertex.example"),
                    new Login("STUDENT", "Student", "VA-00001"),
                    new Login("PARENT", "Parent", "parent@vertex.example"));
            case DemoDataService.PRISM_SLUG -> List.of(
                    new Login("OWNER", "Owner", "owner@prism.example"),
                    new Login("TEACHER", "Teacher", "teacher@prism.example"),
                    new Login("STUDENT", "Student", "PT-00001"),
                    new Login("PARENT", "Parent", "parent@prism.example"));
            default -> List.of();
        };
    }
}
