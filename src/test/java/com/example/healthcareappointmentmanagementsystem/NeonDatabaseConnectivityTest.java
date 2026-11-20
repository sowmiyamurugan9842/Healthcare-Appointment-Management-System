package com.example.healthcareappointmentmanagementsystem;

import com.example.healthcareappointmentmanagementsystem.config.DatabaseConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

public class NeonDatabaseConnectivityTest {

    private static final Logger log = LoggerFactory.getLogger(NeonDatabaseConnectivityTest.class);

    @Test
    @DisplayName("Verify Neon PostgreSQL URL Parsing and Automatic SSL Enforcement")
    void testNeonUrlParsingAndSslEnforcement() {
        DatabaseConfig config = new DatabaseConfig();

        // 1. Standard Neon URL with explicit sslmode
        String neonUrl1 = "postgresql://neondb_owner:npg_secret123@ep-cool-fog-123456.us-east-2.aws.neon.tech/neondb?sslmode=require";
        DataSource ds1 = config.dataSource(neonUrl1, "localhost", "5432", "healthcare_db", "postgres", "");
        assertTrue(ds1 instanceof HikariDataSource);
        HikariDataSource hds1 = (HikariDataSource) ds1;

        assertEquals("neondb_owner", hds1.getUsername());
        assertEquals("npg_secret123", hds1.getPassword());
        assertTrue(hds1.getJdbcUrl().contains("jdbc:postgresql://ep-cool-fog-123456.us-east-2.aws.neon.tech:5432/neondb"));
        assertTrue(hds1.getJdbcUrl().contains("sslmode=require"));
        assertEquals(20000, hds1.getConnectionTimeout());
        assertEquals(10, hds1.getMaximumPoolSize());
        hds1.close();

        // 2. Neon URL missing sslmode parameter -> must automatically inject sslmode=require
        String neonUrl2 = "postgresql://neondb_owner:npg_secret123@ep-cool-fog-123456.us-east-2.aws.neon.tech/neondb";
        DataSource ds2 = config.dataSource(neonUrl2, "localhost", "5432", "healthcare_db", "postgres", "");
        HikariDataSource hds2 = (HikariDataSource) ds2;
        assertTrue(hds2.getJdbcUrl().contains("sslmode=require"), "Must automatically enforce SSL for remote cloud hosts");
        hds2.close();
    }

    @Test
    @DisplayName("Verify Live Neon Database Connectivity if DATABASE_URL is set in environment")
    void testLiveNeonConnectionIfConfigured() {
        String envDatabaseUrl = System.getenv("DATABASE_URL");
        if (envDatabaseUrl == null || envDatabaseUrl.trim().isEmpty()) {
            envDatabaseUrl = System.getProperty("DATABASE_URL");
        }

        if (envDatabaseUrl == null || envDatabaseUrl.trim().isEmpty()) {
            log.info("==========================================================================");
            log.info("[NOTICE] No DATABASE_URL set in local environment.");
            log.info("Skipping live cloud database socket connection.");
            log.info("To test live connectivity against your Neon database, execute:");
            log.info("DATABASE_URL=\"postgresql://<user>:<password>@<endpoint>.neon.tech/neondb?sslmode=require\" ./mvnw test -Dtest=NeonDatabaseConnectivityTest");
            log.info("==========================================================================");
            return;
        }

        log.info("DATABASE_URL detected. Initiating live socket connection to PostgreSQL...");
        DatabaseConfig config = new DatabaseConfig();
        DataSource dataSource = config.dataSource(envDatabaseUrl, "localhost", "5432", "healthcare_db", "postgres", "");
        assertNotNull(dataSource);

        try (HikariDataSource ds = (HikariDataSource) dataSource;
             Connection conn = ds.getConnection();
             Statement stmt = conn.createStatement()) {

            assertNotNull(conn, "Connection should be successfully established");
            assertFalse(conn.isClosed(), "Connection should be open");

            try (ResultSet rs = stmt.executeQuery("SELECT version(), current_database(), current_user")) {
                assertTrue(rs.next());
                String version = rs.getString(1);
                String dbName = rs.getString(2);
                String user = rs.getString(3);
                log.info("==========================================================================");
                log.info("[SUCCESS] Successfully connected to live Neon PostgreSQL database!");
                log.info("Database Name: {}", dbName);
                log.info("Connected User: {}", user);
                log.info("PostgreSQL Version: {}", version);
                log.info("==========================================================================");
            }
        } catch (Exception e) {
            log.error("Failed to connect to Neon PostgreSQL database: {}", e.getMessage(), e);
            fail("Live database connection to Neon failed: " + e.getMessage());
        }
    }
}

