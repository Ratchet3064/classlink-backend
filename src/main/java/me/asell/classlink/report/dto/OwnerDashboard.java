package me.asell.classlink.report.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

/**
 * The owner's dashboard. Percentages have one decimal and are null when there is nothing to
 * count (no marked students, no marks). Money is LKR.
 */
public record OwnerDashboard(Headline headline, Income income, List<UnpaidRow> unpaid,
                             AttendanceTrend attendance, List<ResultRow> results) {

    /** The four tiles. attendancePercent: closed sessions of the last 4 weeks. */
    public record Headline(BigDecimal receivedThisMonth, BigDecimal unpaid, BigDecimal overdue,
                           long activeStudents, BigDecimal attendancePercent) {
    }

    /** Cash received per month (oldest first), in total and per class. amounts follow months. */
    public record Income(List<YearMonth> months, List<BigDecimal> totals, List<CourseIncome> courses) {
    }

    public record CourseIncome(Long courseId, String courseName, List<BigDecimal> amounts) {
    }

    /** Unpaid invoices of this month and earlier, per class. overdue is part of amount. */
    public record UnpaidRow(Long courseId, String courseName, long invoices, BigDecimal amount, BigDecimal overdue) {
    }

    /** weeks: oldest first, each starting on a Monday. courses: the last 4 weeks and the 4 before. */
    public record AttendanceTrend(List<WeekPoint> weeks, List<CourseAttendance> courses) {
    }

    public record WeekPoint(LocalDate weekStart, long marked, BigDecimal percent) {
    }

    public record CourseAttendance(Long courseId, String courseName, BigDecimal lastFourWeeks,
                                   BigDecimal previousFourWeeks) {
    }

    /** Papers with at least one mark in the last 6 months; averagePercent = mean of the papers' averages in %. */
    public record ResultRow(Long courseId, String courseName, int papers, BigDecimal averagePercent,
                            String latestTitle, LocalDate latestHeldOn, BigDecimal latestAveragePercent) {
    }
}
