package me.asell.classlink.ai;

import jakarta.validation.Valid;
import java.time.YearMonth;
import java.util.List;
import me.asell.classlink.ai.dto.AiDraftResponse;
import me.asell.classlink.ai.dto.AiStatus;
import me.asell.classlink.ai.dto.ContentRequest;
import me.asell.classlink.ai.dto.PaperDraftRequest;
import me.asell.classlink.ai.dto.SummaryRequest;
import me.asell.classlink.auth.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI drafts for a class: progress summaries, feedback and papers. Writing and reviewing them is for
 * the owner and the class's teacher (the service checks that a teacher only reaches their own class).
 */
@RestController
public class AiController {

    private final AiDraftService aiDraftService;
    private final AiWriter aiWriter;
    private final AiDailyLimit aiDailyLimit;

    public AiController(AiDraftService aiDraftService, AiWriter aiWriter, AiDailyLimit aiDailyLimit) {
        this.aiDraftService = aiDraftService;
        this.aiWriter = aiWriter;
        this.aiDailyLimit = aiDailyLimit;
    }

    @GetMapping("/api/ai/status")
    @PreAuthorize("isAuthenticated()")
    public AiStatus status() {
        AiDailyLimit.Usage usage = aiDailyLimit.usage();
        return new AiStatus(aiWriter.available(), aiWriter.sample(), usage.used(), usage.limit());
    }

    @PostMapping("/api/courses/{courseId}/students/{studentId}/summaries")
    @PreAuthorize("hasAnyRole('OWNER','TEACHER')")
    @ResponseStatus(HttpStatus.CREATED)
    public AiDraftResponse draftSummary(@AuthenticationPrincipal CurrentUser user, @PathVariable Long courseId,
                                        @PathVariable Long studentId, @Valid @RequestBody SummaryRequest request) {
        return aiDraftService.draftSummary(user, courseId, studentId, request.month());
    }

    @PostMapping("/api/papers/{paperId}/marks/{studentId}/feedback-draft")
    @PreAuthorize("hasAnyRole('OWNER','TEACHER')")
    @ResponseStatus(HttpStatus.CREATED)
    public AiDraftResponse draftFeedback(@AuthenticationPrincipal CurrentUser user, @PathVariable Long paperId,
                                         @PathVariable Long studentId) {
        return aiDraftService.draftFeedback(user, paperId, studentId);
    }

    @PostMapping("/api/courses/{courseId}/paper-drafts")
    @PreAuthorize("hasAnyRole('OWNER','TEACHER')")
    @ResponseStatus(HttpStatus.CREATED)
    public AiDraftResponse draftPaper(@AuthenticationPrincipal CurrentUser user, @PathVariable Long courseId,
                                      @Valid @RequestBody PaperDraftRequest request) {
        return aiDraftService.draftPaper(user, courseId, request);
    }

    /** e.g. ?type=PROGRESS_SUMMARY&month=2026-12 or ?type=PAPER */
    @GetMapping("/api/courses/{courseId}/ai-drafts")
    @PreAuthorize("hasAnyRole('OWNER','TEACHER')")
    public List<AiDraftResponse> list(@AuthenticationPrincipal CurrentUser user, @PathVariable Long courseId,
                                      @RequestParam AiDraftType type,
                                      @RequestParam(required = false) YearMonth month) {
        return aiDraftService.list(user, courseId, type, month);
    }

    @GetMapping("/api/ai-drafts/{id}")
    @PreAuthorize("hasAnyRole('OWNER','TEACHER')")
    public AiDraftResponse get(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id) {
        return aiDraftService.get(user, id);
    }

    @PutMapping("/api/ai-drafts/{id}")
    @PreAuthorize("hasAnyRole('OWNER','TEACHER')")
    public AiDraftResponse edit(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id,
                                @Valid @RequestBody ContentRequest request) {
        return aiDraftService.edit(user, id, request.content());
    }

    @PutMapping("/api/ai-drafts/{id}/approve")
    @PreAuthorize("hasAnyRole('OWNER','TEACHER')")
    public AiDraftResponse approve(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id,
                                   @Valid @RequestBody ContentRequest request) {
        return aiDraftService.approve(user, id, request.content());
    }

    @PutMapping("/api/ai-drafts/{id}/reject")
    @PreAuthorize("hasAnyRole('OWNER','TEACHER')")
    public AiDraftResponse reject(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id) {
        return aiDraftService.reject(user, id);
    }
}
