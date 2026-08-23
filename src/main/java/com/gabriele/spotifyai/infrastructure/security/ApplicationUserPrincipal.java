package com.gabriele.spotifyai.infrastructure.security;

import com.gabriele.spotifyai.domain.user.AuthenticatedUser;
import com.gabriele.spotifyai.domain.user.UserId;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.user.OAuth2User;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Application security principal linking Spring Security to the local {@link UserId}.
 *
 * <p>Never expose OAuth access or refresh tokens via this principal.
 */
@Getter
public class ApplicationUserPrincipal implements OAuth2User {

    private static final String ROLE_USER = "ROLE_USER";

    private final UserId userId;
    private final String spotifyUserId;
    private final String displayName;
    private final Map<String, Object> attributes;
    private final Collection<? extends GrantedAuthority> authorities;

    private ApplicationUserPrincipal(
            UserId userId,
            String spotifyUserId,
            String displayName,
            Map<String, Object> attributes) {
        this.userId = userId;
        this.spotifyUserId = spotifyUserId;
        this.displayName = displayName;
        this.attributes = attributes;
        this.authorities = List.of(new SimpleGrantedAuthority(ROLE_USER));
    }

    /**
     * Creates a principal from an authenticated application user.
     *
     * @param user           authenticated user read model
     * @param oauthAttributes original OAuth2 attributes from Spotify (must not contain tokens)
     * @return application security principal
     */
    public static ApplicationUserPrincipal from(AuthenticatedUser user, Map<String, Object> oauthAttributes) {
        Map<String, Object> safeAttributes = oauthAttributes != null ? new HashMap<>(oauthAttributes) : new HashMap<>();
        safeAttributes.put("applicationUserId", user.userId().value().value().toString());
        return new ApplicationUserPrincipal(
                user.userId(),
                user.profile().spotifyUserId(),
                user.profile().displayName(),
                Map.copyOf(safeAttributes));
    }

    @Override
    public Map<String, Object> getAttributes() {
        return attributes;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getName() {
        return spotifyUserId;
    }
}
