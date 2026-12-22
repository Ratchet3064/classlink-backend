package me.asell.classlink.material;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.common.BadRequestException;
import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.course.Course;
import me.asell.classlink.course.CourseService;
import me.asell.classlink.material.dto.CourseMaterials;
import me.asell.classlink.material.dto.MaterialFile;
import me.asell.classlink.material.dto.MaterialResponse;
import me.asell.classlink.student.Enrollment;
import me.asell.classlink.student.EnrollmentRepository;
import me.asell.classlink.student.EnrollmentStatus;
import me.asell.classlink.student.Student;
import me.asell.classlink.student.StudentRepository;
import me.asell.classlink.tenant.TenantContext;
import me.asell.classlink.user.Role;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;

/**
 * Class materials. Owner and the class's teacher upload and delete; everyone who belongs to the
 * class can list and download: office staff, the teacher, enrolled students and their parents.
 */
@Service
public class MaterialService {

    /** The same as nginx's client_max_body_size, minus room for the form around the file. */
    public static final long MAX_BYTES = 20L * 1024 * 1024;

    private final MaterialRepository materialRepository;
    private final FileStorage fileStorage;
    private final CourseService courseService;
    private final StudentRepository studentRepository;
    private final EnrollmentRepository enrollmentRepository;

    public MaterialService(MaterialRepository materialRepository, FileStorage fileStorage,
                           CourseService courseService, StudentRepository studentRepository,
                           EnrollmentRepository enrollmentRepository) {
        this.materialRepository = materialRepository;
        this.fileStorage = fileStorage;
        this.courseService = courseService;
        this.studentRepository = studentRepository;
        this.enrollmentRepository = enrollmentRepository;
    }

    /**
     * Only PDF, JPEG and PNG, recognised by the file's first bytes: a renamed .exe is refused even if
     * it is called notes.pdf. The stored type comes from these bytes, not from the browser.
     */
    @Transactional
    public MaterialResponse upload(CurrentUser user, Long courseId, String title, MultipartFile file) {
        Course course = courseService.findVisible(user, courseId);
        if (title == null || title.isBlank() || title.trim().length() > 150) {
            throw new BadRequestException("Enter a title of at most 150 characters");
        }
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Choose a file");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new MaxUploadSizeExceededException(MAX_BYTES);
        }
        String contentType = detectType(file);
        Long instituteId = TenantContext.get();
        String key = UUID.randomUUID().toString();
        try {
            fileStorage.save(instituteId, key, file.getInputStream());
            Material material = materialRepository.save(new Material(course, title.trim(),
                    fileName(file.getOriginalFilename()), contentType, file.getSize(), key, user.id()));
            return MaterialResponse.of(material);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the upload", e);
        } catch (RuntimeException e) {
            fileStorage.delete(instituteId, key); // no row, so no file either
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public List<MaterialResponse> list(CurrentUser user, Long courseId) {
        Course course = courseService.findVisible(user, courseId);
        requireMember(user, course);
        return materialRepository.findByCourseIdOrderByIdDesc(course.getId()).stream()
                .map(MaterialResponse::of).toList();
    }

    @Transactional(readOnly = true)
    public MaterialFile download(CurrentUser user, Long id) {
        Material material = find(id);
        courseService.findVisible(user, material.getCourse().getId());
        requireMember(user, material.getCourse());
        return new MaterialFile(material.getFileName(), material.getContentType(), material.getSizeBytes(),
                fileStorage.open(material.getInstituteId(), material.getStorageKey()));
    }

    @Transactional
    public void delete(CurrentUser user, Long id) {
        Material material = find(id);
        courseService.findVisible(user, material.getCourse().getId());
        materialRepository.delete(material);
        materialRepository.flush(); // the row is gone before the file is
        fileStorage.delete(material.getInstituteId(), material.getStorageKey());
    }

    /** A student's own classes, or a parent's children's: one block per class, newest file first. */
    @Transactional(readOnly = true)
    public List<CourseMaterials> mine(CurrentUser user) {
        Map<Long, Course> courses = new LinkedHashMap<>();
        for (Student student : studentsOf(user)) {
            enrollmentRepository.findByStudentIdOrderByStatusAscIdAsc(student.getId()).stream()
                    .filter(e -> e.getStatus() == EnrollmentStatus.ACTIVE)
                    .map(Enrollment::getCourse)
                    .forEach(c -> courses.putIfAbsent(c.getId(), c));
        }
        Map<Long, List<MaterialResponse>> byCourse = new LinkedHashMap<>();
        materialRepository.findByCourseIdInOrderByIdDesc(courses.keySet()).forEach(m ->
                byCourse.computeIfAbsent(m.getCourse().getId(), id -> new ArrayList<>())
                        .add(MaterialResponse.of(m)));
        return courses.values().stream()
                .map(c -> new CourseMaterials(c.getId(), c.getName(), byCourse.getOrDefault(c.getId(), List.of())))
                .toList();
    }

    private Material find(Long id) {
        return materialRepository.findById(id).orElseThrow(() -> new NotFoundException("File not found"));
    }

    /**
     * Owner, staff and the class's teacher (already checked by findVisible) may see every class's
     * files; a student only their own classes, a parent only their children's.
     */
    private void requireMember(CurrentUser user, Course course) {
        if (user.role() != Role.STUDENT && user.role() != Role.PARENT) {
            return;
        }
        boolean member = studentsOf(user).stream().anyMatch(student ->
                enrollmentRepository.findByStudentIdAndCourseId(student.getId(), course.getId())
                        .filter(e -> e.getStatus() == EnrollmentStatus.ACTIVE).isPresent());
        if (!member) {
            throw new AccessDeniedException("This is not your class");
        }
    }

    private List<Student> studentsOf(CurrentUser user) {
        return switch (user.role()) {
            case PARENT -> studentRepository.findByParentIdOrderByFullNameAsc(user.id());
            case STUDENT -> studentRepository.findByUserId(user.id()).stream().toList();
            default -> List.of();
        };
    }

    private static String detectType(MultipartFile file) {
        byte[] head = new byte[8];
        int read;
        try (InputStream in = file.getInputStream()) {
            read = in.readNBytes(head, 0, head.length);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the upload", e);
        }
        if (startsWith(head, read, 0x25, 0x50, 0x44, 0x46, 0x2D)) { // %PDF-
            return "application/pdf";
        }
        if (startsWith(head, read, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) { // \x89PNG\r\n\x1a\n
            return "image/png";
        }
        if (startsWith(head, read, 0xFF, 0xD8, 0xFF)) {
            return "image/jpeg";
        }
        throw new BadRequestException("Only PDF, JPEG or PNG files can be uploaded");
    }

    /** Do the first bytes of the file equal the signature? */
    private static boolean startsWith(byte[] head, int read, int... signature) {
        if (read < signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if (head[i] != (byte) signature[i]) {
                return false;
            }
        }
        return true;
    }

    /** Only the last part of what the browser sent ("C:\\x\\notes.pdf" -> "notes.pdf"), at most 255 characters. */
    private static String fileName(String original) {
        if (original == null || original.isBlank()) {
            return "file";
        }
        String name = original.substring(Math.max(original.lastIndexOf('/'), original.lastIndexOf('\\')) + 1).trim();
        if (name.isEmpty()) {
            return "file";
        }
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }
}
