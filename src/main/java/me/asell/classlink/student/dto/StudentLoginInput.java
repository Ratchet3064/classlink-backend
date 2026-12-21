package me.asell.classlink.student.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A login for the student. They log in with their student code; email is optional. */
public record StudentLoginInput(
        @Email @Size(max = 160) String email,
        @NotBlank @Size(min = 8, max = 72, message = "must be 8 to 72 characters") String password) {
}
