package com.example.healthcareappointmentmanagementsystem.config;

import com.example.healthcareappointmentmanagementsystem.security.CustomUserDetailsService;
import com.example.healthcareappointmentmanagementsystem.security.JwtAuthenticationFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.ArrayList;
import java.util.List;

/**
 * Main Spring Security Configuration class compatible with Spring Security 6.
 * Defines request authorization rules, authentication providers, and filters.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final CustomUserDetailsService customUserDetailsService;
    private final PasswordEncoder passwordEncoder;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    @Value("${app.cors.frontend-url:${FRONTEND_URL:}}")
    private String frontendUrl;

    /**
     * Constructor injection. Spring Boot automatically injects config dependencies.
     */
    public SecurityConfig(CustomUserDetailsService customUserDetailsService,
            PasswordEncoder passwordEncoder,
            JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.customUserDetailsService = customUserDetailsService;
        this.passwordEncoder = passwordEncoder;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    /**
     * Exposes the AuthenticationProvider bean.
     * Tells Spring Security to use CustomUserDetailsService and our
     * PasswordEncoder.
     */
    @Bean
    public AuthenticationProvider authenticationProvider() {
        DaoAuthenticationProvider authProvider = new DaoAuthenticationProvider();
        authProvider.setUserDetailsService(customUserDetailsService);
        authProvider.setPasswordEncoder(passwordEncoder);
        return authProvider;
    }

    /**
     * Exposes the AuthenticationManager bean from AuthenticationConfiguration.
     * Used in AuthServiceImpl to authenticate user logins.
     */
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    /**
     * Configures the main HTTP security filter chain.
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // Enable CORS configured in the CorsConfigurationSource bean
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                
                // 1. Disable CSRF since we are stateless and using JWT tokens
                .csrf(csrf -> csrf.disable())

                // 2. Set stateless session creation policy
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                // 3. Inject our custom authentication provider configuration
                .authenticationProvider(authenticationProvider())

                // 4. Register JwtAuthenticationFilter before Spring's default username-password
                // filter
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)

                // 5. Define endpoint authorization rules
                .authorizeHttpRequests(auth -> auth
                        // Permit preflight OPTIONS requests
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        
                        // Public endpoints (Auth, system errors, and Swagger OpenAPI documentation)
                        .requestMatchers("/api/auth/**", "/error").permitAll()
                        .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**", "/api-docs/**")
                        .permitAll()

                        // Admin-only endpoints
                        .requestMatchers("/api/departments/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/doctors/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/patients/**").hasRole("ADMIN")

                        // Authenticated endpoints (Doctors, Patients, Appointments, Prescriptions, Notifications, Chatbot, Waitlist)
                        .requestMatchers("/api/doctors/**").authenticated()
                        .requestMatchers("/api/patients/**").authenticated()
                        .requestMatchers("/api/appointments/**").authenticated()
                        .requestMatchers("/api/prescriptions/**").authenticated()
                        .requestMatchers("/api/notifications/**").authenticated()
                        .requestMatchers("/api/chatbot/**").authenticated()
                        .requestMatchers("/api/waitlist/**").authenticated()

                        // Fallback catch-all authentication rule
                        .anyRequest().authenticated())

                // 6. Missing, expired or invalid JWT -> 401 with a message so the frontend can send the user to login
                .exceptionHandling(ex -> ex.authenticationEntryPoint((request, response, authException) -> {
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.setContentType("application/json");
                    response.getWriter().write("{\"status\":401,\"error\":\"Unauthorized\","
                            + "\"message\":\"Your session has expired or is invalid. Please log in again.\"}");
                }));


        return http.build();
    }

    /**
     * Central CORS configuration bean.
     * Allows local development origins and dynamic FRONTEND_URL (e.g. Vercel deployment),
     * and supports all Vercel and Railway origin patterns.
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        List<String> allowedOrigins = new ArrayList<>(List.of(
                "http://localhost:8081",
                "http://localhost:8083",
                "http://localhost:3000",
                "http://localhost:5173",
                "http://127.0.0.1:8081",
                "http://127.0.0.1:8083",
                "http://127.0.0.1:3000"
        ));

        if (frontendUrl != null && !frontendUrl.trim().isEmpty()) {
            for (String origin : frontendUrl.split(",")) {
                String trimmed = origin.trim().replaceAll("/+$", "");
                if (!trimmed.isEmpty() && !allowedOrigins.contains(trimmed)) {
                    allowedOrigins.add(trimmed);
                }
            }
        }

        configuration.setAllowedOrigins(allowedOrigins);
        configuration.setAllowedOriginPatterns(List.of(
                "https://*.vercel.app",
                "https://*.railway.app",
                "https://*.onrender.com"
        ));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setExposedHeaders(List.of("Authorization"));
        configuration.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
