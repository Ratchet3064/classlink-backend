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

    public HallService(HallRepository hallRepository, CourseRepository courseRepository) {
        this.hallRepository = hallRepository;
        this.courseRepository = courseRepository;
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

    /** A hall can only be deleted while no class uses it. */
    @Transactional
    public void delete(Long id) {
        Hall hall = get(id);
        if (courseRepository.existsByHallId(id)) {
            throw new ConflictException("This hall is used by a class. Move those classes to another hall first.");
        }
        hallRepository.delete(hall);
    }

    private Hall get(Long id) {
        return hallRepository.findById(id).orElseThrow(() -> new NotFoundException("Hall not found"));
    }
}
