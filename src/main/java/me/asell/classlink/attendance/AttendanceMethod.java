package me.asell.classlink.attendance;

public enum AttendanceMethod {
    /** Card scanned or code typed on the door screen. */
    DOOR,
    /** Set by hand on the session page. */
    MANUAL,
    /** Not marked by the time the session was closed, so absent. */
    AUTO
}
