package me.asell.classlink.material;

import java.nio.charset.StandardCharsets;
import java.util.List;
import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.material.dto.CourseMaterials;
import me.asell.classlink.material.dto.MaterialFile;
import me.asell.classlink.material.dto.MaterialResponse;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Class materials. Who may see a class's files is decided in MaterialService. */
@RestController
public class MaterialController {

    private final MaterialService materialService;

    public MaterialController(MaterialService materialService) {
        this.materialService = materialService;
    }

    @GetMapping("/api/courses/{courseId}/materials")
    @PreAuthorize("isAuthenticated()")
    public List<MaterialResponse> list(@AuthenticationPrincipal CurrentUser user, @PathVariable Long courseId) {
        return materialService.list(user, courseId);
    }

    /** A form upload (multipart): a title and the file. */
    @PostMapping("/api/courses/{courseId}/materials")
    @PreAuthorize("hasAnyRole('OWNER','TEACHER')")
    @ResponseStatus(HttpStatus.CREATED)
    public MaterialResponse upload(@AuthenticationPrincipal CurrentUser user, @PathVariable Long courseId,
                                   @RequestParam String title, @RequestParam MultipartFile file) {
        return materialService.upload(user, courseId, title, file);
    }

    /**
     * Always a download ("attachment"), never shown as a page; Spring Security also sends
     * X-Content-Type-Options: nosniff, so the browser trusts our content type only.
     */
    @GetMapping("/api/materials/{id}/file")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Resource> download(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id) {
        MaterialFile file = materialService.download(user, id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .contentLength(file.sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.fileName(), StandardCharsets.UTF_8).build().toString())
                .body(file.content());
    }

    @DeleteMapping("/api/materials/{id}")
    @PreAuthorize("hasAnyRole('OWNER','TEACHER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id) {
        materialService.delete(user, id);
    }

    @GetMapping("/api/materials/mine")
    @PreAuthorize("hasAnyRole('STUDENT','PARENT')")
    public List<CourseMaterials> mine(@AuthenticationPrincipal CurrentUser user) {
        return materialService.mine(user);
    }
}
