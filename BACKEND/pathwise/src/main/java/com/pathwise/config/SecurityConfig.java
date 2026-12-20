
package com.pathwise.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http) throws Exception {

        http
                .csrf(csrf -> csrf.disable())

                .cors(Customizer.withDefaults())

                .sessionManagement(session ->
                        session.sessionCreationPolicy(
                                SessionCreationPolicy.STATELESS
                        )
                )

                .authorizeHttpRequests(auth -> auth

                        // Allow CORS preflight requests
                        .requestMatchers(
                                HttpMethod.OPTIONS, "/**"
                        ).permitAll()

                        // Public registration and login
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/users",
                                "/api/users/login"
                        ).permitAll()

                        // Public career selection
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/careers",
                                "/api/careers/**"
                        ).permitAll()

                        // Block user listing
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/users"
                        ).denyAll()

                        // Block user deletion
                        .requestMatchers(
                                HttpMethod.DELETE,
                                "/api/users/**"
                        ).denyAll()

                        // Block manual roadmap and project creation
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/roadmaps",
                                "/api/projects"
                        ).denyAll()

                        // Block manual roadmap status changes
                        .requestMatchers(
                                HttpMethod.PUT,
                                "/api/roadmaps/*/status"
                        ).denyAll()

                        // Allow authenticated GET requests
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/**"
                        ).authenticated()

                        // Allow assessment and roadmap generation
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/assessments",
                                "/api/roadmaps/generate"
                        ).authenticated()

                        // Block all remaining requests
                        .anyRequest().denyAll()
                )

                .oauth2ResourceServer(oauth2 ->
                        oauth2.jwt(Customizer.withDefaults())
                );

        return http.build();
    }
}
