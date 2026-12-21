package me.asell.classlink.fee;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.fee.dto.MyInvoiceResponse;
import me.asell.classlink.student.Student;
import me.asell.classlink.student.StudentRepository;
import me.asell.classlink.user.Role;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** "My fees": a student's own invoices, or a parent's children's. Decided from the user's id only. */
@Service
public class MyFeesService {

    private final StudentRepository studentRepository;
    private final FeeInvoiceRepository invoiceRepository;
    private final Clock clock;

    public MyFeesService(StudentRepository studentRepository, FeeInvoiceRepository invoiceRepository, Clock clock) {
        this.studentRepository = studentRepository;
        this.invoiceRepository = invoiceRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<MyInvoiceResponse> forUser(CurrentUser user) {
        boolean parent = user.role() == Role.PARENT;
        List<Student> students = parent
                ? studentRepository.findByParentIdOrderByFullNameAsc(user.id())
                : studentRepository.findByUserId(user.id()).stream().toList();
        LocalDate today = LocalDate.now(clock);
        return invoiceRepository
                .findByStudentIdInOrderByMonthDescIdAsc(students.stream().map(Student::getId).toList()).stream()
                .map(invoice -> MyInvoiceResponse.of(invoice, today, parent)).toList();
    }
}
