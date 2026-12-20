package com.pathwise;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.core.env.MapPropertySource;

import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.Set;

/** Test-only launcher. Both the local server and integration tests use the same checks. */
public class PathwiseTestServer implements ApplicationContextInitializer<ConfigurableApplicationContext> {
    static final String CONFIG_LOCATION = "classpath:/application-test.properties";
    static final String CONFIG = "spring.config.location=" + CONFIG_LOCATION;
    static final String TEST_URL = "jdbc:mysql://localhost:3306/pathwise_test";

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(PathwiseApplication.class);
        application.addInitializers(new PathwiseTestServer());
        application.run("--" + CONFIG, "--spring.profiles.active=test");
    }

    @Override
    public void initialize(ConfigurableApplicationContext context) {
        var environment = context.getEnvironment();
        requireTestSettings(environment);
        verifySchema(environment.getRequiredProperty("PATHWISE_TEST_DB_USERNAME"),
                environment.getRequiredProperty("PATHWISE_TEST_DB_PASSWORD"));

        // No production signing key or token is shared between runs.
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        environment.getPropertySources().addFirst(new MapPropertySource("isolatedTest",
                Map.of("pathwise.jwt.secret", Base64.getEncoder().encodeToString(key))));
    }

    static void requireTestSettings(Environment environment) {
        String username = environment.getProperty("PATHWISE_TEST_DB_USERNAME", "");
        String password = environment.getProperty("PATHWISE_TEST_DB_PASSWORD", "");
        if (!Arrays.equals(environment.getActiveProfiles(), new String[]{"test"})
                || !CONFIG_LOCATION.equals(environment.getProperty("spring.config.location"))
                || environment.containsProperty("spring.config.additional-location")
                || environment.containsProperty("spring.config.import")
                || !TEST_URL.equals(environment.getProperty("PATHWISE_TEST_DB_URL"))
                || username.isBlank() || password.isBlank()
                || !"127.0.0.1".equals(environment.getProperty("server.address"))) {
            throw new IllegalStateException("Refusing to start outside the local PathWise test configuration.");
        }

        // Check the resolved Boot settings, including pool overrides, before opening any connection.
        Binder binder = Binder.get(environment);
        var strings = Bindable.mapOf(String.class, String.class);
        var datasource = binder.bind("spring.datasource", strings).orElse(Map.of());
        var jpa = binder.bind("spring.jpa", strings).orElse(Map.of());
        var init = binder.bind("spring.sql.init", strings).orElse(Map.of());
        if (!Set.of("url", "username", "password", "hikari.maximum-pool-size").containsAll(datasource.keySet())
                || !TEST_URL.equals(datasource.get("url"))
                || !username.equals(datasource.get("username"))
                || !password.equals(datasource.get("password"))
                || !Map.of("hibernate.ddl-auto", "none", "show-sql", "false").equals(jpa)
                || !Map.of("mode", "never").equals(init)) {
            throw new IllegalStateException("Unexpected test datasource, JPA or SQL initialization settings.");
        }
    }

    // Recheck the physical target of each test transaction.
    static void verifyConnection(Connection connection) throws SQLException {
        if (!TEST_URL.equals(connection.getMetaData().getURL()) || !"pathwise_test".equals(connection.getCatalog())) {
            throw new IllegalStateException("Unexpected test connection URL or catalog.");
        }
        try (var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT DATABASE()")) {
            if (!result.next() || !"pathwise_test".equals(result.getString(1))) {
                throw new IllegalStateException("Unexpected active MySQL database.");
            }
        }
    }

    private static void verifySchema(String username, String password) {
        try (var connection = DriverManager.getConnection(TEST_URL, username, password)) {
            connection.setReadOnly(true);
            verifyConnection(connection);
            try (var statement = connection.createStatement()) {
                try (var result = statement.executeQuery("SELECT @@session.transaction_read_only")) {
                    if (!result.next() || !result.getBoolean(1)) {
                        throw new IllegalStateException("Test database preflight requires read-only mode.");
                    }
                }
                try (var result = statement.executeQuery("""
                        SELECT
                          (SELECT COUNT(*) FROM users WHERE user_id = 1 AND email = 'pw-schema-fixture@example.invalid'),
                          (SELECT COUNT(*) FROM information_schema.KEY_COLUMN_USAGE
                            WHERE TABLE_SCHEMA = DATABASE() AND REFERENCED_TABLE_SCHEMA <> DATABASE()),
                          (SELECT COUNT(*) FROM information_schema.TRIGGERS WHERE TRIGGER_SCHEMA = DATABASE())
                        """)) {
                    if (!result.next() || result.getInt(1) != 1 || result.getInt(2) != 0 || result.getInt(3) != 0) {
                        throw new IllegalStateException("Missing test fixture, external reference or unexpected trigger.");
                    }
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Test database check failed. SQL state " + ex.getSQLState());
        }
    }
}
