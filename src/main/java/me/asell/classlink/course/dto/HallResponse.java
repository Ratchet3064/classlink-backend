package me.asell.classlink.course.dto;

import me.asell.classlink.course.Hall;

public record HallResponse(Long id, String name, int capacity) {

    public static HallResponse of(Hall hall) {
        return hall == null ? null : new HallResponse(hall.getId(), hall.getName(), hall.getCapacity());
    }
}
