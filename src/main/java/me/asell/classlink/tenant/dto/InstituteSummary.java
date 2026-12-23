package me.asell.classlink.tenant.dto;

import java.time.LocalDateTime;

/** One line of the platform admin's institute list (admin.sh list on the server). */
public record InstituteSummary(Long id, String slug, String name, LocalDateTime createdAt, boolean demo,
                               boolean active, long users, long students) {
}
