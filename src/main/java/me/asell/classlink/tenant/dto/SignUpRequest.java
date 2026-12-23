package me.asell.classlink.tenant.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** A new institute and its owner account, from the sign-up form on classlink.asell.me. */
public record SignUpRequest(
        @NotBlank @Size(max = 120) String instituteName,

        @NotBlank
        @Pattern(regexp = SLUG_PATTERN,
                message = "use 3 to 31 lowercase letters or digits, with single hyphens between them")
        String slug,

        @NotBlank
        @Pattern(regexp = STUDENT_CODE_PREFIX_PATTERN, message = "use 2 to 4 capital letters")
        String studentCodePrefix,

        @NotBlank @Size(max = 120) String ownerName,
        @NotBlank @Email @Size(max = 160) String ownerEmail,
        @NotBlank @Size(min = 8, max = 72, message = "must be 8 to 72 characters") String ownerPassword) {

    /** Starts and ends with a letter/digit, single hyphens allowed in between, 3 to 31 characters. */
    public static final String SLUG_PATTERN = "^[a-z0-9](?:-?[a-z0-9]){2,30}$";

    /** Student codes are PREFIX-00042, e.g. RC-00042. */
    public static final String STUDENT_CODE_PREFIX_PATTERN = "^[A-Z]{2,4}$";
}
