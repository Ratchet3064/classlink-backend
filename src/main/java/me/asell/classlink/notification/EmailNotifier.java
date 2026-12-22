package me.asell.classlink.notification;

import me.asell.classlink.notification.EmailSender.EmailMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Emails each new notification, but only after the change it describes was saved (AFTER_COMMIT).
 * If the transaction rolls back, Spring drops the event and no email goes out.
 */
@Component
public class EmailNotifier {

    private static final Logger log = LoggerFactory.getLogger(EmailNotifier.class);

    private final EmailSender emailSender;

    public EmailNotifier(EmailSender emailSender) {
        this.emailSender = emailSender;
    }

    /** Published by NotificationService for every notification it saves. */
    public record NotificationSaved(Long userId, String email, String title, String body) {
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onNotificationSaved(NotificationSaved event) {
        if (event.email() == null) {
            return; // e.g. a student who logs in with their code and has no email address
        }
        try {
            emailSender.send(new EmailMessage(event.userId(), event.email(), event.title(), event.body()));
        } catch (RuntimeException e) {
            // The notification is already saved and shows in the app; a failed email must not hide that.
            log.error("Could not email user {}", event.userId(), e);
        }
    }
}
