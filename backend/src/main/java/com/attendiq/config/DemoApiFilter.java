package com.attendiq.config;

import com.attendiq.common.BusinessException;
import com.attendiq.common.RateLimitService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

final class DemoApiFilter extends OncePerRequestFilter {

    private static final String API_PREFIX = "/api/v1/";
    private static final Set<String> SESSION_ACTIONS = Set.of(
            API_PREFIX + "auth/login", API_PREFIX + "auth/refresh", API_PREFIX + "auth/logout");
    private static final Set<String> READ_ONLY_ACTIONS = Set.of(
            API_PREFIX + "assistant/ask", API_PREFIX + "calculator/attendance");
    private static final Set<String> READ_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    private final RateLimitService rateLimit;

    DemoApiFilter(RateLimitService rateLimit) {
        this.rateLimit = rateLimit;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String method = request.getMethod();
        if (path.equals("/ws") || path.startsWith("/ws/") || path.startsWith("/ws-sockjs")) {
            readOnly(response);
            return;
        }
        boolean readiness = path.equals(API_PREFIX + "readiness") && READ_METHODS.contains(method);
        if (!path.startsWith(API_PREFIX) || readiness || "OPTIONS".equals(method)) {
            chain.doFilter(request, response);
            return;
        }

        boolean sessionAction = "POST".equals(method) && SESSION_ACTIONS.contains(path);
        boolean readOnlyAction = "POST".equals(method) && READ_ONLY_ACTIONS.contains(path);
        if (!READ_METHODS.contains(method) && !sessionAction && !readOnlyAction) {
            readOnly(response);
            return;
        }
        try {
            if (sessionAction) {
                rateLimit.checkLimit("demo-session:" + path, 40, 60);
            } else {
                rateLimit.checkLimit("demo-reads", 600, 60);
                if (generatesDownload(path)) {
                    rateLimit.checkLimit("demo-exports", 20, 60);
                }
            }
        } catch (BusinessException limit) {
            response.setHeader(HttpHeaders.RETRY_AFTER, "60");
            error(response, HttpStatus.TOO_MANY_REQUESTS.value(), "The public demo is busy. Please try again in a minute.");
            return;
        }
        chain.doFilter(request, response);
    }

    private static boolean generatesDownload(String path) {
        return path.equals(API_PREFIX + "reports/attendance/export")
                || path.equals(API_PREFIX + "people/student-import/template")
                || (path.startsWith(API_PREFIX + "attendance/session/") && path.endsWith("/excel-template"));
    }

    private static void readOnly(HttpServletResponse response) throws IOException {
        error(response, HttpServletResponse.SC_FORBIDDEN, "The public demo uses read-only sample data.");
    }

    private static void error(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.getWriter().write("{\"success\":false,\"message\":\"" + message + "\"}");
    }
}
