package com.atharva.wallet.security;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;

import com.atharva.wallet.common.ApiError;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Fixed-window rate limiter per user, backed by a Redis counter that expires after a minute.
 * If Redis is unavailable the request is allowed (fail open), so a cache outage never blocks payments.
 */
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final int limitPerMinute;

    public RateLimitFilter(StringRedisTemplate redis, ObjectMapper objectMapper, int limitPerMinute) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.limitPerMinute = limitPerMinute;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthUser user && isOverLimit(user.id())) {
            HttpStatus status = HttpStatus.TOO_MANY_REQUESTS;
            response.setStatus(status.value());
            response.setHeader("Retry-After", "60");
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            objectMapper.writeValue(response.getOutputStream(), ApiError.of(status.value(), status.getReasonPhrase(),
                    "Rate limit of " + limitPerMinute + " requests per minute exceeded", request.getRequestURI()));
            return;
        }
        chain.doFilter(request, response);
    }

    private boolean isOverLimit(Long userId) {
        String key = "rate:" + userId + ":" + Instant.now().getEpochSecond() / 60;
        try {
            Long count = redis.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redis.expire(key, Duration.ofMinutes(1));
            }
            return count != null && count > limitPerMinute;
        } catch (DataAccessException ex) {
            log.warn("Rate limiter skipped: Redis unavailable ({})", ex.getMessage());
            return false;
        }
    }
}
