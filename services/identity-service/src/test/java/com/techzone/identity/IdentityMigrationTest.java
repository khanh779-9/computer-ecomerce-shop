package com.techzone.identity;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest(properties = {
        "JWT_SECRET=ci-only-jwt-secret-with-at-least-32-characters",
        "JWT_ISSUER=techzone-computer"
})
class IdentityMigrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void identitySchemaAndTablesExist() {
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('identity.internal_users')::text", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('identity.customers')::text", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('identity.customer_addresses')::text", String.class));
        assertNotNull(jdbcTemplate.queryForObject(
                "SELECT to_regclass('identity.system_settings')::text", String.class));
    }

    @Test
    void identityMigrationsAreAuditedSeparatelyFromMonolith() {
        Integer migrations = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                  FROM identity.identity_flyway_schema_history
                 WHERE success = true
                   AND version IN ('1', '2', '3', '4')
                """,
                Integer.class
        );
        assertNotNull(migrations);
        assertEquals(4, migrations);
    }

    @Test
    void emailIsUniqueInsideEachIdentityTable() {
        Integer constraints = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                  FROM pg_constraint
                 WHERE connamespace = 'identity'::regnamespace
                   AND contype = 'u'
                """,
                Integer.class
        );
        assertNotNull(constraints);
        assertEquals(3, constraints);
    }
}
