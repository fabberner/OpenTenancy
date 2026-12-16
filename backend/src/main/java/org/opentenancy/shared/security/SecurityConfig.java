package org.opentenancy.shared.security;

import org.opentenancy.shared.tenant.TenantContextFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * Stateless OAuth2 resource server (ADR-003): every API request needs a valid Keycloak access
 * token and a role in the application database. Everything not listed is denied. Finer rules per
 * operation use {@code @PreAuthorize} on the controller methods. Portal logins of tenants and owners reach only
 * {@code /api/v1/portal/**} (ADR-019). Without portal ({@code app.portal.enabled=false}, the desktop app) the portal
 * and invitation paths are closed. The desktop app puts its own login chains before this one (ADR-041).
 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
public class SecurityConfig {

    private static final Logger LOG = LoggerFactory.getLogger(SecurityConfig.class);

    private static final String[] APPLICATION_ROLES = {"ADMIN", "MANAGER", "CLERK", "ACCOUNTANT", "READONLY"};

    /** Paths of functions only a server offers: the portals and invitations by email (requirement 100). */
    private static final String[] SERVER_ONLY = {"/api/v1/portal/**", "/api/v1/portal-access/**",
            "/api/v1/invitations", "/api/v1/invitations/**"};

    @Bean
    @Order(Ordered.LOWEST_PRECEDENCE)
    SecurityFilterChain securityFilterChain(HttpSecurity http,
            Converter<Jwt, ? extends AbstractAuthenticationToken> authenticationConverter,
            @Value("${app.portal.enabled:true}") boolean portalEnabled) throws Exception {
        if (!portalEnabled) {
            http.authorizeHttpRequests(auth -> auth.requestMatchers(SERVER_ONLY).denyAll());
        }
        http
                // Bearer tokens only, no cookies or sessions: CSRF protection is not needed.
                .csrf(csrf -> csrf.disable()) // NOSONAR S4502: stateless bearer API
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/error").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                        // The installed version (requirement 080).
                        .requestMatchers(HttpMethod.GET, "/api/v1/system/version", "/api/v1/system/about").permitAll()
                        .requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/v3/api-docs.yaml",
                                "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        // The provider's login sends the browser back without a token; the state names the user
                        // (requirement 161).
                        .requestMatchers(HttpMethod.GET, "/api/v1/mailboxes/oauth/callback").permitAll()
                        // Public listing pages and applications of re-letting: secret links, no login (ADR-054).
                        .requestMatchers("/api/v1/public/**").permitAll()
                        // The personal calendar feed: calendar apps fetch it without login (ADR-052).
                        .requestMatchers(HttpMethod.GET, "/api/v1/calendar/feed/*.ics").permitAll()
                        // An invited login has no organization yet (requirement 022).
                        .requestMatchers(HttpMethod.POST, "/api/v1/invitations/lookup", "/api/v1/invitations/acceptance")
                        .authenticated()
                        // A login without portal account redeems an invitation or access code (requirement 027).
                        .requestMatchers(HttpMethod.POST, "/api/v1/portal-access/lookup",
                                "/api/v1/portal-access/redemption").authenticated()
                        // Tenants and owners use the portal API only; staff never use it (ADR-019).
                        .requestMatchers("/api/v1/portal/**").hasRole(PortalLogins.ROLE)
                        .requestMatchers("/api/**").hasAnyRole(APPLICATION_ROLES)
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(authenticationConverter)))
                // Refused requests leave a warning with the request id and the context (requirement 128).
                .exceptionHandling(exceptions -> exceptions.accessDeniedHandler(loggingAccessDeniedHandler()))
                .addFilterAfter(new TenantContextFilter(), BearerTokenAuthenticationFilter.class);
        return http.build();
    }

    private static AccessDeniedHandler loggingAccessDeniedHandler() {
        AccessDeniedHandler bearer = new BearerTokenAccessDeniedHandler();
        return (request, response, exception) -> {
            LOG.warn("Access refused");
            bearer.handle(request, response, exception);
        };
    }
}
