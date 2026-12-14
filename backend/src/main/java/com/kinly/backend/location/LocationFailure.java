package com.kinly.backend.location;

final class LocationFailure extends RuntimeException {
    private final String code;

    LocationFailure(String code) {
        this.code = code;
    }

    String code() {
        return code;
    }
}
