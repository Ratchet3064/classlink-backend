package me.asell.classlink.notification;

/** What a notification is about. The frontend uses it to choose the page the notification opens. */
public enum NotificationType {
    ABSENT,
    ABSENCE_CORRECTED,
    FEES_OVERDUE,
    SESSION_CANCELLED,
    SESSION_MOVED,
    RESULTS_RELEASED,
    PROGRESS_SUMMARY
}
