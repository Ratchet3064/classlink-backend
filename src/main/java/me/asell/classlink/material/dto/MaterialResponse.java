package me.asell.classlink.material.dto;

import java.time.LocalDateTime;
import me.asell.classlink.material.Material;

public record MaterialResponse(Long id, Long courseId, String title, String fileName, String contentType,
                               long sizeBytes, LocalDateTime createdAt) {

    public static MaterialResponse of(Material m) {
        return new MaterialResponse(m.getId(), m.getCourse().getId(), m.getTitle(), m.getFileName(),
                m.getContentType(), m.getSizeBytes(), m.getCreatedAt());
    }
}
