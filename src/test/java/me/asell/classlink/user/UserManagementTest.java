package me.asell.classlink.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Map;
import me.asell.classlink.audit.AuditLog;
import me.asell.classlink.audit.AuditLogRepository;
import me.asell.classlink.support.IntegrationTest;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.TenantContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The owner manages staff and teacher accounts; deactivation is audited and takes effect at once. */
class UserManagementTest extends IntegrationTest {

    @Autowired
    AuditLogRepository auditLogRepository;

    String slug;
    Institute institute;
    Cookie owner;

    @BeforeEach
    void setUp() throws Exception {
        slug = uniqueSlug("users");
        institute = createInstitute(slug);
        owner = login(slug, ownerEmail(slug), PASSWORD);
    }

    @Test
    void ownerAddsStaffAndTeachersAndSeesThemListed() throws Exception {
        postAs(slug, owner, "/api/users", newUser("Kamala Staff", "kamala@x.lk", "STAFF"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("STAFF"))
                .andExpect(jsonPath("$.active").value(true));
        postAs(slug, owner, "/api/users", newUser("Sunil Teacher", "Sunil@X.lk", "TEACHER"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("sunil@x.lk"));

        getAs(slug, owner, "/api/users").andExpect(jsonPath("$.length()").value(3)); // + the owner
        getAs(slug, owner, "/api/users/teachers")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].fullName").value("Sunil Teacher"));
        login(slug, "kamala@x.lk", PASSWORD);
    }

    @Test
    void onlyStaffAndTeacherAccountsCanBeAddedOnTheStaffPage() throws Exception {
        postAs(slug, owner, "/api/users", newUser("Another Owner", "o2@x.lk", "OWNER"))
                .andExpect(status().isBadRequest());
        postAs(slug, owner, "/api/users", newUser("Dup", ownerEmail(slug), "STAFF"))
                .andExpect(status().isConflict());
    }

    @Test
    void staffAndTeachersCannotManageAccounts() throws Exception {
        createUser(institute, Role.STAFF, "staff@x.lk");
        Long teacherId = createUser(institute, Role.TEACHER, "teacher@x.lk");
        Cookie staff = login(slug, "staff@x.lk", PASSWORD);
        Cookie teacher = login(slug, "teacher@x.lk", PASSWORD);

        getAs(slug, staff, "/api/users").andExpect(status().isForbidden());
        postAs(slug, staff, "/api/users", newUser("X", "x@x.lk", "STAFF")).andExpect(status().isForbidden());
        putAs(slug, staff, "/api/users/" + teacherId + "/active", Map.of("active", false))
                .andExpect(status().isForbidden());
        getAs(slug, teacher, "/api/users/teachers").andExpect(status().isForbidden());
    }

    @Test
    void deactivatingAUserIsAuditedAndEndsTheirSession() throws Exception {
        Long teacherId = createUser(institute, Role.TEACHER, "teacher@x.lk");
        Cookie teacher = login(slug, "teacher@x.lk", PASSWORD);
        getAs(slug, teacher, "/api/auth/me").andExpect(status().isOk());

        putAs(slug, owner, "/api/users/" + teacherId + "/active", Map.of("active", false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        getAs(slug, teacher, "/api/auth/me").andExpect(status().isUnauthorized());
        List<AuditLog> log = TenantContext.runAs(institute.getId(),
                () -> auditLogRepository.findByEntityTypeAndEntityIdOrderByIdAsc("app_user", teacherId));
        assertThat(log).hasSize(1);
        assertThat(log.get(0).getAction()).isEqualTo("USER_DEACTIVATED");
        assertThat(log.get(0).getOldValue()).isEqualTo("{\"active\":true}");
        assertThat(log.get(0).getNewValue()).isEqualTo("{\"active\":false}");
        assertThat(log.get(0).getActorUserId()).isNotNull();
    }

    @Test
    void ownerCannotDeactivateThemselves() throws Exception {
        Long ownerId = idFrom(getAs(slug, owner, "/api/auth/me"), "$.id");
        putAs(slug, owner, "/api/users/" + ownerId + "/active", Map.of("active", false))
                .andExpect(status().isBadRequest());
    }

    @Test
    void resetPasswordLetsTheUserLogInWithTheNewOne() throws Exception {
        Long staffId = createUser(institute, Role.STAFF, "staff@x.lk");
        putAs(slug, owner, "/api/users/" + staffId + "/password", Map.of("newPassword", "new-password-1"))
                .andExpect(status().isNoContent());
        login(slug, "staff@x.lk", "new-password-1");
    }

    private static Map<String, Object> newUser(String name, String email, String role) {
        return Map.of("fullName", name, "email", email, "phone", "0771234567", "role", role, "password", PASSWORD);
    }
}
