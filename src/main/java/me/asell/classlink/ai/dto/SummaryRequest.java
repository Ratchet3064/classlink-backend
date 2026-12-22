package me.asell.classlink.ai.dto;

import jakarta.validation.constraints.NotNull;
import java.time.YearMonth;

/** Draft a progress summary for this month, e.g. {"month": "2026-12"}. */
public record SummaryRequest(@NotNull(message = "Choose a month") YearMonth month) {
}
