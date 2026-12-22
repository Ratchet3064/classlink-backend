package me.asell.classlink.exam.dto;

import java.util.List;

public record MarksGrid(PaperResponse paper, List<MarkRow> rows) {
}
