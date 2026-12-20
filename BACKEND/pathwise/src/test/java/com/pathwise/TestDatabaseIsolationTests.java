package com.pathwise;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Validate the actual profile without opening a database connection or starting Spring Boot.
class TestDatabaseIsolationTests {
    private final MockEnvironment settings = new MockEnvironment();

    @BeforeEach
    void loadTestSettings() {
        var suite = PathwiseApplicationTests.class;
        settings.setActiveProfiles(suite.getAnnotation(ActiveProfiles.class).profiles());
        TestPropertySourceUtils.addInlinedPropertiesToEnvironment(settings,
                suite.getAnnotation(SpringBootTest.class).properties());
        settings.setProperty("PATHWISE_TEST_DB_URL", PathwiseTestServer.TEST_URL);
        settings.setProperty("PATHWISE_TEST_DB_USERNAME", UUID.randomUUID().toString());
        settings.setProperty("PATHWISE_TEST_DB_PASSWORD", UUID.randomUUID().toString());
        ConfigDataEnvironmentPostProcessor.applyTo(settings);
    }

    @Test
    void integrationTestsRequireExclusiveProfileAndPreflight() {
        var suite = PathwiseApplicationTests.class;
        assertFalse(suite.getAnnotation(ActiveProfiles.class).inheritProfiles());
        assertArrayEquals(new String[]{"test"}, settings.getActiveProfiles());
        assertArrayEquals(new Class<?>[]{PathwiseTestServer.class},
                suite.getAnnotation(ContextConfiguration.class).initializers());
        assertTrue(suite.isAnnotationPresent(Transactional.class));
    }

    @Test
    void explicitLocalTestSchemaIsAccepted() {
        assertFalse(settings.getPropertySources().stream()
                .anyMatch(source -> source.getName().contains("application.properties")));
        assertDoesNotThrow(() -> PathwiseTestServer.requireTestSettings(settings));
    }

    @Test
    void noActiveProfileIsRefused() {
        settings.setActiveProfiles();
        assertThrows(IllegalStateException.class, () -> PathwiseTestServer.requireTestSettings(settings));
    }

    @Test
    void missingTestInputsCannotInheritExistingDatasourceProperties() {
        MockEnvironment missing = new MockEnvironment();
        missing.setActiveProfiles("test");
        missing.setProperty("spring.config.location", PathwiseTestServer.CONFIG_LOCATION);
        missing.setProperty("spring.datasource.url", "jdbc:mysql://localhost:3306/pathwise");
        missing.setProperty("spring.datasource.username", UUID.randomUUID().toString());
        missing.setProperty("spring.datasource.password", UUID.randomUUID().toString());
        ConfigDataEnvironmentPostProcessor.applyTo(missing);
        assertThrows(IllegalStateException.class, () -> PathwiseTestServer.requireTestSettings(missing));
        missing.setProperty("PATHWISE_TEST_DB_URL", PathwiseTestServer.TEST_URL);
        missing.setProperty("spring.datasource.url", PathwiseTestServer.TEST_URL);
        assertThrows(IllegalStateException.class, () -> PathwiseTestServer.requireTestSettings(missing));
    }

    @Test
    void higherPriorityOverridesAreRefused() {
        for (String key : List.of("spring.datasource.url", "spring.datasource.username",
                "spring.datasource.password", "spring.datasource.hikari.jdbc-url",
                "spring.datasource.hikari.data-source-properties.databaseName",
                "spring.datasource.hikari.connection-init-sql", "spring.datasource.jndi-name",
                "spring.jpa.properties.hibernate.default_catalog", "spring.sql.init.mode",
                "spring.config.location", "spring.config.additional-location", "spring.config.import")) {
            settings.getPropertySources().addFirst(new MapPropertySource("override", Map.of(key, "unexpected")));
            assertThrows(IllegalStateException.class, () -> PathwiseTestServer.requireTestSettings(settings), key);
            settings.getPropertySources().remove("override");
        }
    }

    @Test
    void originalDatabaseAndAlternateTargetsAreRefused() {
        for (String target : List.of("jdbc:mysql://localhost:3306/pathwise",
                "jdbc:mysql://localhost:3306/pathwise_test_extra",
                "jdbc:mysql://example.invalid:3306/pathwise_test")) {
            settings.setProperty("PATHWISE_TEST_DB_URL", target);
            assertThrows(IllegalStateException.class, () -> PathwiseTestServer.requireTestSettings(settings));
        }
    }

    @Test
    void physicalConnectionRequiresMatchingUrlCatalogAndActiveDatabase() throws SQLException {
        var connection = mock(Connection.class);
        var metadata = mock(DatabaseMetaData.class);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getURL()).thenReturn("jdbc:mysql://localhost:3306/pathwise");
        when(connection.getCatalog()).thenReturn("pathwise_test");
        assertThrows(IllegalStateException.class, () -> PathwiseTestServer.verifyConnection(connection));

        when(metadata.getURL()).thenReturn(PathwiseTestServer.TEST_URL);
        when(connection.getCatalog()).thenReturn("pathwise");
        assertThrows(IllegalStateException.class, () -> PathwiseTestServer.verifyConnection(connection));
        verify(connection, never()).createStatement();

        when(connection.getCatalog()).thenReturn("pathwise_test");
        var statement = mock(Statement.class);
        var result = mock(ResultSet.class);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery("SELECT DATABASE()")).thenReturn(result);
        when(result.next()).thenReturn(true);
        when(result.getString(1)).thenReturn("pathwise", "pathwise_test");
        assertThrows(IllegalStateException.class, () -> PathwiseTestServer.verifyConnection(connection));
        assertDoesNotThrow(() -> PathwiseTestServer.verifyConnection(connection));
    }

    @Test
    void catalogOverrideIsRefused() {
        settings.setProperty("spring.datasource.hikari.catalog", "pathwise");
        assertThrows(IllegalStateException.class, () -> PathwiseTestServer.requireTestSettings(settings));
    }

    @Test
    void automaticSchemaUpdateIsRefused() {
        settings.setProperty("spring.jpa.hibernate.ddl-auto", "update");
        assertThrows(IllegalStateException.class, () -> PathwiseTestServer.requireTestSettings(settings));
    }

    @Test
    void mixedProfilesAreRefused() {
        settings.setActiveProfiles("test", "local");
        assertThrows(IllegalStateException.class, () -> PathwiseTestServer.requireTestSettings(settings));
    }
}
