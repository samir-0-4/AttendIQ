package com.attendiq.config;

import com.attendiq.common.RateLimitService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DemoApiFilterTest {
    private final DemoApiFilter filter = new DemoApiFilter(new RateLimitService());

    @ParameterizedTest
    @CsvSource({
            "PUT, /api/v1/settings",
            "DELETE, /api/v1/departments/1",
            "POST, /api/v1/auth/logout-all",
            "POST, /api/v1/auth/register",
            "POST, /api/v1/auth/mfa/setup",
            "POST, /api/v1/people/student",
            "POST, /api/v1/attendance/mark",
            "POST, /api/v1/recognition/enroll",
            "POST, /api/v1/excuses",
            "POST, /api/v1/readiness",
            "GET, /ws"
    })
    void blocksChangesBeforeRequestHandlers(String method, String path) throws Exception {
        var request = new MockHttpServletRequest(method, path);
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("read-only sample data"));
        assertNull(chain.getRequest());
    }

    @ParameterizedTest
    @CsvSource({
            "POST, /api/v1/auth/login",
            "POST, /api/v1/auth/refresh",
            "POST, /api/v1/auth/logout",
            "POST, /api/v1/assistant/ask",
            "POST, /api/v1/calculator/attendance",
            "GET, /api/v1/settings",
            "GET, /api/v1/readiness"
    })
    void forwardsDemoReadsAndSessionActionsToNormalSecurity(String method, String path) throws Exception {
        var chain = new MockFilterChain();
        filter.doFilter(new MockHttpServletRequest(method, path), new MockHttpServletResponse(), chain);

        assertNotNull(chain.getRequest());
    }

    @Test
    void limitsSessionCreationWithoutThrottlingReadiness() throws Exception {
        for (int i = 0; i < 40; i++) {
            var chain = new MockFilterChain();
            filter.doFilter(new MockHttpServletRequest("POST", "/api/v1/auth/login"),
                    new MockHttpServletResponse(), chain);
            assertNotNull(chain.getRequest());
        }

        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();
        filter.doFilter(new MockHttpServletRequest("POST", "/api/v1/auth/login"), response, chain);
        assertEquals(429, response.getStatus());
        assertEquals("60", response.getHeader("Retry-After"));
        assertNull(chain.getRequest());

        filter.doFilter(new MockHttpServletRequest("GET", "/api/v1/readiness"),
                new MockHttpServletResponse(), chain);
        assertNotNull(chain.getRequest());
    }
}
