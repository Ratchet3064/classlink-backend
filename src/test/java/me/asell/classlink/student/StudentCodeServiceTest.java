package me.asell.classlink.student;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class StudentCodeServiceTest {

    @Test
    void codesArePrefixDashFiveDigits() {
        assertThat(StudentCodeService.format("RC", 42)).isEqualTo("RC-00042");
        assertThat(StudentCodeService.format("ROYL", 1)).isEqualTo("ROYL-00001");
        assertThat(StudentCodeService.format("RC", 123456)).isEqualTo("RC-123456");
    }
}
