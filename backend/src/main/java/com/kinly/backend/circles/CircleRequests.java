package com.kinly.backend.circles;

import java.util.UUID;

final class CircleRequests {
    private CircleRequests() {
    }

    record Create(UUID requestId, String name) {
    }

    record Rename(String name) {
    }
}
