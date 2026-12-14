package com.kinly.backend.consent;

final class ConsentFailure extends RuntimeException {
    private final String code;

    ConsentFailure(String code) {
        super(code);
        this.code = code;
    }

    String code() {
        return code;
    }
}
