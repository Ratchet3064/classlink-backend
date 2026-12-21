package me.asell.classlink.course;

import jakarta.validation.Valid;
import java.util.List;
import me.asell.classlink.course.dto.HallRequest;
import me.asell.classlink.course.dto.HallResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/halls")
public class HallController {

    private final HallService hallService;

    public HallController(HallService hallService) {
        this.hallService = hallService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public List<HallResponse> list() {
        return hallService.list().stream().map(HallResponse::of).toList();
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    @ResponseStatus(HttpStatus.CREATED)
    public HallResponse create(@Valid @RequestBody HallRequest request) {
        return HallResponse.of(hallService.create(request.name(), request.capacity()));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public HallResponse update(@PathVariable Long id, @Valid @RequestBody HallRequest request) {
        return HallResponse.of(hallService.update(id, request.name(), request.capacity()));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER','STAFF')")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        hallService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
