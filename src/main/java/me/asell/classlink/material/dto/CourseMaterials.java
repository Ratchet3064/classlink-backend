package me.asell.classlink.material.dto;

import java.util.List;

/** "My materials": one block per class. */
public record CourseMaterials(Long courseId, String courseName, List<MaterialResponse> materials) {
}
