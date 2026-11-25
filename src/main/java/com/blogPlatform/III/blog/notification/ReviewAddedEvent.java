package com.blogPlatform.III.blog.notification;

// published by ReviewService.add inside its transaction; listeners run after the commit
public record ReviewAddedEvent(Long postId, String postTitle, Long postAuthorId,
                               Long reviewId, Long reviewerId, String reviewerUsername, int rating) {
}
