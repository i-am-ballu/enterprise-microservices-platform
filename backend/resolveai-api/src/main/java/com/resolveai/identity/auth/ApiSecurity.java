package com.resolveai.identity.auth;

import com.resolveai.identity.service.IdentityService;
import com.resolveai.identity.service.UserInfo;
import com.resolveai.identity.service.UserNotFoundException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.util.List;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class ApiSecurity {
    private final IdentityService identities;

    ApiSecurity(IdentityService identities) {
        this.identities = identities;
    }

    @Bean
    SecurityFilterChain api(HttpSecurity http, @Value("${resolveai.security.cors.origins}") List<String> origins)
            throws Exception {
        var cors = new CorsConfiguration();
        if (origins.contains("*")) {
            throw new IllegalArgumentException("Explicit CORS origins required");
        }
        cors.setAllowedOrigins(origins);
        cors.setAllowedMethods(List.of("GET", "POST"));
        cors.setAllowedHeaders(List.of("Content-Type", "Authorization"));
        cors.setAllowCredentials(false);
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/auth/**", cors);
        source.registerCorsConfiguration("/api/invoice-reviews/**", cors);
        var reads = new CorsConfiguration(cors);
        reads.setAllowedMethods(List.of("GET"));
        source.registerCorsConfiguration("/api/incidents", reads);
        source.registerCorsConfiguration("/api/incidents/**", reads);

        AuthenticationEntryPoint unauthorized = (request, response, failure) -> {
            response.setHeader("WWW-Authenticate", "Bearer");
            error(response, 401, "UNAUTHORIZED");
        };
        AccessDeniedHandler forbidden = (request, response, failure) -> error(response, 403, "FORBIDDEN");
        var login = PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/auth/login");
        var limiter = new LoginLimiter(Clock.systemUTC());
        var throttle = new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                    throws ServletException, IOException {
                if (login.matches(request) && !limiter.allow(request.getRemoteAddr())) {
                    response.setHeader("Retry-After", "60");
                    error(response, 429, "LOGIN_RATE_LIMITED");
                    return;
                }
                chain.doFilter(request, response);
            }
        };

        return http
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                // Bearer tokens are accepted only in the Authorization header. No cookie authentication.
                .csrf(AbstractHttpConfigurer::disable)
                .cors(config -> config.configurationSource(source))
                .addFilterBefore(throttle, BearerTokenAuthenticationFilter.class)
                .authorizeHttpRequests(access -> access
                        .requestMatchers(login).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/me").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/incidents", "/api/incidents/{id}",
                                "/api/incidents/{id}/evidence", "/api/incidents/{id}/discrepancy",
                                "/api/incidents/{id}/impact", "/api/incidents/{id}/investigation",
                                "/api/incidents/{id}/audit").hasRole("PROCUREMENT_EXECUTIVE")
                        .requestMatchers(HttpMethod.GET, "/api/invoice-reviews", "/api/invoice-reviews/{id}")
                                .hasRole("AUTHORIZED_FINANCE_USER")
                        // The command boundary verifies the current role and records authenticated denials.
                        .requestMatchers(HttpMethod.POST, "/api/invoice-reviews/requests/{incident}",
                                "/api/invoice-reviews/{id}/decisions").authenticated()
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors.authenticationEntryPoint(unauthorized).accessDeniedHandler(forbidden))
                .oauth2ResourceServer(resource -> resource.authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden).jwt(jwt -> jwt.jwtAuthenticationConverter(this::currentAccount)))
                .build();
    }

    AbstractAuthenticationToken currentAccount(Jwt verified) {
        UserInfo user;
        try {
            user = identities.getUserById(Long.valueOf(verified.getSubject()));
        } catch (UserNotFoundException missing) {
            throw new InvalidBearerTokenException("Account unavailable");
        }
        if (!user.active()) {
            throw new InvalidBearerTokenException("Account unavailable");
        }
        var authorities = user.roles().stream().map(role -> new SimpleGrantedAuthority("ROLE_" + role.name())).toList();
        return UsernamePasswordAuthenticationToken.authenticated(user, null, authorities);
    }

    private static void error(HttpServletResponse response, int status, String code) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write("{\"error\":\"" + code + "\"}");
    }
}
