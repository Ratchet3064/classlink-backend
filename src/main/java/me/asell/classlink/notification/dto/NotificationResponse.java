package me.asell.classlink.notification.dto;

import java.time.LocalDateTime;
import me.asell.classlink.notification.Notification;
import me.asell.classlink.notification.NotificationType;

public record NotificationResponse(Long id, NotificationType type, String title, String body,
                                   LocalDateTime createdAt, boolean read) {

    public static NotificationResponse of(Notification n) {
        return new NotificationResponse(n.getId(), n.getType(), n.getTitle(), n.getBody(), n.getCreatedAt(),
                n.getReadAt() != null);
    }
}
