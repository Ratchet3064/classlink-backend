package me.asell.classlink.fee.dto;

import jakarta.validation.constraints.NotNull;
import java.time.YearMonth;

/** {"month": "2026-12"} */
public record GenerateInvoicesRequest(@NotNull YearMonth month) {
}
