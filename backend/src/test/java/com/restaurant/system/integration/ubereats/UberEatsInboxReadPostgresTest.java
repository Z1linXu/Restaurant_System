package com.restaurant.system.integration.ubereats;

import static org.assertj.core.api.Assertions.assertThat;

import com.restaurant.system.integration.ubereats.repository.UberEatsInboxReadRepository;
import com.restaurant.system.integration.ubereats.repository.UberEatsInboxReadRepository.Dispatch;
import com.restaurant.system.integration.ubereats.repository.UberEatsInboxReadRepository.Job;

import java.sql.Timestamp;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/** Local synthetic PostgreSQL connection. Temporary tables disappear when the test closes it. */
@EnabledIfEnvironmentVariable(
        named = "RESOURCE_TEST_POSTGRES_URL", matches = "jdbc:postgresql://127\\.0\\.0\\.1:55486/postgres")
class UberEatsInboxReadPostgresTest {
    @Test
    void queriesOnlyNarrowFieldsAndSelectsTheLatestStoreScopedPrintAndDispatchStates() {
        var source = new SingleConnectionDataSource(System.getenv("RESOURCE_TEST_POSTGRES_URL"),
                System.getProperty("user.name"), "", true);
        try {
            var db = new JdbcTemplate(source);
            var reads = new UberEatsInboxReadRepository(new NamedParameterJdbcTemplate(source));
            db.execute("""
                    CREATE TEMP TABLE print_jobs (
                        id bigint primary key, store_id bigint, order_id bigint,
                        module_code text, status text, created_at timestamp
                    )
                    """);
            db.execute("""
                    CREATE TEMP TABLE order_dispatch_outbox (
                        store_id bigint, source_key text unique, status text
                    )
                    """);
            job(db, 10, 1, 100, "GRAB", "FAILED", "2026-11-03 12:00:00");
            job(db, 11, 1, 100, "GRAB", "PRINTED", "2026-11-03 12:00:00");
            job(db, 12, 2, 100, "GRAB", "PENDING", "2026-11-03 13:00:00");
            job(db, 9, 1, 100, "HOT_KITCHEN", "PRINTED", "2026-11-03 15:00:00");
            job(db, 20, 1, 100, "HOT_KITCHEN", "FAILED", "2026-11-03 14:00:00");
            job(db, 21, 1, 100, "FRONTDESK_RECEIPT", "PENDING", "2026-11-03 15:00:00");
            job(db, 22, 1, 101, "GRAB", "PENDING", "2026-11-03 15:00:00");
            db.update("INSERT INTO order_dispatch_outbox VALUES (?, ?, ?)", 1, "submit:102:HOT_KITCHEN", "FAILED");
            db.update("INSERT INTO order_dispatch_outbox VALUES (?, ?, ?)", 2, "submit:100:GRAB", "PENDING");

            assertThat(reads.latestJobs(1L, List.of(100L, 102L))).containsExactlyInAnyOrder(
                    new Job(100L, "GRAB", "PRINTED"), new Job(100L, "HOT_KITCHEN", "PRINTED"));
            assertThat(reads.latestJobs(2L, List.of(100L))).containsExactly(new Job(100L, "GRAB", "PENDING"));
            assertThat(reads.dispatches(1L, List.of("submit:100:GRAB", "submit:102:HOT_KITCHEN")))
                    .containsExactly(new Dispatch("submit:102:HOT_KITCHEN", "FAILED"));
        } finally {
            source.destroy();
        }
    }

    private static void job(JdbcTemplate db, long id, long store, long order, String module, String status, String time) {
        db.update("INSERT INTO print_jobs VALUES (?, ?, ?, ?, ?, ?)",
                id, store, order, module, status, Timestamp.valueOf(time));
    }
}
