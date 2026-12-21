package me.asell.classlink.student;

import me.asell.classlink.common.BadRequestException;
import me.asell.classlink.common.ConflictException;
import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.common.PageResponse;
import me.asell.classlink.student.dto.EnrollmentResponse;
import me.asell.classlink.student.dto.ParentInput;
import me.asell.classlink.student.dto.RegisterStudentRequest;
import me.asell.classlink.student.dto.StudentDetail;
import me.asell.classlink.student.dto.StudentDetailsInput;
import me.asell.classlink.student.dto.StudentListItem;
import me.asell.classlink.student.dto.StudentLoginInput;
import me.asell.classlink.user.AppUser;
import me.asell.classlink.user.Role;
import me.asell.classlink.user.UserRepository;
import me.asell.classlink.user.UserService;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Registering and managing students (OWNER and STAFF). Public methods return DTOs. */
@Service
public class StudentService {

    public static final int PAGE_SIZE = 20;

    private final StudentRepository studentRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final StudentCodeService studentCodeService;
    private final UserService userService;
    private final UserRepository userRepository;

    public StudentService(StudentRepository studentRepository, EnrollmentRepository enrollmentRepository,
                          StudentCodeService studentCodeService, UserService userService,
                          UserRepository userRepository) {
        this.studentRepository = studentRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.studentCodeService = studentCodeService;
        this.userService = userService;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public PageResponse<StudentListItem> search(String query, int page) {
        return PageResponse.of(
                studentRepository.search(query.trim(), PageRequest.of(Math.max(page, 0), PAGE_SIZE)),
                StudentListItem::of);
    }

    @Transactional(readOnly = true)
    public StudentDetail get(Long id) {
        return toDetail(find(id));
    }

    /**
     * One transaction: student code, student, parent and student login are all saved, or none of
     * them (e.g. if the parent's email is already taken, no student is created and no code is used).
     */
    @Transactional
    public StudentDetail register(RegisterStudentRequest request) {
        StudentDetailsInput d = request.student();
        Student student = new Student(studentCodeService.nextCode(), d.fullName().trim(), d.grade(),
                d.examYear(), blankToNull(d.school()), blankToNull(d.phone()));
        studentRepository.save(student);
        if (request.parent() != null) {
            student.setParent(resolveParent(request.parent()));
        }
        if (request.login() != null) {
            addLogin(student, request.login());
        }
        return toDetail(student);
    }

    @Transactional
    public StudentDetail update(Long id, StudentDetailsInput d) {
        Student student = find(id);
        student.changeDetails(d.fullName().trim(), d.grade(), d.examYear(), blankToNull(d.school()),
                blankToNull(d.phone()));
        if (student.getUser() != null) {
            student.getUser().changeDetails(student.getFullName(), student.getPhone());
        }
        return toDetail(student);
    }

    /** Link an existing parent, create and link a new one, or (both empty) remove the link. */
    @Transactional
    public StudentDetail setParent(Long id, ParentInput input) {
        Student student = find(id);
        student.setParent(resolveParent(input));
        return toDetail(student);
    }

    @Transactional
    public StudentDetail createLogin(Long id, StudentLoginInput input) {
        Student student = find(id);
        if (student.getUser() != null) {
            throw new ConflictException("This student already has a login");
        }
        addLogin(student, input);
        return toDetail(student);
    }

    @Transactional
    public StudentDetail setActive(Long id, boolean active) {
        Student student = find(id);
        student.setActive(active);
        return toDetail(student);
    }

    private Student find(Long id) {
        return studentRepository.findById(id).orElseThrow(() -> new NotFoundException("Student not found"));
    }

    private void addLogin(Student student, StudentLoginInput input) {
        AppUser login = userService.createUser(student.getFullName(), input.email(), student.getPhone(),
                input.password(), Role.STUDENT);
        student.setUser(login);
    }

    /**
     * Returns the parent to link, or null for none. An existing parent is looked up with findById,
     * which only sees this institute's users, so another institute's parent is "not found".
     */
    private AppUser resolveParent(ParentInput input) {
        if (input.existingParentId() != null && input.newParent() != null) {
            throw new BadRequestException("Choose an existing parent or add a new one, not both");
        }
        if (input.existingParentId() != null) {
            return userRepository.findById(input.existingParentId())
                    .filter(user -> user.getRole() == Role.PARENT)
                    .orElseThrow(() -> new BadRequestException("Parent not found"));
        }
        if (input.newParent() != null) {
            var p = input.newParent();
            return userService.createUser(p.fullName(), p.email(), p.phone(), p.password(), Role.PARENT);
        }
        return null;
    }

    private StudentDetail toDetail(Student student) {
        var enrollments = enrollmentRepository.findByStudentIdOrderByStatusAscIdAsc(student.getId()).stream()
                .map(EnrollmentResponse::of).toList();
        return StudentDetail.of(student, enrollments);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
