package com.blogPlatform.III.blog.notification;

// one way of delivering a notification (in-app inbox, log, and later e-mail or push)
public interface NotificationChannel {

    void deliver(Notification notification);
}
