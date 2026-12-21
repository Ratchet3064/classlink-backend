package me.asell.classlink.course.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;
import java.time.DayOfWeek;
import java.time.LocalTime;
import me.asell.classlink.course.CourseSchedule;

/** One weekly slot, e.g. {"dayOfWeek": "SATURDAY", "startTime": "08:00", "endTime": "10:00"}. */
public record ScheduleSlot(
        @NotNull DayOfWeek dayOfWeek,
        @NotNull @JsonFormat(pattern = "HH:mm") LocalTime startTime,
        @NotNull @JsonFormat(pattern = "HH:mm") LocalTime endTime) {

    public static ScheduleSlot of(CourseSchedule schedule) {
        return new ScheduleSlot(schedule.getDayOfWeek(), schedule.getStartTime(), schedule.getEndTime());
    }
}
