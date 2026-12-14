package com.kinly.backend.consent;

import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
final class SharingGrantController {
    private final SharingGrantService grants;

    SharingGrantController(SharingGrantService grants) {
        this.grants = grants;
    }

    @GetMapping("/api/v1/circles/{circleId}/sharing-grant")
    ResponseEntity<SharingGrantService.GrantView> get(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("circleId") UUID circleId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(grants.get(jwt, circleId));
    }

    @PutMapping("/api/v1/circles/{circleId}/sharing-grant")
    ResponseEntity<SharingGrantService.GrantView> change(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("circleId") UUID circleId,
            @RequestBody(required = false) SharingGrantRequests.Change request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(grants.change(jwt, circleId, request));
    }

    @ExceptionHandler(ConsentFailure.class)
    ResponseEntity<Map<String, String>> failure(ConsentFailure failure) {
        HttpStatus status = switch (failure.code()) {
            case "CIRCLE_NOT_FOUND" -> HttpStatus.NOT_FOUND;
            case "SHARING_VERSION_CONFLICT" -> HttpStatus.CONFLICT;
            default -> HttpStatus.BAD_REQUEST;
        };
        String message = switch (failure.code()) {
            case "CIRCLE_NOT_FOUND" -> "Circle unavailable";
            case "SHARING_VERSION_CONFLICT" -> "Sharing choice changed on another device";
            case "AUDIENCE_CONFIRMATION_REQUIRED" -> "Confirm the sharing audience";
            default -> "Sharing choice is invalid";
        };
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(Map.of("code", failure.code(), "message", message));
    }
}
