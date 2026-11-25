package com.blogPlatform.III.blog.notification;

import java.time.Instant;

public record Notification(long id, Long recipientId, String type, Long postId, String message, Instant createdAt) {
}
