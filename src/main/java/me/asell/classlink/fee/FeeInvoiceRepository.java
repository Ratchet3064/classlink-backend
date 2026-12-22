package me.asell.classlink.fee;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import me.asell.classlink.student.Enrollment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Tenant-filtered like every repository. */
public interface FeeInvoiceRepository extends JpaRepository<FeeInvoice, Long> {

    boolean existsByStudentIdAndCourseIdAndMonth(Long studentId, Long courseId, YearMonth month);

    List<FeeInvoice> findByStudentIdOrderByMonthDescIdAsc(Long studentId);

    List<FeeInvoice> findByStudentIdInOrderByMonthDescIdAsc(Collection<Long> studentIds);

    List<FeeInvoice> findByPaymentIdOrderByMonthAscIdAsc(Long paymentId);

    /**
     * Enrolments that should have an invoice for the month but don't yet: active enrolment, active
     * student, class still running and not free, and the student had joined by the end of the month.
     */
    @Query("""
            select e from Enrollment e join fetch e.student s join fetch e.course c
            where e.status = me.asell.classlink.student.EnrollmentStatus.ACTIVE
              and s.active = true and c.active = true and c.monthlyFee > 0
              and e.enrolledOn <= :lastDayOfMonth
              and not exists (select i.id from FeeInvoice i
                              where i.student = s and i.course = c and i.month = :month)
            """)
    List<Enrollment> findEnrollmentsWithoutInvoice(@Param("month") YearMonth month,
                                                   @Param("lastDayOfMonth") LocalDate lastDayOfMonth);

    /** Unpaid invoices nobody was told about yet. FeeRules decides in Java which of them are overdue. */
    @Query("""
            select i from FeeInvoice i join fetch i.student join fetch i.course
            where i.status = me.asell.classlink.fee.InvoiceStatus.UNPAID and i.overdueNotifiedAt is null
            order by i.student.id, i.month, i.id
            """)
    List<FeeInvoice> findUnpaidNotYetNotified();

    /** The Fees page. courseId and status may be null (= all); q is part of the student's name or code. */
    @Query("""
            select i from FeeInvoice i join i.student s join i.course c
            where i.month = :month
              and (:courseId is null or c.id = :courseId)
              and (:status is null or i.status = :status)
              and (lower(s.fullName) like lower(concat('%', :q, '%'))
                   or lower(s.studentCode) like lower(concat('%', :q, '%')))
            order by s.fullName, s.id, c.name
            """)
    Page<FeeInvoice> search(@Param("month") YearMonth month, @Param("courseId") Long courseId,
                            @Param("status") InvoiceStatus status, @Param("q") String q, Pageable pageable);

    /** Number and sum of a month's invoices per class and status. */
    @Query("""
            select c.id as courseId, c.name as courseName, i.status as status,
                   count(i) as invoices, sum(i.amount) as amount
            from FeeInvoice i join i.course c
            where i.month = :month
            group by c.id, c.name, i.status
            order by c.name, c.id
            """)
    List<CourseStatusTotal> totalsByCourseAndStatus(@Param("month") YearMonth month);

    /** Reports: every paid invoice whose payment was taken in [from, to), with its class. */
    @Query("""
            select c.id as courseId, c.name as courseName, p.paidAt as paidAt, i.amount as amount
            from FeeInvoice i join i.payment p join i.course c
            where p.paidAt >= :from and p.paidAt < :to
            """)
    List<PaidInvoice> findPaidBetween(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** Reports: unpaid invoices of this month and earlier. FeeRules decides in Java which are overdue. */
    @Query("""
            select i from FeeInvoice i join fetch i.course
            where i.status = me.asell.classlink.fee.InvoiceStatus.UNPAID and i.month <= :month
            """)
    List<FeeInvoice> findUnpaidUpTo(@Param("month") YearMonth month);

    interface PaidInvoice {
        Long getCourseId();

        String getCourseName();

        LocalDateTime getPaidAt();

        BigDecimal getAmount();
    }

    interface CourseStatusTotal {
        Long getCourseId();

        String getCourseName();

        InvoiceStatus getStatus();

        long getInvoices();

        BigDecimal getAmount();
    }
}
