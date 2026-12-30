package io.github.danukabhathiya.salon.security;

import io.github.danukabhathiya.salon.common.Problems;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

/** Blocks other websites from using a visitor's refresh cookie. Non-browser clients send no Origin. */
class AuthOriginFilter extends OncePerRequestFilter {

    private final List<String> allowedOrigins;
    private final Problems problems;

    AuthOriginFilter(List<String> allowedOrigins, Problems problems) {
        this.allowedOrigins = allowedOrigins;
        this.problems = problems;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/v1/auth/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin != null && !allowedOrigins.contains(origin)) {
            problems.write(response, HttpStatus.FORBIDDEN, "ORIGIN_NOT_ALLOWED", "This website may not sign users in.");
            return;
        }
        chain.doFilter(request, response);
    }
}
