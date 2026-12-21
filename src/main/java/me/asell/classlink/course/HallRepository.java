package me.asell.classlink.course;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HallRepository extends JpaRepository<Hall, Long> {

    List<Hall> findAllByOrderByNameAsc();
}
