package com.example.directory.security;

import com.example.directory.web.Referer;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;

import java.io.IOException;
import java.time.Duration;

@Configuration
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder(); // BCrypt
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, UserDetailsService members,
                                            @Value("${app.remember-me-key}") String rememberMeKey) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        // The only things visible without signing in: the login page and its styling/icons.
                        .requestMatchers("/login", "/error", "/css/**", "/js/**", "/icons/**",
                                "/manifest.webmanifest", "/robots.txt", "/favicon.ico").permitAll()
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage("/login")
                        .defaultSuccessUrl("/members")
                        .permitAll())
                .rememberMe(remember -> remember
                        .key(rememberMeKey)
                        .userDetailsService(members)
                        .tokenValiditySeconds((int) Duration.ofDays(30).toSeconds()))
                .logout(logout -> logout
                        .logoutSuccessUrl("/login?logout")
                        .deleteCookies("JSESSIONID", "remember-me"))
                .exceptionHandling(errors -> errors.accessDeniedHandler(SecurityConfig::accessDenied))
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives(
                                "default-src 'self'; img-src 'self' data:; object-src 'none'; "
                                        + "base-uri 'self'; form-action 'self'; frame-ancestors 'none'"))
                        .referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        .addHeaderWriter(new StaticHeadersWriter("X-Robots-Tag", "noindex, nofollow")));
        return http.build();
    }

    /**
     * A form left open on a phone for hours has an outdated security token. Instead of an
     * "access denied" page, send the person back to the page so they can simply try again.
     */
    private static void accessDenied(HttpServletRequest request, HttpServletResponse response,
                                     AccessDeniedException denied) throws IOException, ServletException {
        if (denied instanceof CsrfException) {
            String path = request.getRequestURI().substring(request.getContextPath().length());
            String target = path.equals("/login") ? "/login" : Referer.samePagePath(request, "/members");
            target += (target.contains("?") ? "&" : "?") + "expired";
            response.sendRedirect(request.getContextPath() + target);
            return;
        }
        new AccessDeniedHandlerImpl().handle(request, response, denied);
    }
}
