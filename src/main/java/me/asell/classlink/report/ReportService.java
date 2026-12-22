package me.asell.classlink.report;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import me.asell.classlink.attendance.AttendanceRepository;
import me.asell.classlink.attendance.AttendanceRepository.DayCount;
import me.asell.classlink.attendance.AttendanceStatus;
import me.asell.classlink.exam.Mark;
import me.asell.classlink.exam.MarkRepository;
import me.asell.classlink.exam.Paper;
import me.asell.classlink.exam.PaperRepository;
import me.asell.classlink.exam.PaperStatistics;
import me.asell.classlink.fee.FeeInvoice;
import me.asell.classlink.fee.FeeInvoiceRepository;
import me.asell.classlink.fee.FeeInvoiceRepository.PaidInvoice;
import me.asell.classlink.fee.FeeRules;
import me.asell.classlink.report.dto.OwnerDashboard;
import me.asell.classlink.report.dto.OwnerDashboard.AttendanceTrend;
import me.asell.classlink.report.dto.OwnerDashboard.CourseAttendance;
import me.asell.classlink.report.dto.OwnerDashboard.CourseIncome;
import me.asell.classlink.report.dto.OwnerDashboard.Headline;
import me.asell.classlink.report.dto.OwnerDashboard.Income;
import me.asell.classlink.report.dto.OwnerDashboard.ResultRow;
import me.asell.classlink.report.dto.OwnerDashboard.UnpaidRow;
import me.asell.classlink.report.dto.OwnerDashboard.WeekPoint;
import me.asell.classlink.student.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The owner's dashboard. Everything is calculated when asked, from the fee, attendance and marks
 * tables; nothing is stored. The queries fetch plain rows, and the grouping by month, week and
 * class happens here in Java, which keeps the queries simple.
 */
@Service
public class ReportService {

    static final int MONTHS = 6;
    static final int WEEKS = 12;

    private final FeeInvoiceRepository invoiceRepository;
    private final AttendanceRepository attendanceRepository;
    private final PaperRepository paperRepository;
    private final MarkRepository markRepository;
    private final StudentRepository studentRepository;
    private final Clock clock;

    public ReportService(FeeInvoiceRepository invoiceRepository, AttendanceRepository attendanceRepository,
                         PaperRepository paperRepository, MarkRepository markRepository,
                         StudentRepository studentRepository, Clock clock) {
        this.invoiceRepository = invoiceRepository;
        this.attendanceRepository = attendanceRepository;
        this.paperRepository = paperRepository;
        this.markRepository = markRepository;
        this.studentRepository = studentRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public OwnerDashboard dashboard() {
        return dashboard(LocalDate.now(clock));
    }

    /** The dashboard as it looks on a given day (tests use this to look back from next month). */
    @Transactional(readOnly = true)
    public OwnerDashboard dashboard(LocalDate today) {
        Income income = income(today);
        List<UnpaidRow> unpaid = unpaid(today);
        List<DayCount> attendanceRows = attendanceRepository.countClosedBetween(
                weekStart(today).minusWeeks(WEEKS - 1), today);

        Headline headline = new Headline(
                income.totals().get(income.totals().size() - 1),
                unpaid.stream().map(UnpaidRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add),
                unpaid.stream().map(UnpaidRow::overdue).reduce(BigDecimal.ZERO, BigDecimal::add),
                studentRepository.countByActiveTrue(),
                percentPresent(attendanceRows, today.minusDays(27), today));
        return new OwnerDashboard(headline, income, unpaid, attendance(attendanceRows, today), results(today));
    }

    /** Cash received per month: the amounts of the invoices each payment paid, by the payment's date. */
    private Income income(LocalDate today) {
        YearMonth thisMonth = YearMonth.from(today);
        List<YearMonth> months = new ArrayList<>();
        for (int i = MONTHS - 1; i >= 0; i--) {
            months.add(thisMonth.minusMonths(i));
        }
        List<PaidInvoice> paid = invoiceRepository.findPaidBetween(
                months.get(0).atDay(1).atStartOfDay(), thisMonth.plusMonths(1).atDay(1).atStartOfDay());

        List<BigDecimal> totals = new ArrayList<>(Collections.nCopies(MONTHS, BigDecimal.ZERO));
        Map<Long, String> names = new TreeMap<>();
        Map<Long, List<BigDecimal>> perCourse = new TreeMap<>();
        for (PaidInvoice row : paid) {
            int index = months.indexOf(YearMonth.from(row.getPaidAt()));
            names.put(row.getCourseId(), row.getCourseName());
            List<BigDecimal> amounts = perCourse.computeIfAbsent(row.getCourseId(),
                    id -> new ArrayList<>(Collections.nCopies(MONTHS, BigDecimal.ZERO)));
            amounts.set(index, amounts.get(index).add(row.getAmount()));
            totals.set(index, totals.get(index).add(row.getAmount()));
        }
        List<CourseIncome> courses = new ArrayList<>();
        perCourse.forEach((id, amounts) -> courses.add(new CourseIncome(id, names.get(id), amounts)));
        courses.sort(Comparator.comparing(CourseIncome::courseName));
        return new Income(months, totals, courses);
    }

    /** Unpaid invoices of this month and earlier, per class; FeeRules decides what is overdue. */
    private List<UnpaidRow> unpaid(LocalDate today) {
        Map<Long, UnpaidRow> byCourse = new LinkedHashMap<>();
        for (FeeInvoice invoice : invoiceRepository.findUnpaidUpTo(YearMonth.from(today))) {
            Long id = invoice.getCourse().getId();
            UnpaidRow row = byCourse.getOrDefault(id,
                    new UnpaidRow(id, invoice.getCourse().getName(), 0, BigDecimal.ZERO, BigDecimal.ZERO));
            BigDecimal overdue = FeeRules.isOverdue(invoice, today) ? invoice.getAmount() : BigDecimal.ZERO;
            byCourse.put(id, new UnpaidRow(id, row.courseName(), row.invoices() + 1,
                    row.amount().add(invoice.getAmount()), row.overdue().add(overdue)));
        }
        List<UnpaidRow> rows = new ArrayList<>(byCourse.values());
        rows.sort(Comparator.comparing(UnpaidRow::courseName));
        return rows;
    }

    /** % present per week (Monday to Sunday) for the whole institute, and per class for two 4-week blocks. */
    private AttendanceTrend attendance(List<DayCount> rows, LocalDate today) {
        List<WeekPoint> weeks = new ArrayList<>();
        LocalDate firstWeek = weekStart(today).minusWeeks(WEEKS - 1);
        for (int i = 0; i < WEEKS; i++) {
            LocalDate start = firstWeek.plusWeeks(i);
            weeks.add(new WeekPoint(start, marked(rows, start, start.plusDays(6)),
                    percentPresent(rows, start, start.plusDays(6))));
        }

        Map<Long, String> names = new TreeMap<>();
        rows.forEach(row -> names.put(row.getCourseId(), row.getCourseName()));
        List<CourseAttendance> courses = new ArrayList<>();
        names.forEach((id, name) -> {
            List<DayCount> own = rows.stream().filter(row -> row.getCourseId().equals(id)).toList();
            courses.add(new CourseAttendance(id, name,
                    percentPresent(own, today.minusDays(27), today),
                    percentPresent(own, today.minusDays(55), today.minusDays(28))));
        });
        courses.sort(Comparator.comparing(CourseAttendance::courseName));
        return new AttendanceTrend(weeks, courses);
    }

    /** Per class: the papers of the last 6 months that have marks, and the average of their class averages. */
    private List<ResultRow> results(LocalDate today) {
        LocalDate from = YearMonth.from(today).minusMonths(MONTHS - 1).atDay(1);
        List<Paper> papers = paperRepository.findHeldBetween(from, today); // oldest first
        if (papers.isEmpty()) {
            return List.of();
        }
        Map<Long, List<BigDecimal>> scoresByPaper = new LinkedHashMap<>();
        for (Mark mark : markRepository.findByPaperIds(papers.stream().map(Paper::getId).toList())) {
            scoresByPaper.computeIfAbsent(mark.getPaper().getId(), id -> new ArrayList<>()).add(mark.getScore());
        }

        Map<Long, List<Paper>> papersByCourse = new LinkedHashMap<>();
        Map<Long, List<BigDecimal>> percentsByCourse = new LinkedHashMap<>();
        for (Paper paper : papers) {
            List<BigDecimal> scores = scoresByPaper.get(paper.getId());
            if (scores == null) {
                continue; // nobody has a mark yet: not a result
            }
            Long courseId = paper.getCourse().getId();
            papersByCourse.computeIfAbsent(courseId, id -> new ArrayList<>()).add(paper);
            percentsByCourse.computeIfAbsent(courseId, id -> new ArrayList<>())
                    .add(PaperStatistics.percent(PaperStatistics.of(scores).average(), paper.getMaxMarks()));
        }

        List<ResultRow> rows = new ArrayList<>();
        papersByCourse.forEach((courseId, own) -> {
            List<BigDecimal> percents = percentsByCourse.get(courseId);
            Paper latest = own.get(own.size() - 1);
            rows.add(new ResultRow(courseId, latest.getCourse().getName(), own.size(),
                    PaperStatistics.of(percents).average(), latest.getTitle(), latest.getHeldOn(),
                    percents.get(percents.size() - 1)));
        });
        rows.sort(Comparator.comparing(ResultRow::courseName));
        return rows;
    }

    private static LocalDate weekStart(LocalDate day) {
        return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private static long marked(List<DayCount> rows, LocalDate from, LocalDate to) {
        return rows.stream().filter(row -> !row.getDate().isBefore(from) && !row.getDate().isAfter(to))
                .mapToLong(DayCount::getStudents).sum();
    }

    /** PRESENT ÷ marked in %, one decimal; null when nobody was marked in those days. */
    private static BigDecimal percentPresent(List<DayCount> rows, LocalDate from, LocalDate to) {
        long marked = marked(rows, from, to);
        if (marked == 0) {
            return null;
        }
        long present = rows.stream()
                .filter(row -> row.getStatus() == AttendanceStatus.PRESENT)
                .filter(row -> !row.getDate().isBefore(from) && !row.getDate().isAfter(to))
                .mapToLong(DayCount::getStudents).sum();
        return BigDecimal.valueOf(present * 100).divide(BigDecimal.valueOf(marked), 1, RoundingMode.HALF_UP);
    }
}
