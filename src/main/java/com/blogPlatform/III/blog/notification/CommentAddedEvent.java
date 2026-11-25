package com.blogPlatform.III.blog.notification;

// published by CommentService.add inside its transaction; listeners run after the commit.
// Carries everything the listeners need, so they never read the database again.
public record CommentAddedEvent(Long postId, String postTitle, Long postAuthorId,
                                Long commentId, Long commenterId, String commenterUsername) {
}
