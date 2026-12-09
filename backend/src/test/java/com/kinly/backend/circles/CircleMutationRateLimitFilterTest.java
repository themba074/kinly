package com.kinly.backend.circles;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CircleMutationRateLimitFilterTest {
    @Test
    void missingRateLimitStateFailsMutationClosedWithoutEchoingCredential() throws Exception {
        StringRedisTemplate redis = org.mockito.Mockito.mock(StringRedisTemplate.class);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/circles");
        request.setRemoteAddr("192.0.2.83");
        request.addHeader("Authorization", "Bearer sensitive-test-value");
        MockHttpServletResponse response = new MockHttpServletResponse();
        new CircleMutationRateLimitFilter(redis).doFilter(request, response, new MockFilterChain());
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString()).contains("CIRCLES_UNAVAILABLE")
                .doesNotContain("sensitive-test-value");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }
}
