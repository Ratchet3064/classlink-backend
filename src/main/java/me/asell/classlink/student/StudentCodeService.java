package me.asell.classlink.student;

import me.asell.classlink.common.NotFoundException;
import me.asell.classlink.tenant.Institute;
import me.asell.classlink.tenant.InstituteRepository;
import me.asell.classlink.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hands out student codes: the institute's prefix + its next number, e.g. RC-00042.
 *
 * The counter lives on the institute row. We read it with SELECT ... FOR UPDATE, so if two staff
 * members register a student at the same moment, the second waits for the first transaction to
 * finish and then gets the next number. No two students get the same code.
 */
@Service
public class StudentCodeService {

    private final InstituteRepository instituteRepository;

    public StudentCodeService(InstituteRepository instituteRepository) {
        this.instituteRepository = instituteRepository;
    }

    /** Must run inside the transaction that saves the student, so the lock covers both. */
    @Transactional(propagation = Propagation.MANDATORY)
    public String nextCode() {
        Institute institute = instituteRepository.findByIdForUpdate(TenantContext.get())
                .orElseThrow(() -> new NotFoundException("Institute not found"));
        return format(institute.getStudentCodePrefix(), institute.takeNextStudentNo());
    }

    public static String format(String prefix, int number) {
        return String.format("%s-%05d", prefix, number);
    }
}
