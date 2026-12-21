package me.asell.classlink.student.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/** Register a student, optionally with a parent and a login for the student, in one step. */
public record RegisterStudentRequest(
        @NotNull @Valid StudentDetailsInput student,
        @Valid ParentInput parent,
        @Valid StudentLoginInput login) {
}
