package com.szammam.security;

import java.time.Duration;
import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.szammam.identity.domain.Role;
import com.szammam.identity.repository.UserRepository;
import com.szammam.identity.service.SessionService;

/**
 * One stateless filter chain per API surface, each accepting only access tokens with its own audience, plus a last
 * chain that denies everything else (only health/info are public).
 *
 * <p>Spring's CSRF tokens are off because no endpoint authenticates with an ambient credential except the
 * refresh-token cookie, which is {@code SameSite=Strict}, scoped to {@code /auth}, and only accepted together with the
 * {@code X-Requested-With} header (see {@code RefreshCookies}), which only the allowed CORS origins may send.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
class SecurityConfig {

    private static final String[] ADMIN_ROLES = { Role.ADMIN, Role.OWNER };

    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final SessionService sessionService;
    private final SecurityProperties properties;

    SecurityConfig(JwtService jwtService, UserRepository userRepository, SessionService sessionService,
            SecurityProperties properties) {
        this.jwtService = jwtService;
        this.userRepository = userRepository;
        this.sessionService = sessionService;
        this.properties = properties;
    }

    /** Partners panel: VENDOR only, each vendor on their own business. */
    @Bean
    @Order(1)
    SecurityFilterChain partnersChain(HttpSecurity http) throws Exception {
        String base = Surface.PARTNERS.basePath();
        common(http, Surface.PARTNERS)
                .securityMatcher(base + "/**")
                .cors(cors -> cors.configurationSource(cors(properties.cors().partnersOrigins())))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, base + "/auth/login", base + "/auth/refresh",
                                base + "/auth/logout", base + "/profile-changes/confirm").permitAll()
                        .anyRequest().hasRole(Role.VENDOR));
        return http.build();
    }

    /** Admin panel: ADMIN and OWNER; the approval queue is OWNER only. */
    @Bean
    @Order(4)
    SecurityFilterChain adminChain(HttpSecurity http) throws Exception {
        String base = Surface.ADMIN.basePath();
        common(http, Surface.ADMIN)
                .securityMatcher(base + "/**")
                .cors(cors -> cors.configurationSource(cors(properties.cors().adminOrigins())))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, base + "/auth/login", base + "/auth/refresh",
                                base + "/auth/logout").permitAll()
                        .requestMatchers(base + "/profile-changes/approvals/**").hasRole(Role.OWNER)
                        .anyRequest().hasAnyRole(ADMIN_ROLES));
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain mobileChain(HttpSecurity http) throws Exception {
        String base = Surface.MOBILE.basePath();
        common(http, Surface.MOBILE)
                .securityMatcher(base + "/**")
                .cors(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, base + "/auth/**").permitAll()
                        .anyRequest().authenticated());
        return http.build();
    }

    @Bean
    @Order(3)
    SecurityFilterChain landingChain(HttpSecurity http) throws Exception {
        String base = Surface.LANDING.basePath();
        common(http, Surface.LANDING)
                .securityMatcher(base + "/**")
                .cors(cors -> cors.configurationSource(cors(properties.cors().landingOrigins())))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, base + "/auth/**", base + "/profile-changes/confirm").permitAll()
                        .requestMatchers(HttpMethod.GET, base + "/partners").permitAll()
                        .anyRequest().authenticated());
        return http.build();
    }

    /** Everything that is not one of the four APIs. */
    @Bean
    @Order(Ordered.LOWEST_PRECEDENCE)
    SecurityFilterChain fallbackChain(HttpSecurity http) throws Exception {
        stateless(http)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info", "/error").permitAll()
                        // API docs; they exist only when springdoc is enabled (OPENAPI_ENABLED / dev profile)
                        .requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**")
                        .permitAll()
                        .anyRequest().denyAll());
        return http.build();
    }

    private HttpSecurity common(HttpSecurity http, Surface surface) throws Exception {
        return stateless(http)
                .oauth2ResourceServer(oauth -> oauth
                        .authenticationEntryPoint(ProblemResponses.unauthorized())
                        .accessDeniedHandler(ProblemResponses.forbidden())
                        .jwt(jwt -> jwt
                                .decoder(jwtService.decoder(surface))
                                .jwtAuthenticationConverter(new UserJwtConverter(userRepository, sessionService, surface))));
    }

    private static HttpSecurity stateless(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(ProblemResponses.unauthorized())
                        .accessDeniedHandler(ProblemResponses.forbidden()));
    }

    private static CorsConfigurationSource cors(List<String> origins) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(origins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
        config.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE, "X-Requested-With"));
        config.setExposedHeaders(List.of(HttpHeaders.RETRY_AFTER, HttpHeaders.LOCATION));
        config.setAllowCredentials(true);
        config.setMaxAge(Duration.ofHours(1));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
