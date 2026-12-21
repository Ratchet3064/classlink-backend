package me.asell.classlink.attendance.dto;

import java.time.LocalDateTime;
import me.asell.classlink.fee.FeeStatus;
import me.asell.classlink.student.Student;

/**
 * The door screen's answer to one scan. Student fields are null for an unknown code; markedAt is
 * set when the student is present. feeStatus is null for teachers: they have no access to fees.
 */
public record ScanResponse(
        ScanResult result,
        Long studentId,
        String studentCode,
        String studentName,
        LocalDateTime markedAt,
        FeeStatus feeStatus) {

    public enum ScanResult {
        MARKED,
        ALREADY_MARKED,
        NOT_ENROLLED,
        UNKNOWN_CODE
    }

    public static ScanResponse unknownCode(String code) {
        return new ScanResponse(ScanResult.UNKNOWN_CODE, null, code, null, null, null);
    }

    public static ScanResponse of(ScanResult result, Student s, LocalDateTime markedAt, FeeStatus feeStatus) {
        return new ScanResponse(result, s.getId(), s.getStudentCode(), s.getFullName(), markedAt, feeStatus);
    }
}
