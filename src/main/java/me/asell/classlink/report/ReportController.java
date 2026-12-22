package me.asell.classlink.report;

import me.asell.classlink.report.dto.OwnerDashboard;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The owner's reports. Income and performance are the owner's business only. */
@RestController
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/api/reports/dashboard")
    @PreAuthorize("hasRole('OWNER')")
    public OwnerDashboard dashboard() {
        return reportService.dashboard();
    }
}
