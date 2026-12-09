package com.kinly.backend.circles;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
final class CircleController {
    private final CircleService circles;

    CircleController(CircleService circles) {
        this.circles = circles;
    }

    @PostMapping("/api/v1/circles")
    ResponseEntity<CircleService.CircleView> create(@AuthenticationPrincipal Jwt jwt,
            @RequestBody(required = false) CircleRequests.Create request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(circles.create(jwt, request));
    }

    @GetMapping("/api/v1/circles")
    ResponseEntity<List<CircleService.CircleView>> list(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(circles.list(jwt));
    }

    @PatchMapping("/api/v1/circles/{circleId}")
    ResponseEntity<CircleService.CircleView> rename(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("circleId") UUID circleId,
            @RequestBody(required = false) CircleRequests.Rename request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(circles.rename(jwt, circleId, request));
    }

    @DeleteMapping("/api/v1/circles/{circleId}/members/me")
    ResponseEntity<Void> leave(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("circleId") UUID circleId) {
        circles.leave(jwt, circleId);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @DeleteMapping("/api/v1/circles/{circleId}")
    ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("circleId") UUID circleId) {
        circles.delete(jwt, circleId);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @ExceptionHandler(CircleFailure.class)
    ResponseEntity<Map<String, String>> failure(CircleFailure failure) {
        HttpStatus status = switch (failure.code()) {
            case "CIRCLE_NOT_FOUND" -> HttpStatus.NOT_FOUND;
            case "CIRCLE_LIMIT_REACHED" -> HttpStatus.CONFLICT;
            default -> HttpStatus.BAD_REQUEST;
        };
        String message = switch (failure.code()) {
            case "CIRCLE_NOT_FOUND" -> "Circle unavailable";
            case "OWNER_MUST_DELETE_OR_TRANSFER" -> "Owner must delete or transfer ownership";
            case "CIRCLE_LIMIT_REACHED" -> "Circle limit reached";
            default -> "Circle details are invalid";
        };
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(Map.of("code", failure.code(), "message", message));
    }
}
