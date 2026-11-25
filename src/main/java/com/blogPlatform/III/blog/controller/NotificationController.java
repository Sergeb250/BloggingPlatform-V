package com.blogPlatform.III.blog.controller;

import com.blogPlatform.III.blog.dto.response.ApiResponse;
import com.blogPlatform.III.blog.notification.Notification;
import com.blogPlatform.III.blog.notification.NotificationInbox;
import com.blogPlatform.III.blog.security.AuthUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@Tag(name = "Notifications", description = "In-app notifications of the logged-in user")
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationInbox inbox;

    @Operation(summary = "My notifications",
            description = "New comments and reviews on my posts, newest first (the last 50). Delivered "
                    + "asynchronously after the comment or review is saved. Any logged-in user.")
    @PreAuthorize("isAuthenticated()")
    @GetMapping
    public ResponseEntity<ApiResponse<List<Notification>>> mine(@AuthenticationPrincipal AuthUser me) {
        return ApiResponse.ok("Notifications retrieved successfully", inbox.read(me.id()));
    }

    @Operation(summary = "Clear my notifications", description = "Any logged-in user.")
    @PreAuthorize("isAuthenticated()")
    @DeleteMapping
    public ResponseEntity<ApiResponse<Integer>> clear(@AuthenticationPrincipal AuthUser me) {
        return ApiResponse.ok("Notifications cleared", inbox.clear(me.id()));
    }
}
