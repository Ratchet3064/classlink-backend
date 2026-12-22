package me.asell.classlink.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Email switched off: writes one line to the server log instead. Only the user id and the subject,
 * never the address or the text, because logs must not hold personal data about children.
 */
@Component
public class LogEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(LogEmailSender.class);

    @Override
    public void send(EmailMessage message) {
        log.info("Email to user {} (not sent, email is off): {}", message.userId(), message.subject());
    }
}
