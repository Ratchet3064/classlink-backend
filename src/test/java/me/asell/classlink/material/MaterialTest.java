package me.asell.classlink.material;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import me.asell.classlink.support.IntegrationTest;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.TenantContext;
import me.asell.classlink.user.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/** Uploading, who may download, the file-type check and the size limit. Files go to target/test-uploads. */
class MaterialTest extends IntegrationTest {

    /** The first bytes of a real PDF, and some text after them. */
    static final byte[] PDF = "%PDF-1.7\nnotes for unit 3".getBytes(StandardCharsets.US_ASCII);

    @Autowired
    FileStorage fileStorage;

    @Autowired
    MaterialRepository materialRepository;

    String slug;
    Institute institute;
    Cookie owner;
    Cookie teacher;
    Long course;
    Long otherCourse;

    @BeforeEach
    void setUp() throws Exception {
        slug = uniqueSlug("file");
        institute = createInstitute(slug);
        owner = login(slug, ownerEmail(slug), PASSWORD);
        Long teacherId = createUser(institute, Role.TEACHER, "teacher@x.lk");
        teacher = login(slug, "teacher@x.lk", PASSWORD);
        course = createCourse(slug, owner, "Physics", teacherId, null);
        otherCourse = createCourse(slug, owner, "Chemistry", createUser(institute, Role.TEACHER, "t2@x.lk"), null);
    }

    @Test
    void anUploadedFileDownloadsUnchanged() throws Exception {
        Long id = idFrom(upload(teacher, course, "Unit 3 notes", "C:\\Users\\me\\notes.pdf", PDF)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value("notes.pdf"))
                .andExpect(jsonPath("$.contentType").value("application/pdf")), "$.id");

        byte[] downloaded = getAs(slug, teacher, "/api/materials/" + id + "/file")
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"))
                .andExpect(header().string("Content-Disposition", startsWith("attachment;")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(downloaded).isEqualTo(PDF);
        getAs(slug, teacher, "/api/courses/" + course + "/materials")
                .andExpect(jsonPath("$[0].title").value("Unit 3 notes"));
    }

    @Test
    void onlyPdfJpegAndPngAreAcceptedWhateverTheName() throws Exception {
        upload(teacher, course, "Fake", "virus.pdf", "MZ this is not a pdf".getBytes(StandardCharsets.US_ASCII))
                .andExpect(status().isBadRequest());
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3};
        upload(teacher, course, "Diagram", "diagram.pdf", png)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contentType").value("image/png")); // from the bytes, not the name
        upload(teacher, course, " ", "notes.pdf", PDF).andExpect(status().isBadRequest());
    }

    @Test
    void filesOver20MbAreRefused() throws Exception {
        byte[] big = new byte[(int) MaterialService.MAX_BYTES + 1];
        System.arraycopy(PDF, 0, big, 0, PDF.length);
        upload(teacher, course, "Too big", "big.pdf", big).andExpect(status().isPayloadTooLarge());
        List<Material> stored = TenantContext.runAs(institute.getId(), materialRepository::findAll);
        assertThat(stored).isEmpty();
    }

    @Test
    void studentsAndParentsReachOnlyTheirOwnClassesFiles() throws Exception {
        Long id = idFrom(upload(teacher, course, "Notes", "notes.pdf", PDF), "$.id");
        enrolled("Kasun", course, createUser(institute, Role.PARENT, "p1@x.lk")); // TS-00001
        enrolled("Nimal", otherCourse, createUser(institute, Role.PARENT, "p2@x.lk")); // TS-00002
        createUser(institute, Role.STAFF, "staff@x.lk");
        Cookie staff = login(slug, "staff@x.lk", PASSWORD);
        Cookie otherTeacher = login(slug, "t2@x.lk", PASSWORD);

        for (String member : new String[] {"TS-00001", "p1@x.lk"}) {
            Cookie c = login(slug, member, PASSWORD);
            getAs(slug, c, "/api/materials/" + id + "/file").andExpect(status().isOk());
            getAs(slug, c, "/api/materials/mine")
                    .andExpect(jsonPath("$[0].courseName").value("Physics"))
                    .andExpect(jsonPath("$[0].materials[0].id").value(id));
        }
        for (String outsider : new String[] {"TS-00002", "p2@x.lk"}) {
            Cookie c = login(slug, outsider, PASSWORD);
            getAs(slug, c, "/api/materials/" + id + "/file").andExpect(status().isForbidden());
            getAs(slug, c, "/api/courses/" + course + "/materials").andExpect(status().isForbidden());
        }
        getAs(slug, staff, "/api/materials/" + id + "/file").andExpect(status().isOk());
        upload(staff, course, "Notes", "notes.pdf", PDF).andExpect(status().isForbidden());
        getAs(slug, otherTeacher, "/api/materials/" + id + "/file").andExpect(status().isForbidden());
        upload(otherTeacher, course, "Notes", "notes.pdf", PDF).andExpect(status().isForbidden());
        deleteAs(slug, otherTeacher, "/api/materials/" + id).andExpect(status().isForbidden());
    }

    @Test
    void deletingRemovesTheFile() throws Exception {
        Long id = idFrom(upload(owner, course, "Notes", "notes.pdf", PDF), "$.id");
        Material material = TenantContext.runAs(institute.getId(), () -> materialRepository.findById(id)).orElseThrow();
        Path file = fileStorage.path(institute.getId(), material.getStorageKey());
        assertThat(Files.exists(file)).isTrue();

        deleteAs(slug, teacher, "/api/materials/" + id).andExpect(status().isNoContent());

        assertThat(Files.exists(file)).isFalse();
        getAs(slug, teacher, "/api/materials/" + id + "/file").andExpect(status().isNotFound());
    }

    // ---- Helpers ----

    private ResultActions upload(Cookie user, Long courseId, String title, String fileName, byte[] bytes)
            throws Exception {
        return mockMvc.perform(multipart("/api/courses/" + courseId + "/materials")
                .file(new MockMultipartFile("file", fileName, "application/pdf", bytes))
                .param("title", title)
                .with(host(slug + ".localhost")).with(xsrf()).cookie(user));
    }

    private void enrolled(String name, Long courseId, Long parentId) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("student", studentDetails(name),
                "login", Map.of("password", PASSWORD), "parent", Map.of("existingParentId", parentId)));
        enrollStudent(slug, owner, idFrom(registerStudent(slug, owner, body), "$.id"), courseId);
    }
}
