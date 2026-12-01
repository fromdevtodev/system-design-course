package com.fromdevtodev.northside.notifications.internal;

import com.fromdevtodev.northside.notifications.Notification;
import com.fromdevtodev.northside.notifications.NotificationSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Before extraction: a plain method call inside the same process. */
@Component
@ConditionalOnProperty(name = "notifications.mode", havingValue = "local", matchIfMissing = true)
class InProcessNotificationSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(InProcessNotificationSender.class);

    @Override
    public void send(Notification notification) {
        log.info("notification {} to {}: {}", notification.idempotencyKey(), notification.to(), notification.message());
    }
}
