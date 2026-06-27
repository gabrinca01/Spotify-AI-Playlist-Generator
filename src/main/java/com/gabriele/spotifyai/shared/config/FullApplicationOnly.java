package com.gabriele.spotifyai.shared.config;

import org.springframework.context.annotation.Profile;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks beans that belong to the full application (persistence, playlists, AI).
 *
 * <p>Excluded when the {@code oauth} profile is active so the OAuth vertical slice
 * can run without a database or external AI dependencies.
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Profile("!oauth")
public @interface FullApplicationOnly {
}
