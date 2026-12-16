package org.opentenancy.desktop;

import org.opentenancy.shared.text.Strings;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * The desktop app serves the frontend itself (requirement 100): the built Angular files from
 * {@code app.desktop.frontend-dir}, client-side routes answered with {@code index.html}, and {@code /config.json} with
 * the backend as OIDC authority. The headers follow the nginx configuration of the frontend image (requirement 089).
 */
@Configuration(proxyBeanMethods = false)
@Profile("desktop")
class DesktopWebConfig implements WebMvcConfigurer {

    static final String CONTENT_SECURITY_POLICY = "default-src 'self'; script-src 'self'; "
            + "style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self'; connect-src 'self'; "
            + "frame-src 'self' blob:; worker-src 'self' blob:; object-src 'none'; base-uri 'self'; "
            + "form-action 'self'; frame-ancestors 'none'";

    private final Path frontend;

    DesktopWebConfig(@Value("${app.desktop.frontend-dir}") String frontendDir) {
        this.frontend = Path.of(frontendDir).toAbsolutePath().normalize();
    }

    /** Everything outside the API: frontend files, login assets, the health check; open to everyone. */
    @Bean
    @Order(3)
    SecurityFilterChain frontendChain(HttpSecurity http) throws Exception {
        http.securityMatcher(request -> !request.getRequestURI().startsWith(request.getContextPath() + "/api/"))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                // Static files only; the login form has its own chain with CSRF protection.
                .csrf(csrf -> csrf.disable()) // NOSONAR S4502: static files only
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .permissionsPolicyHeader(permissions -> permissions.policy(
                                "camera=(self), microphone=(), geolocation=(), payment=(), usb=()")));
        return http.build();
    }

    /** The root has no resource path, which resource handlers refuse; it shows the app as well. */
    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addViewController("/").setViewName("forward:/index.html");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/login/assets/**").addResourceLocations("classpath:/desktop-login/")
                .setCacheControl(CacheControl.noCache());
        registry.addResourceHandler("/**")
                .addResourceLocations(new FileSystemResource(frontend.toString() + "/"))
                .setCacheControl(CacheControl.noCache())
                .resourceChain(false)
                .addResolver(new SinglePageResolver());
    }

    /** Files of the build, or index.html for a client-side route (a path without a file extension). */
    private static final class SinglePageResolver extends PathResourceResolver {

        @Override
        protected Resource getResource(String path, Resource location) throws IOException {
            Resource found = super.getResource(path, location);
            if (found != null) {
                return found;
            }
            boolean route = !path.startsWith("api/") && !path.substring(path.lastIndexOf('/') + 1).contains(".");
            return route ? super.getResource("index.html", location) : null;
        }
    }

    /** The runtime configuration of the Angular app (frontend/src/app/core/runtime-config.ts). */
    @RestController
    @Profile("desktop")
    static class RuntimeConfigController {

        private final String authority;
        private final String version;

        RuntimeConfigController(@Value("${app.public-url}") String publicUrl, ObjectProvider<BuildProperties> build) {
            this.authority = Strings.stripTrailing(publicUrl, '/');
            this.version = Optional.ofNullable(build.getIfAvailable()).map(BuildProperties::getVersion)
                    .orElse("unknown");
        }

        @GetMapping("/config.json")
        ResponseEntity<Map<String, String>> config() {
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .body(Map.of("oidcAuthority", authority, "version", version, "mode", "desktop"));
        }
    }
}
