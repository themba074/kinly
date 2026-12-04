package com.kinly.backend.identity;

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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
final class IdentityController {
    private final IdentityService identity;
    private final DeviceService devices;

    IdentityController(IdentityService identity, DeviceService devices) {
        this.identity = identity;
        this.devices = devices;
    }

    @PostMapping("/api/v1/devices")
    ResponseEntity<DeviceService.DeviceView> registerDevice(@AuthenticationPrincipal Jwt jwt,
            @RequestBody DeviceRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(devices.register(jwt, request));
    }

    @GetMapping("/api/v1/devices")
    ResponseEntity<List<DeviceService.DeviceView>> listDevices(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(devices.list(jwt));
    }

    @DeleteMapping("/api/v1/devices/{deviceId}")
    ResponseEntity<Void> revokeDevice(@AuthenticationPrincipal Jwt jwt,
            @PathVariable("deviceId") UUID deviceId) {
        devices.revoke(jwt, deviceId);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @GetMapping("/api/v1/me")
    ResponseEntity<IdentityService.Profile> me(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(identity.me(jwt));
    }

    @ExceptionHandler(IdentityFailure.class)
    ResponseEntity<Map<String, String>> failure(IdentityFailure failure) {
        HttpStatus status = switch (failure.code()) {
            case "IDENTITY_UNAVAILABLE" -> HttpStatus.SERVICE_UNAVAILABLE;
            case "INVALID_DEVICE" -> HttpStatus.BAD_REQUEST;
            case "DEVICE_NOT_FOUND" -> HttpStatus.NOT_FOUND;
            case "SESSION_REVOKED" -> HttpStatus.UNAUTHORIZED;
            default -> HttpStatus.FORBIDDEN;
        };
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(Map.of("code", failure.code(), "message", "Profile unavailable"));
    }
}
