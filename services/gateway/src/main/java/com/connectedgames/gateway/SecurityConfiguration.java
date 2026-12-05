package com.connectedgames.gateway;

import java.io.IOException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.util.unit.DataSize;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Configuration
class SecurityConfiguration {

    private static final BearerTokenAuthenticationEntryPoint BEARER = new BearerTokenAuthenticationEntryPoint();
    private static final BearerTokenResolver HEADER = new DefaultBearerTokenResolver();

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, CorsConfigurationSource corsConfigurationSource,
                                            RateLimiter limiter,
                                            @Value("${gateway.max-request-size}") DataSize maxRequestSize)
            throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .addFilterAfter(new RequestSizeFilter(Math.toIntExact(maxRequestSize.toBytes())), CorsFilter.class)
                .addFilterAfter(new RateLimitFilter(limiter), CorsFilter.class)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/*/actuator/**").denyAll()
                        .requestMatchers(PublicRoutes.TOKEN_IGNORED).permitAll()
                        .requestMatchers(PublicRoutes.TOKEN_OPTIONAL).permitAll()
                        .requestMatchers("/actuator/health/**", "/error").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth -> oauth
                        .jwt(Customizer.withDefaults())
                        .bearerTokenResolver(SecurityConfiguration::tokenOf)
                        .authenticationEntryPoint(SecurityConfiguration::unauthorized))
                .exceptionHandling(errors -> errors.accessDeniedHandler(
                        (request, response, denied) -> Problems.write(response, HttpStatus.FORBIDDEN, "Not allowed")))
                .addFilterBefore(keysUnavailable(), BearerTokenAuthenticationFilter.class)
                .build();
    }

    private static OncePerRequestFilter keysUnavailable() {
        return new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                            FilterChain chain) throws ServletException, IOException {
                try {
                    chain.doFilter(request, response);
                } catch (AuthenticationServiceException failure) {
                    logger.warn("The keys of identity cannot be read", failure);
                    Problems.write(response, HttpStatus.SERVICE_UNAVAILABLE,
                            "Tokens cannot be checked, try again later");
                }
            }
        };
    }

    private static String tokenOf(HttpServletRequest request) {
        return PublicRoutes.TOKEN_IGNORED.matches(request) ? null : HEADER.resolve(request);
    }

    private static void unauthorized(HttpServletRequest request, HttpServletResponse response,
                                     AuthenticationException failure) throws IOException {
        BEARER.commence(request, response, failure);
        Problems.write(response, HttpStatus.UNAUTHORIZED, "Token missing or invalid");
    }
}
