package com.blogPlatform.III.blog.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

// stands in for an e-mail or push sender: one log line per delivered notification
@Component
public class LogNotificationChannel implements NotificationChannel {

    private static final Logger log = LoggerFactory.getLogger("NOTIFICATIONS");

    @Override
    public void deliver(Notification notification) {
        log.info("NOTIFY recipient={} type={} post={} id={}",
                notification.recipientId(), notification.type(), notification.postId(), notification.id());
    }
}
