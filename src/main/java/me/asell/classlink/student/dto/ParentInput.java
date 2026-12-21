package me.asell.classlink.student.dto;

import jakarta.validation.Valid;

/**
 * Which parent a student has. Give either {@code existingParentId} (e.g. a sibling's parent) or
 * {@code newParent}; give neither for "no parent".
 */
public record ParentInput(Long existingParentId, @Valid NewParentInput newParent) {
}
