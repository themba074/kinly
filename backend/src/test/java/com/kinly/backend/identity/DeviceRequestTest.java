package com.kinly.backend.identity;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class DeviceRequestTest {
    @Test
    void acceptsBoundedPlatformMetadata() {
        assertThatCode(() -> new DeviceRequest("installation-1", "ANDROID", "1.0.0",
                "push-ref").validate()).doesNotThrowAnyException();
    }

    @Test
    void rejectsInvalidOrOversizedMetadata() {
        assertThatThrownBy(() -> new DeviceRequest("", "ANDROID", "1.0.0", null).validate())
                .isInstanceOf(IdentityFailure.class)
                .hasMessage("INVALID_DEVICE");
        assertThatThrownBy(() -> new DeviceRequest("installation-1", "WEB", "1.0.0", null)
                .validate()).isInstanceOf(IdentityFailure.class);
        assertThatThrownBy(() -> new DeviceRequest("installation-1", "IOS", "", null)
                .validate()).isInstanceOf(IdentityFailure.class);
    }
}
