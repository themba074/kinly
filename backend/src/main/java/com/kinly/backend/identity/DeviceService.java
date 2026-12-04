package com.kinly.backend.identity;

import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class DeviceService {
    private final IdentityService identity;
    private final DeviceRepository devices;

    DeviceService(IdentityService identity, DeviceRepository devices) {
        this.identity = identity;
        this.devices = devices;
    }

    @Transactional
    DeviceView register(Jwt jwt, DeviceRequest request) {
        request.validate();
        IdentityService.AuthenticatedAccount account = identity.authenticate(jwt);
        return view(devices.register(account.id(), request, SessionKey.from(jwt)));
    }

    @Transactional(readOnly = true)
    List<DeviceView> list(Jwt jwt) {
        return devices.list(identity.authenticate(jwt).id()).stream().map(this::view).toList();
    }

    @Transactional
    void revoke(Jwt jwt, UUID deviceId) {
        IdentityService.AuthenticatedAccount account = identity.authenticateForRevocation(jwt);
        if (!devices.revoke(account.id(), deviceId, SessionKey.from(jwt))) {
            throw new IdentityFailure("DEVICE_NOT_FOUND");
        }
    }

    private DeviceView view(DeviceRepository.Device device) {
        return new DeviceView(device.id(), device.platform(), device.appVersion(),
                device.createdAt(), device.lastSeenAt(), device.revokedAt());
    }

    record DeviceView(UUID id, String platform, String appVersion, java.time.Instant createdAt,
            java.time.Instant lastSeenAt, java.time.Instant revokedAt) {
    }
}
