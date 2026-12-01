package com.fromdevtodev.northside.booking;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.StreamUtils;
import org.testcontainers.containers.PostgreSQLContainer;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Base class for the tests that need a real PostgreSQL. One container is started for the whole test
 * run (Docker must be running). Each test chooses which design it wants to exercise by calling
 * {@link #createSchema(Design)}.
 */
@SpringBootTest(properties = {
        // The concurrency test holds one transaction (and so one connection) per parallel request.
        "spring.datasource.hikari.maximum-pool-size=40",
        "spring.datasource.hikari.minimum-idle=2"
})
abstract class PostgresIntegrationTest {

    /** The two designs from the video. */
    enum Design {
        /** Check-then-write with no constraint: correct for one request at a time, unsafe under concurrency. */
        NAIVE,
        /** The same flow plus {@code CREATE UNIQUE INDEX one_active_booking ... WHERE status = 'active'}. */
        UNIQUE_INDEX
    }

    protected static final Instant TEN_O_CLOCK = Instant.parse("2030-01-01T10:00:00Z");

    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    protected JdbcClient jdbc;

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void startFromAnEmptyDatabase() {
        run("db/00_reset.sql");
    }

    /** Creates the schema for one design and adds one provider (Dr. Rivera, id 1) and 100 patients. */
    protected void createSchema(Design design) {
        run("db/01_schema_naive.sql");
        if (design == Design.UNIQUE_INDEX) {
            run("db/02_fix_unique_index.sql");
        }
        jdbc.sql("INSERT INTO providers (id, name) VALUES (1, 'Dr. Rivera')").update();
        jdbc.sql("INSERT INTO patients (id, name) SELECT g, 'Patient ' || g FROM generate_series(1, 100) g").update();
    }

    /** Runs the audit query from the chapter (04_invariant_audit.sql). Empty means the invariant holds. */
    protected List<Map<String, Object>> auditInvariant() {
        try {
            String sql = StreamUtils.copyToString(
                    new ClassPathResource("db/04_invariant_audit.sql").getInputStream(), StandardCharsets.UTF_8);
            return jdbc.sql(sql).query().listOfRows();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    protected long activeBookings() {
        return jdbc.sql("SELECT count(*) FROM bookings WHERE status = 'active'").query(Long.class).single();
    }

    private void run(String classpathScript) {
        new ResourceDatabasePopulator(new ClassPathResource(classpathScript)).execute(dataSource);
    }
}
