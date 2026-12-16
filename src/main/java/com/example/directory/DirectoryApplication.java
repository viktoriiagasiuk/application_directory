package com.example.directory;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

@SpringBootApplication
public class DirectoryApplication {

    public static void main(String[] args) {
        applyHostDatabaseUrl(System.getenv());
        SpringApplication.run(DirectoryApplication.class, args);
    }

    /**
     * Render, Railway, Heroku and others give the database as {@code postgres://user:pass@host:5432/db}.
     * Java needs {@code jdbc:postgresql://host:5432/db} with the user and password separately, so convert it.
     */
    static void applyHostDatabaseUrl(Map<String, String> env) {
        String url = env.get("DATABASE_URL");
        if (url == null || !(url.startsWith("postgres://") || url.startsWith("postgresql://"))) {
            return;
        }
        URI uri = URI.create(url);
        String jdbc = "jdbc:postgresql://" + uri.getHost() + (uri.getPort() > 0 ? ":" + uri.getPort() : "")
                + uri.getRawPath() + (uri.getRawQuery() != null ? "?" + uri.getRawQuery() : "");
        System.setProperty("spring.datasource.url", jdbc);
        String userInfo = uri.getRawUserInfo();
        if (userInfo != null) {
            int colon = userInfo.indexOf(':');
            String user = colon < 0 ? userInfo : userInfo.substring(0, colon);
            System.setProperty("spring.datasource.username", URLDecoder.decode(user, StandardCharsets.UTF_8));
            if (colon >= 0) {
                System.setProperty("spring.datasource.password",
                        URLDecoder.decode(userInfo.substring(colon + 1), StandardCharsets.UTF_8));
            }
        }
    }
}
