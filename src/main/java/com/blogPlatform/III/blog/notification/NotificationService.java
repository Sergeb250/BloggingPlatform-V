package com.blogPlatform.III.blog.notification;

import com.blogPlatform.III.blog.config.AsyncConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

// Notification dispatch, off the request thread:
// - AFTER_COMMIT: the author is told only about a comment or review that was really saved (a rolled-back one
//   sends nothing)
// - @Async on the notification pool: adding a comment answers at once; the delivery (simulated by a delay, like
//   a slow e-mail server) happens on a notify-* thread
@Slf4j
@Service
public class NotificationService {

    // read on every delivery, changed almost never (register): copy-on-write fits, readers never lock and never
    // see a half-changed list
    private final List<NotificationChannel> channels;
    private final Duration deliveryDelay;
    private final Clock clock;
    private final AtomicLong ids = new AtomicLong();

    public NotificationService(List<NotificationChannel> channels,
                               @Value("${app.notifications.delivery-delay:200ms}") Duration deliveryDelay,
                               Clock clock) {
        this.channels = new CopyOnWriteArrayList<>(channels);
        this.deliveryDelay = deliveryDelay;
        this.clock = clock;
    }

    @Async(AsyncConfig.NOTIFICATIONS)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onCommentAdded(CommentAddedEvent event) {
        if (event.postAuthorId().equals(event.commenterId())) {
            return;   // no notification for a comment on your own post
        }
        dispatch(event.postAuthorId(), "COMMENT", event.postId(),
                event.commenterUsername() + " commented on your post \"" + event.postTitle() + "\"");
    }

    @Async(AsyncConfig.NOTIFICATIONS)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onReviewAdded(ReviewAddedEvent event) {
        if (event.postAuthorId().equals(event.reviewerId())) {
            return;
        }
        dispatch(event.postAuthorId(), "REVIEW", event.postId(),
                event.reviewerUsername() + " rated your post \"" + event.postTitle() + "\" " + event.rating() + "/5");
    }

    public void register(NotificationChannel channel) {
        channels.add(channel);
    }

    private void dispatch(Long recipientId, String type, Long postId, String message) {
        simulateDelivery();
        Notification notification = new Notification(ids.incrementAndGet(), recipientId, type, postId, message,
                clock.instant());
        for (NotificationChannel channel : channels) {
            channel.deliver(notification);
        }
    }

    private void simulateDelivery() {
        if (deliveryDelay.isZero()) {
            return;
        }
        try {
            Thread.sleep(deliveryDelay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
