package com.kinly.backend.identity;

record DeviceRequest(String installationId, String platform, String appVersion,
        String pushTokenReference) {
    void validate() {
        if (installationId == null || installationId.isBlank() || installationId.length() > 128
                || platform == null || (!platform.equals("ANDROID") && !platform.equals("IOS"))
                || appVersion == null || appVersion.isBlank() || appVersion.length() > 64
                || (pushTokenReference != null && pushTokenReference.length() > 128)) {
            throw new IdentityFailure("INVALID_DEVICE");
        }
    }
}
