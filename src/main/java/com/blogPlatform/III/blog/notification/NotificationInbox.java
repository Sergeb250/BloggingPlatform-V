package com.blogPlatform.III.blog.notification;

import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// The in-app channel: the latest notifications of each user, newest first, in memory.
// Several notify-* threads deliver at the same time, and requests read while they do:
// - ConcurrentHashMap: computeIfAbsent creates one inbox per user even when two threads ask at once
// - synchronized on the user's inbox: "add, then trim to the limit" is one step; without the lock two threads
//   could both add before either trims (the inbox grows past the limit), and ArrayDeque itself is not thread-safe
@Component
public class NotificationInbox implements NotificationChannel {

    public static final int MAX_PER_USER = 50;

    private final Map<Long, Deque<Notification>> inboxes = new ConcurrentHashMap<>();

    @Override
    public void deliver(Notification notification) {
        Deque<Notification> inbox = inboxes.computeIfAbsent(notification.recipientId(), id -> new ArrayDeque<>());
        synchronized (inbox) {
            inbox.addFirst(notification);
            while (inbox.size() > MAX_PER_USER) {
                inbox.removeLast();
            }
        }
    }

    public List<Notification> read(Long userId) {
        Deque<Notification> inbox = inboxes.get(userId);
        if (inbox == null) {
            return List.of();
        }
        synchronized (inbox) {
            return List.copyOf(inbox);
        }
    }

    public int clear(Long userId) {
        Deque<Notification> inbox = inboxes.remove(userId);
        if (inbox == null) {
            return 0;
        }
        synchronized (inbox) {
            return inbox.size();
        }
    }
}
