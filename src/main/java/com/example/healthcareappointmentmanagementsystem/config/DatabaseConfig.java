package com.example.healthcareappointmentmanagementsystem.config;

import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import javax.sql.DataSource;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Intelligent Database Configuration that supports:
 * 1. Cloud-native DATABASE_URL URIs (Neon, Render, Supabase, Railway: postgres:// or postgresql://)
 * 2. Standard JDBC URLs (jdbc:postgresql://...)
 * 3. Automatic SSL enforcement for cloud/remote database hosts (sslmode=require)
 * 4. Resilient credential parsing for passwords with special characters
 * 5. Production-tuned HikariCP connection pooling and timeouts for Render's free tier
 * 6. Guard against silent fallbacks to localhost or invalid credentials in production.
 */
@Configuration
public class DatabaseConfig {

    private static final Logger log = LoggerFactory.getLogger(DatabaseConfig.class);

    // Regex to parse: (postgres|postgresql)://[username[:password]@]host[:port][/database][?params]
    private static final Pattern CLOUD_DB_PATTERN = Pattern.compile(
            "^(?:postgres|postgresql)://(?:([^:@]+)(?::([^@]*))?@)?([^:/?#]+)(?::(\\d+))?(?:/([^?#]*))?(?:\\?(.*))?$"
    );

    // Regex to parse: jdbc:postgresql://[username[:password]@]host[:port][/database][?params]
    private static final Pattern JDBC_DB_PATTERN = Pattern.compile(
            "^jdbc:postgresql://(?:([^:@]+)(?::([^@]*))?@)?([^:/?#]+)(?::(\\d+))?(?:/([^?#]*))?(?:\\?(.*))?$"
    );

    @Bean
    @Primary
    public DataSource dataSource(
            @Value("${DATABASE_URL:}") String databaseUrl,
            @Value("${DB_HOST:localhost}") String dbHost,
            @Value("${DB_PORT:5432}") String dbPort,
            @Value("${DB_NAME:healthcare_db}") String dbName,
            @Value("${DB_USERNAME:postgres}") String dbUser,
            @Value("${DB_PASSWORD:}") String dbPass) {

        boolean isRenderProduction = isProductionEnvironment();

        String targetJdbcUrl;
        String username = dbUser;
        String password = dbPass;

        String rawUrl = databaseUrl != null ? databaseUrl.trim() : "";

        // Guard against missing DATABASE_URL in production on Render
        if (rawUrl.isEmpty() && isRenderProduction) {
            throw new IllegalStateException(
                    "CRITICAL: Production environment detected on Render (RENDER=true), but DATABASE_URL environment " +
                    "variable is not set. Please configure your Neon PostgreSQL connection string (DATABASE_URL) in " +
                    "Render Dashboard -> careportal-backend -> Environment."
            );
        }

        if (!rawUrl.isEmpty()) {
            if (rawUrl.startsWith("postgres://") || rawUrl.startsWith("postgresql://")) {
                Matcher matcher = CLOUD_DB_PATTERN.matcher(rawUrl);
                if (matcher.matches()) {
                    String rawUser = matcher.group(1);
                    String rawPass = matcher.group(2);
                    String host = matcher.group(3);
                    String portStr = matcher.group(4);
                    String path = matcher.group(5);
                    String query = matcher.group(6);

                    // Guard against localhost database in production
                    if (isRenderProduction && isLocalhost(host)) {
                        throw new IllegalStateException(
                                "CRITICAL: Production environment detected on Render, but DATABASE_URL targets localhost (" +
                                host + "). Render containers do not run a local PostgreSQL daemon. Please configure a remote " +
                                "cloud PostgreSQL connection string (e.g. Neon PostgreSQL: postgresql://user:password@host/dbname?sslmode=require)."
                        );
                    }

                    if (rawUser != null) {
                        username = URLDecoder.decode(rawUser, StandardCharsets.UTF_8);
                    }
                    if (rawPass != null) {
                        password = URLDecoder.decode(rawPass, StandardCharsets.UTF_8);
                    }

                    int port = (portStr != null && !portStr.isEmpty()) ? Integer.parseInt(portStr) : 5432;
                    String database = (path != null && !path.isEmpty()) ? path : "healthcare_db";

                    // Enforce SSL for remote cloud databases (Neon, Render, Supabase, Railway)
                    String queryParams = buildQueryParams(host, query);

                    targetJdbcUrl = "jdbc:postgresql://" + host + ":" + port + "/" + database;
                    if (!queryParams.isEmpty()) {
                        targetJdbcUrl += "?" + queryParams;
                    }

                    log.info("Configured PostgreSQL DataSource from cloud DATABASE_URL targeting host: {}, port: {}, database: {}",
                            host, port, database);
                } else {
                    log.warn("DATABASE_URL did not match standard cloud URI pattern, attempting direct JDBC conversion");
                    targetJdbcUrl = rawUrl.replaceFirst("^(?:postgres|postgresql)://", "jdbc:postgresql://");
                }
            } else if (rawUrl.startsWith("jdbc:postgresql://")) {
                Matcher matcher = JDBC_DB_PATTERN.matcher(rawUrl);
                if (matcher.matches()) {
                    String rawUser = matcher.group(1);
                    String rawPass = matcher.group(2);
                    String host = matcher.group(3);
                    String portStr = matcher.group(4);
                    String path = matcher.group(5);
                    String query = matcher.group(6);

                    if (isRenderProduction && isLocalhost(host)) {
                        throw new IllegalStateException(
                                "CRITICAL: Production environment detected on Render, but DATABASE_URL targets localhost (" +
                                host + "). Please provide a remote cloud database connection string."
                        );
                    }

                    if (rawUser != null && !rawUser.isEmpty()) {
                        username = URLDecoder.decode(rawUser, StandardCharsets.UTF_8);
                    }
                    if (rawPass != null && !rawPass.isEmpty()) {
                        password = URLDecoder.decode(rawPass, StandardCharsets.UTF_8);
                    }

                    int port = (portStr != null && !portStr.isEmpty()) ? Integer.parseInt(portStr) : 5432;
                    String database = (path != null && !path.isEmpty()) ? path : "healthcare_db";
                    String queryParams = buildQueryParams(host, query);

                    targetJdbcUrl = "jdbc:postgresql://" + host + ":" + port + "/" + database;
                    if (!queryParams.isEmpty()) {
                        targetJdbcUrl += "?" + queryParams;
                    }

                    log.info("Configured PostgreSQL DataSource from JDBC URL targeting host: {}, database: {}", host, database);
                } else {
                    targetJdbcUrl = rawUrl;
                    log.info("Configured PostgreSQL DataSource from direct JDBC URL");
                }
            } else {
                if (isRenderProduction) {
                    throw new IllegalStateException(
                            "CRITICAL: Unrecognized DATABASE_URL format in production: " + rawUrl +
                            ". Expected format: postgresql://[user]:[password]@[host]:[port]/[database]?sslmode=require"
                    );
                }
                targetJdbcUrl = "jdbc:postgresql://" + dbHost + ":" + dbPort + "/" + dbName;
                log.info("Configured PostgreSQL DataSource from fallback host/port/db: {}", targetJdbcUrl);
            }
        } else {
            targetJdbcUrl = "jdbc:postgresql://" + dbHost + ":" + dbPort + "/" + dbName;
            log.info("Configured PostgreSQL DataSource targeting local development host/port: {}", targetJdbcUrl);
        }

        HikariDataSource hikariDataSource = new HikariDataSource();
        hikariDataSource.setDriverClassName("org.postgresql.Driver");
        hikariDataSource.setJdbcUrl(targetJdbcUrl);
        hikariDataSource.setUsername(username);
        hikariDataSource.setPassword(password);

        // Production-tuned connection pool settings for Render's 512MB RAM free instance and Neon serverless
        hikariDataSource.setConnectionTimeout(20000);   // 20s wait (allows Neon serverless cold-start wakeup)
        hikariDataSource.setValidationTimeout(5000);     // 5s connection validation check
        hikariDataSource.setMaximumPoolSize(10);          // Max 10 active connections (low memory, within free limits)
        hikariDataSource.setMinimumIdle(2);              // Min 2 idle connections
        hikariDataSource.setIdleTimeout(300000);         // 5 minutes idle timeout
        hikariDataSource.setMaxLifetime(1200000);        // 20 minutes max connection lifetime
        hikariDataSource.setLeakDetectionThreshold(30000); // 30 seconds leak detection threshold
        hikariDataSource.setPoolName("CarePortal-HikariPool");

        return hikariDataSource;
    }

    private boolean isProductionEnvironment() {
        return System.getenv("RENDER") != null ||
               System.getenv("RAILWAY_ENVIRONMENT") != null ||
               "production".equalsIgnoreCase(System.getenv("ENVIRONMENT")) ||
               "prod".equalsIgnoreCase(System.getenv("SPRING_PROFILES_ACTIVE"));
    }

    private boolean isLocalhost(String host) {
        return host == null || "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host);
    }

    private String buildQueryParams(String host, String rawQuery) {
        boolean isLocal = isLocalhost(host);
        String query = (rawQuery != null) ? rawQuery.trim() : "";

        if (!isLocal) {
            String lower = query.toLowerCase();
            if (!lower.contains("sslmode") && !lower.contains("ssl=")) {
                query = query.isEmpty() ? "sslmode=require" : query + "&sslmode=require";
            }
        }
        return query;
    }
}

