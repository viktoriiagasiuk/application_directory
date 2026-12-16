package com.example.directory.web;

import com.example.directory.security.CurrentMemberInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final CurrentMemberInterceptor currentMember;

    public WebConfig(CurrentMemberInterceptor currentMember) {
        this.currentMember = currentMember;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(currentMember)
                .excludePathPatterns("/login", "/error", "/css/**", "/js/**", "/icons/**",
                        "/manifest.webmanifest", "/robots.txt", "/favicon.ico");
    }
}
