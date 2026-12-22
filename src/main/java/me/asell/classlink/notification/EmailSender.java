package me.asell.classlink.notification;

/**
 * Sends one email. The only implementation today is {@link LogEmailSender}; real email (SMTP)
 * means adding another implementation of this interface, and nothing else changes.
 */
public interface EmailSender {

    void send(EmailMessage message);

    /** {@code userId} is the recipient's login, for logging without personal data. */
    record EmailMessage(Long userId, String to, String subject, String text) {
    }
}
