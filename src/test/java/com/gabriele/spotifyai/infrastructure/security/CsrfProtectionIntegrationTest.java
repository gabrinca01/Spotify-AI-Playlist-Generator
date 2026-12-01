package com.gabriele.spotifyai.infrastructure.security;

import com.gabriele.spotifyai.domain.user.AuthenticatedUser;
import com.gabriele.spotifyai.domain.user.SpotifyProfile;
import com.gabriele.spotifyai.domain.user.UserId;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2AccessTokenResponse;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oauth2Login;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * CSRF, CORS and token-lifecycle behavior of the real security filter chain.
 *
 * <p>Tokens are obtained the way a browser does ({@code GET /api/v1/csrf} plus the
 * {@code XSRF-TOKEN} cookie) instead of Spring Security's {@code csrf()} test shortcut, so the
 * production token repository and request handler are exercised. The OAuth callback test runs
 * the real login filters with Spotify's token and user-info endpoints replaced by test beans.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "oauth"})
@DisplayName("CSRF Protection Integration")
class CsrfProtectionIntegrationTest {

    private static final String CSRF_ENDPOINT = "/api/v1/csrf";
    private static final String CSRF_COOKIE = "XSRF-TOKEN";
    private static final String CSRF_HEADER = "X-XSRF-TOKEN";
    private static final String PREFERENCES = "/api/v1/users/me/preferences";
    private static final String PROFILE = PREFERENCES + "/profile";
    private static final String ALLOWED_ORIGIN = "http://127.0.0.1:3000";

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("shouldKeepProtectedEndpointUnauthorizedWhenUnauthenticated")
    void shouldKeepProtectedEndpointUnauthorizedWhenUnauthenticated() throws Exception {
        mockMvc.perform(get(PREFERENCES)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("shouldAllowAuthenticatedGetWithoutCsrfToken")
    void shouldAllowAuthenticatedGetWithoutCsrfToken() throws Exception {
        mockMvc.perform(get(PREFERENCES).with(login())).andExpect(status().isOk());
    }

    @Test
    @DisplayName("shouldIssueReadableLaxCsrfCookieWithoutSessionOrCredentials")
    void shouldIssueReadableLaxCsrfCookieWithoutSessionOrCredentials() throws Exception {
        MvcResult result = mockMvc.perform(get(CSRF_ENDPOINT)).andExpect(status().isOk()).andReturn();

        Cookie cookie = result.getResponse().getCookie(CSRF_COOKIE);
        assertThat(cookie).isNotNull();
        assertThat(cookie.isHttpOnly()).as("frontend must be able to read the CSRF cookie").isFalse();
        assertThat(cookie.getPath()).isEqualTo("/");
        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Lax");
        Map<String, Object> body = JsonPath.read(result.getResponse().getContentAsString(), "$");
        assertThat(body).containsOnlyKeys("headerName", "parameterName", "token");
        assertThat(body.get("headerName")).isEqualTo(CSRF_HEADER);
        assertThat(result.getRequest().getSession(false)).as("anonymous token request creates no session").isNull();
    }

    @Test
    @DisplayName("shouldRejectStateChangingRequestsWithoutCsrfToken")
    void shouldRejectStateChangingRequestsWithoutCsrfToken() throws Exception {
        mockMvc.perform(put(PROFILE).with(login()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete(PREFERENCES).with(login()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(PROFILE).with(login()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("shouldRejectCookieWithoutMatchingHeader")
    void shouldRejectCookieWithoutMatchingHeader() throws Exception {
        Cookie csrfCookie = fetchCsrf().cookie();

        mockMvc.perform(put(PROFILE).with(login()).cookie(csrfCookie)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("shouldRejectInvalidCsrfToken")
    void shouldRejectInvalidCsrfToken() throws Exception {
        Cookie csrfCookie = fetchCsrf().cookie();

        mockMvc.perform(put(PROFILE).with(login()).cookie(csrfCookie).header(CSRF_HEADER, "not-the-token")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete(PREFERENCES).with(login()).cookie(csrfCookie).header(CSRF_HEADER, "not-the-token"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("shouldRejectHeaderTokenWithoutCsrfCookie")
    void shouldRejectHeaderTokenWithoutCsrfCookie() throws Exception {
        String tokenFromAnotherBrowser = fetchCsrf().cookie().getValue();

        mockMvc.perform(put(PROFILE).with(login()).header(CSRF_HEADER, tokenFromAnotherBrowser)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("shouldAcceptCookieValueEchoedInHeader")
    void shouldAcceptCookieValueEchoedInHeader() throws Exception {
        Cookie csrfCookie = fetchCsrf().cookie();
        RequestPostProcessor user = login();

        mockMvc.perform(put(PROFILE).with(user).cookie(csrfCookie).header(CSRF_HEADER, csrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"preferredGenres\": [\"jazz\"]}"))
                .andExpect(status().isOk());
        mockMvc.perform(delete(PREFERENCES).with(user).cookie(csrfCookie).header(CSRF_HEADER, csrfCookie.getValue()))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("shouldAcceptMaskedTokenFromCsrfEndpoint")
    void shouldAcceptMaskedTokenFromCsrfEndpoint() throws Exception {
        CsrfPair csrf = fetchCsrf();
        assertThat(csrf.maskedToken()).isNotEqualTo(csrf.cookie().getValue());

        mockMvc.perform(put(PROFILE).with(login()).cookie(csrf.cookie()).header(CSRF_HEADER, csrf.maskedToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"preferredGenres\": [\"jazz\"]}"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("shouldStillValidateRequestBodyAfterCsrfPasses")
    void shouldStillValidateRequestBodyAfterCsrfPasses() throws Exception {
        Cookie csrfCookie = fetchCsrf().cookie();

        mockMvc.perform(put(PROFILE).with(login()).cookie(csrfCookie).header(CSRF_HEADER, csrfCookie.getValue())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"preferredDecades\": [1995]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("shouldRejectLogoutWithoutCsrfToken")
    void shouldRejectLogoutWithoutCsrfToken() throws Exception {
        mockMvc.perform(post("/logout").with(login())).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("shouldLogoutWithValidCsrfTokenAndClearIt")
    void shouldLogoutWithValidCsrfTokenAndClearIt() throws Exception {
        Cookie csrfCookie = fetchCsrf().cookie();

        MvcResult result = mockMvc.perform(post("/logout").with(login())
                        .cookie(csrfCookie).header(CSRF_HEADER, csrfCookie.getValue()))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        assertThat(result.getResponse().getCookie(CSRF_COOKIE)).isNotNull()
                .satisfies(cleared -> assertThat(cleared.getMaxAge()).isZero());
        Cookie fresh = fetchCsrf().cookie();
        assertThat(fresh.getValue()).isNotBlank().isNotEqualTo(csrfCookie.getValue());
    }

    @Test
    @DisplayName("shouldStillRedirectToSpotifyForOAuthLogin")
    void shouldStillRedirectToSpotifyForOAuthLogin() throws Exception {
        mockMvc.perform(get("/oauth2/authorization/spotify"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string(HttpHeaders.LOCATION,
                        org.hamcrest.Matchers.containsString("accounts.spotify.com")));
    }

    @Test
    @DisplayName("shouldRotateCsrfTokenOnOAuthLoginAndLogout")
    void shouldRotateCsrfTokenOnOAuthLoginAndLogout() throws Exception {
        Cookie anonymousToken = fetchCsrf().cookie();

        MvcResult authorization = mockMvc.perform(get("/oauth2/authorization/spotify").cookie(anonymousToken))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        Map<String, String> query = UriComponentsBuilder
                .fromUriString(authorization.getResponse().getRedirectedUrl()).build().getQueryParams().toSingleValueMap();
        Cookie authorizationRequest = authorization.getResponse()
                .getCookie(CookieOAuth2AuthorizationRequestRepository.COOKIE_NAME);
        String redirectUri = UriComponentsBuilder.fromUriString(
                java.net.URLDecoder.decode(query.get("redirect_uri"), java.nio.charset.StandardCharsets.UTF_8))
                .queryParam("code", "fake-authorization-code")
                .queryParam("state", java.net.URLDecoder.decode(query.get("state"), java.nio.charset.StandardCharsets.UTF_8))
                .encode().build().toUriString();

        MvcResult callback = mockMvc.perform(get(java.net.URI.create(redirectUri))
                        .cookie(authorizationRequest, anonymousToken))
                .andExpect(redirectedUrl("/?logged_in=true"))
                .andReturn();
        MockHttpSession session = (MockHttpSession) callback.getRequest().getSession(false);
        assertThat(session).isNotNull();
        assertThat(session.getAttribute("SPRING_SECURITY_CONTEXT")).as("login established a session").isNotNull();
        assertThat(callback.getResponse().getCookie(CSRF_COOKIE)).as("pre-login token cleared")
                .isNotNull().satisfies(cleared -> assertThat(cleared.getMaxAge()).isZero());

        Cookie authenticatedToken = fetchCsrf(session).cookie();
        assertThat(authenticatedToken.getValue()).isNotEqualTo(anonymousToken.getValue());

        mockMvc.perform(post("/logout").session(session)
                        .cookie(authenticatedToken).header(CSRF_HEADER, anonymousToken.getValue()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/logout").session(session)
                        .cookie(authenticatedToken).header(CSRF_HEADER, authenticatedToken.getValue()))
                .andExpect(status().is3xxRedirection());
        assertThat(fetchCsrf().cookie().getValue()).isNotEqualTo(authenticatedToken.getValue());
    }

    @Test
    @DisplayName("shouldAnswerPreflightForAllowedOriginIncludingCsrfHeader")
    void shouldAnswerPreflightForAllowedOriginIncludingCsrfHeader() throws Exception {
        mockMvc.perform(options(PROFILE)
                        .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PUT")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "content-type,x-xsrf-token"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ALLOWED_ORIGIN))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"));
    }

    @Test
    @DisplayName("shouldRejectPreflightFromUnknownOrigin")
    void shouldRejectPreflightFromUnknownOrigin() throws Exception {
        mockMvc.perform(options(PROFILE)
                        .header(HttpHeaders.ORIGIN, "https://attacker.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PUT"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    private CsrfPair fetchCsrf() throws Exception {
        return fetchCsrf(null);
    }

    private CsrfPair fetchCsrf(MockHttpSession session) throws Exception {
        var request = get(CSRF_ENDPOINT);
        if (session != null) {
            request.session(session);
        }
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        Cookie cookie = result.getResponse().getCookie(CSRF_COOKIE);
        assertThat(cookie).as("XSRF-TOKEN cookie issued").isNotNull();
        String masked = JsonPath.read(result.getResponse().getContentAsString(), "$.token");
        return new CsrfPair(cookie, masked);
    }

    private static RequestPostProcessor login() {
        UserId userId = UserId.generate();
        String spotifyId = "spotify-" + userId.value();
        var principal = ApplicationUserPrincipal.from(
                new AuthenticatedUser(userId, SpotifyProfile.builder().spotifyUserId(spotifyId).build()),
                Map.of("id", spotifyId));
        return oauth2Login().oauth2User(principal);
    }

    private record CsrfPair(Cookie cookie, String maskedToken) {
    }

    @TestConfiguration
    static class FakeSpotifyOAuthEndpoints {

        @Bean
        OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> fakeSpotifyTokenEndpoint() {
            return grantRequest -> OAuth2AccessTokenResponse.withToken("fake-access-token")
                    .tokenType(OAuth2AccessToken.TokenType.BEARER)
                    .expiresIn(3600)
                    .build();
        }

        @Bean
        OAuth2UserService<OAuth2UserRequest, OAuth2User> fakeSpotifyUserInfoEndpoint() {
            return userRequest -> new DefaultOAuth2User(
                    List.of(new SimpleGrantedAuthority("ROLE_USER")), Map.of("id", "spotify-csrf-user"), "id");
        }
    }
}
