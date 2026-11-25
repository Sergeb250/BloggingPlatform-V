package com.blogPlatform.III.blog.dto.response;

// activity counted since the app started
public record TrendingPostResponse(Long postId, String title, double score, long views, long comments, long reviews) {
}
