package com.ca.server.persistence;

import com.ca.common.util.ConfigLoader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Properties;
import java.util.stream.Collectors;

public class DatabaseManager {
    private final String url;
    private final String user;
    private final String password;

    public DatabaseManager() {
        Properties properties = ConfigLoader.load();
        this.url = properties.getProperty("db.url");
        this.user = properties.getProperty("db.user");
        this.password = properties.getProperty("db.password");
    }

    public Connection getConnection() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    public void initializeSchema() throws SQLException {
        String schemaSql = readSchema();
        try (Connection connection = getConnection(); Statement statement = connection.createStatement()) {
            Arrays.stream(schemaSql.split(";"))
                .map(String::trim)
                .filter(sql -> !sql.isBlank())
                .forEach(sql -> executeStatement(statement, sql));
        }
    }

    private void executeStatement(Statement statement, String sql) {
        try {
            statement.execute(sql);
        } catch (SQLException exception) {
            throw new IllegalStateException("Failed to execute schema statement: " + sql, exception);
        }
    }

    private String readSchema() {
        try (InputStream inputStream = DatabaseManager.class.getClassLoader().getResourceAsStream("schema.sql")) {
            if (inputStream == null) {
                throw new IllegalStateException("schema.sql was not found on the classpath");
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
                return reader.lines().collect(Collectors.joining("\n"));
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to read schema.sql", exception);
        }
    }
}
