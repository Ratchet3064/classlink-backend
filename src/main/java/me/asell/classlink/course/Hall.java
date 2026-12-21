package me.asell.classlink.course;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import me.asell.classlink.common.TenantScopedEntity;

/** A room where classes are held. */
@Entity
@Table(name = "hall")
public class Hall extends TenantScopedEntity {

    @Column(nullable = false, length = 80)
    private String name;

    @Column(nullable = false)
    private int capacity;

    protected Hall() {
        // for JPA
    }

    public Hall(String name, int capacity) {
        this.name = name;
        this.capacity = capacity;
    }

    public void change(String name, int capacity) {
        this.name = name;
        this.capacity = capacity;
    }

    public String getName() {
        return name;
    }

    public int getCapacity() {
        return capacity;
    }
}
