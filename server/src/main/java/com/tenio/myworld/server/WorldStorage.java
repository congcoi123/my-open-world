package com.tenio.myworld.server;

import com.tenio.openworld.WorldStore;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

/** Configures the gateway's shared JDBC storage. */
@Configuration(proxyBeanMethods = false)
public class WorldStorage {

    /**
     * Opens the gateway database with an embedded file as the local default.
     * @return managed JDBC pool
     */
    @Bean(destroyMethod = "close")
    public HikariDataSource worldDataSource() {
        var pool = new HikariDataSource();
        pool.setJdbcUrl(System.getenv().getOrDefault("WORLD_JDBC_URL", "jdbc:h2:file:./data/world;MODE=PostgreSQL"));
        pool.setUsername(System.getenv().getOrDefault("WORLD_DB_USER", "sa"));
        pool.setPassword(System.getenv().getOrDefault("WORLD_DB_PASSWORD", ""));
        pool.setMaximumPoolSize(12);
        return pool;
    }

    /**
     * Initializes the durable world namespace.
     * @param dataSource gateway JDBC pool
     * @return shared zone and entity store
     * @throws SQLException if initialization fails
     */
    @Bean
    public WorldStore worldStore(HikariDataSource dataSource) throws SQLException {
        var store = new WorldStore(dataSource, "my-open-world", 1024);
        if (dataSource.getJdbcUrl().startsWith("jdbc:mysql:")) {
            initializeMySql(dataSource);
        } else {
            store.initialize();
        }
        return store;
    }
    private static void initializeMySql(HikariDataSource dataSource) throws SQLException {
        try (var connection = dataSource.getConnection();
             var statement = connection.createStatement();
             var schema = WorldStorage.class.getResourceAsStream("/world-mysql.sql")) {
            if (schema == null) {
                throw new SQLException("Missing MySQL schema resource");
            }
            String sql = new String(schema.readAllBytes(), StandardCharsets.UTF_8);
            for (String command : sql.split(";")) {
                if (!command.isBlank()) {
                    statement.execute(command);
                }
            }
            statement.executeUpdate("INSERT IGNORE INTO tenio_world (world_id) VALUES ('my-open-world')");
        } catch (IOException failure) {
            throw new SQLException("Could not read the MySQL schema", failure);
        }
    }
}
