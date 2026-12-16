package com.example.directory;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class HostDatabaseUrlTest {

    @AfterEach
    void clear() {
        System.clearProperty("spring.datasource.url");
        System.clearProperty("spring.datasource.username");
        System.clearProperty("spring.datasource.password");
    }

    @Test
    void convertsHostStyleUrlToJdbc() {
        DirectoryApplication.applyHostDatabaseUrl(Map.of("DATABASE_URL",
                "postgres://dir_user:p%40ss%3Aword@dpg-abc.oregon-postgres.render.com:5432/directory?sslmode=require"));
        assertThat(System.getProperty("spring.datasource.url"))
                .isEqualTo("jdbc:postgresql://dpg-abc.oregon-postgres.render.com:5432/directory?sslmode=require");
        assertThat(System.getProperty("spring.datasource.username")).isEqualTo("dir_user");
        assertThat(System.getProperty("spring.datasource.password")).isEqualTo("p@ss:word");
    }

    @Test
    void leavesJdbcUrlsAlone() {
        DirectoryApplication.applyHostDatabaseUrl(Map.of("DATABASE_URL", "jdbc:postgresql://h/db"));
        assertThat(System.getProperty("spring.datasource.url")).isNull();
    }
}
