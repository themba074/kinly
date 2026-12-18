package com.kinly.backend.location;

import java.time.Instant;
import java.util.Map;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
final class LocationController {
    private final LocationService locations;

    LocationController(LocationService locations) { this.locations = locations; }

    @PostMapping("/api/v1/circles/{circleId}/location-samples")
    ResponseEntity<LocationService.UploadView> upload(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("circleId") UUID circleId, @RequestBody LocationRequests.Sample sample) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(locations.upload(jwt, circleId, sample));
    }

    @PostMapping("/api/v1/circles/{circleId}/location-samples:batch")
    ResponseEntity<LocationService.BatchView> uploadBatch(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("circleId") UUID circleId, @RequestBody BatchRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(locations.uploadBatch(jwt, circleId, request.samples()));
    }

    @GetMapping("/api/v1/live-location-subscriptions")
    ResponseEntity<LiveLocationContracts.SubscriptionView> subscribe(@AuthenticationPrincipal Jwt jwt,
            @org.springframework.web.bind.annotation.RequestParam("protocolVersion") int protocolVersion) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(locations.subscribe(jwt, protocolVersion));
    }

    @GetMapping("/api/v1/circles/{circleId}/members/{subjectId}/location")
    ResponseEntity<?> read(@AuthenticationPrincipal Jwt jwt, @PathVariable("circleId") UUID circleId,
            @PathVariable("subjectId") UUID subjectId) {
        return locations.read(jwt, circleId, subjectId)
                .<ResponseEntity<?>>map(value -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND).cacheControl(CacheControl.noStore())
                        .body(Map.of("code", "LOCATION_UNAVAILABLE", "message", "Location unavailable")));
    }

    record BatchRequest(List<LocationRequests.Sample> samples) { }

    @ExceptionHandler(LocationFailure.class)
    ResponseEntity<Map<String, String>> failure(LocationFailure failure) {
        HttpStatus status = "LOCATION_NOT_AUTHORIZED".equals(failure.code())
                ? HttpStatus.NOT_FOUND : HttpStatus.BAD_REQUEST;
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(Map.of("code", failure.code(), "message", "Location sample unavailable"));
    }
}
