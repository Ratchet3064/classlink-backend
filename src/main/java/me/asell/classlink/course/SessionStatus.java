package me.asell.classlink.course;

public enum SessionStatus {
    /** Will be held, or was held and is not closed yet. */
    SCHEDULED,
    CANCELLED,
    /** Attendance is complete: everyone is marked present or absent. */
    CLOSED
}
