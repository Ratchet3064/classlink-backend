package me.asell.classlink.notification;

import me.asell.classlink.auth.CurrentUser;
import me.asell.classlink.common.PageResponse;
import me.asell.classlink.notification.dto.NotificationResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Every user only ever reaches their own notifications: the user id comes from the login. */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    public record UnreadCount(long count) {
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public PageResponse<NotificationResponse> mine(@AuthenticationPrincipal CurrentUser user,
                                                   @RequestParam(defaultValue = "0") int page) {
        return notificationService.mine(user.id(), page);
    }

    @GetMapping("/unread-count")
    @PreAuthorize("isAuthenticated()")
    public UnreadCount unreadCount(@AuthenticationPrincipal CurrentUser user) {
        return new UnreadCount(notificationService.unreadCount(user.id()));
    }

    @PutMapping("/{id}/read")
    @PreAuthorize("isAuthenticated()")
    public NotificationResponse markRead(@AuthenticationPrincipal CurrentUser user, @PathVariable Long id) {
        return notificationService.markRead(user.id(), id);
    }

    @PutMapping("/read-all")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markAllRead(@AuthenticationPrincipal CurrentUser user) {
        notificationService.markAllRead(user.id());
    }
}
