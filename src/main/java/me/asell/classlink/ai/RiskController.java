package me.asell.classlink.ai;

import java.util.List;
import me.asell.classlink.ai.dto.AtRiskStudent;
import me.asell.classlink.ai.dto.AtRiskStudent.Explanation;
import me.asell.classlink.auth.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** At-risk students (A1): for the owner, the office and teachers (their own classes only). */
@RestController
public class RiskController {

    private final RiskScoreService riskScoreService;

    public RiskController(RiskScoreService riskScoreService) {
        this.riskScoreService = riskScoreService;
    }

    @GetMapping("/api/risk")
    @PreAuthorize("hasAnyRole('OWNER','STAFF','TEACHER')")
    public List<AtRiskStudent> list(@AuthenticationPrincipal CurrentUser user) {
        return riskScoreService.list(user);
    }

    @PostMapping("/api/risk/{studentId}/explanation")
    @PreAuthorize("hasAnyRole('OWNER','STAFF','TEACHER')")
    @ResponseStatus(HttpStatus.CREATED)
    public Explanation explain(@AuthenticationPrincipal CurrentUser user, @PathVariable Long studentId) {
        return riskScoreService.explain(user, studentId);
    }
}
