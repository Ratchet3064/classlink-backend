package me.asell.classlink.course;

import java.util.List;
import me.asell.classlink.common.ConflictException;
import me.asell.classlink.common.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class HallService {

    private final HallRepository hallRepository;
    private final CourseRepository courseRepository;
    private final CourseSessionRepository sessionRepository;

    public HallService(HallRepository hallRepository, CourseRepository courseRepository,
                       CourseSessionRepository sessionRepository) {
        this.hallRepository = hallRepository;
        this.courseRepository = courseRepository;
        this.sessionRepository = sessionRepository;
    }

    @Transactional(readOnly = true)
    public List<Hall> list() {
        return hallRepository.findAllByOrderByNameAsc();
    }

    @Transactional
    public Hall create(String name, int capacity) {
        return hallRepository.save(new Hall(name.trim(), capacity));
    }

    @Transactional
    public Hall update(Long id, String name, int capacity) {
        Hall hall = get(id);
        hall.change(name.trim(), capacity);
        return hall;
    }

    /** A hall can only be deleted while no class uses it and no session was ever held (or moved) there. */
    @Transactional
    public void delete(Long id) {
        Hall hall = get(id);
        if (courseRepository.existsByHallId(id)) {
            throw new ConflictException("This hall is used by a class. Move those classes to another hall first.");
        }
        if (sessionRepository.existsByHallId(id)) {
            throw new ConflictException("This hall has class sessions, so it can't be deleted.");
        }
        hallRepository.delete(hall);
    }

    private Hall get(Long id) {
        return hallRepository.findById(id).orElseThrow(() -> new NotFoundException("Hall not found"));
    }
}
