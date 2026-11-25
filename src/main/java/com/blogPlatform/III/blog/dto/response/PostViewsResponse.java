package com.blogPlatform.III.blog.dto.response;

// views stored in the database plus the ones counted in memory since the last flush
public record PostViewsResponse(Long postId, long views) {
}
