package com.gabriele.spotifyai.infrastructure.web.filter;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Rate limiting placeholder interceptor.
 *
 * <p>Production implementation should use Redis-backed token bucket
 * or Bucket4j with per-user limits. Current skeleton logs and passes through.
 *
 * <p>Planned limits:
 * <ul>
 *   <li>Playlist generation: 10 requests / hour / user</li>
 *   <li>Refinement: 30 requests / hour / user</li>
 *   <li>History: 60 requests / minute / user</li>
 * </ul>
 */
@Slf4j
@Component
public class RateLimitInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // TODO: implement token bucket rate limiting per authenticated user
        // TODO: return 429 with Retry-After header when limit exceeded
        log.trace("Rate limit check passed for {}", request.getRequestURI());
        return true;
    }
}
