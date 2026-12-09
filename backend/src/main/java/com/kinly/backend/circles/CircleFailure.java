package com.kinly.backend.circles;

final class CircleFailure extends RuntimeException {
    private final String code;

    CircleFailure(String code) {
        super(code);
        this.code = code;
    }

    String code() {
        return code;
    }
}
