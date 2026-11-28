package com.restaurant.system.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@EnabledIfEnvironmentVariable(named = "POS_READ_TEST_POSTGRES_URL", matches = "jdbc:postgresql://127\\.0\\.0\\.1:55485/postgres")
class OrderReadIndexesPostgresTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String FIRST_INDEX = "idx_order_items_order_created";
    private static final Map<String, String> QUERIES = Map.of(
        FIRST_INDEX, "select * from order_items where order_id=7001 order by created_at,id",
        "idx_order_item_options_order_item", "select * from order_item_options where order_item_id in (21001,21002,21003) order by id",
        "idx_kitchen_tasks_order_created", "select * from kitchen_tasks where order_id=7001 order by created_at,id",
        "idx_frontdesk_beverage_items_order_created", "select * from frontdesk_beverage_items where order_id=7001 order by created_at,id",
        "idx_print_jobs_inbox_order_created", """
            select module_code,status from print_jobs
            where store_id=1 and order_id=7001 order by created_at desc,id desc
            """
    );
    private static final String LEDGER = """
        select version,script,checksum,success from flyway_schema_history order by installed_rank
        """;

    @Test
    void concurrentIndexesPreserveRowsAndAllowWritersDuringLockWait(@TempDir Path rollbackMigrations) throws Exception {
        var base = System.getenv("POS_READ_TEST_POSTGRES_URL");
        var user = System.getProperty("user.name");
        var name = "pos_read_" + UUID.randomUUID().toString().replace("-", "");
        var url = base.substring(0, base.lastIndexOf('/') + 1) + name;
        try (var control = DriverManager.getConnection(base, user, ""); var statement = control.createStatement()) {
            assertThat(control.getMetaData().getDatabaseMajorVersion()).isEqualTo(16);
            statement.execute("CREATE DATABASE " + name);
            try {
                verify(url, user, rollbackMigrations);
            } finally {
                statement.execute("DROP DATABASE " + name + " WITH (FORCE)");
            }
        }
    }

    private void verify(String url, String user, Path rollbackMigrations) throws Exception {
        var source = new DriverManagerDataSource(url, user, "");
        var db = new JdbcTemplate(source);
        var baseline = Flyway.configure().dataSource(source).target("41").load();
        baseline.migrate();
        var originalLedger = db.queryForList(LEDGER);
        seed(db);

        Map<String, List<Map<String, Object>>> results = new LinkedHashMap<>();
        Map<String, Long> baselineBuffers = new LinkedHashMap<>();
        for (var query : QUERIES.entrySet()) {
            var rows = db.queryForList(query.getValue());
            assertThat(rows).isNotEmpty();
            results.put(query.getKey(), rows);
            var plan = explain(db, query.getValue());
            assertThat(plan.findValuesAsText("Node Type")).contains("Seq Scan");
            baselineBuffers.put(query.getKey(), sharedBuffers(plan));
        }

        var next = Flyway.configure().dataSource(source)
            .configuration(Map.of("flyway.postgresql.transactional.lock", "false")).load();
        try (var heldWriter = source.getConnection(); var writerStatement = heldWriter.createStatement()) {
            heldWriter.setAutoCommit(false);
            writerStatement.executeUpdate("update order_items set quantity=2 where id=1");

            var migration = CompletableFuture.supplyAsync(() -> catchThrowable(next::migrate));
            var clockLimit = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
            boolean waitingForWriter = false;
            while (System.nanoTime() < clockLimit && !migration.isDone()) {
                if (Boolean.TRUE.equals(db.queryForObject("""
                    select exists(select 1 from pg_stat_progress_create_index
                                  where relid='order_items'::regclass and phase like 'waiting for writers%')
                    """, Boolean.class))) {
                    waitingForWriter = true;
                    break;
                }
                Thread.sleep(20);
            }
            assertThat(waitingForWriter).isTrue();
            assertThat(migration.isDone()).isFalse();
            try (var otherWriter = source.getConnection(); var otherStatement = otherWriter.createStatement()) {
                otherStatement.execute("set lock_timeout='500ms'");
                assertThat(otherStatement.executeUpdate("update order_items set quantity=3 where id=2")).isEqualTo(1);
            }
            assertThat(migration.get(6, TimeUnit.SECONDS)).hasMessageContaining("lock timeout");
            heldWriter.rollback();
        }

        assertThat(db.queryForObject("""
            select not indisvalid from pg_index
            where indexrelid='public.idx_order_items_order_created'::regclass
            """, Boolean.class)).isTrue();
        assertThat(db.queryForObject("select success from flyway_schema_history where version='42'", Boolean.class)).isFalse();

        // Scratch recovery only: failed Flyway entries and invalid indexes are
        // distinct. Do not let an existing name hide a half-built index.
        next.repair();
        assertThatThrownBy(next::migrate).hasMessageContaining("has an unexpected definition or must be recovered");
        db.execute("drop index concurrently public." + FIRST_INDEX);
        next.repair();

        // A failed external prebuild also leaves an invalid index, but keeps
        // the live Flyway ledger at its original V41, ready for old-app startup.
        try (var heldWriter = source.getConnection(); var statement = heldWriter.createStatement()) {
            heldWriter.setAutoCommit(false);
            statement.executeUpdate("update order_items set quantity=2 where id=1");
            var failedPrebuild = runPrebuild(url, user);
            assertThat(failedPrebuild.exitCode()).isNotZero();
            assertThat(failedPrebuild.output()).contains("lock timeout");
            heldWriter.rollback();
        }
        assertThat(db.queryForList(LEDGER)).isEqualTo(originalLedger);
        assertThatCode(baseline::validate).doesNotThrowAnyException();
        db.execute("drop index concurrently public." + FIRST_INDEX);

        // A normal migrate only records V42 after all five indexes were prebuilt.
        var prebuild = runPrebuild(url, user);
        assertThat(prebuild.exitCode()).as("%s", prebuild.output()).isZero();
        assertThat(db.queryForList(LEDGER)).isEqualTo(originalLedger);

        var applied = next.migrate();
        assertThat(applied.migrationsExecuted).isEqualTo(1);
        assertThat(db.queryForObject("select success from flyway_schema_history where version='42'", Boolean.class)).isTrue();
        assertThat(db.queryForList(LEDGER).subList(0, originalLedger.size())).isEqualTo(originalLedger);
        assertThat(next.migrate().migrationsExecuted).isZero();

        for (var query : QUERIES.entrySet()) {
            assertThat(db.queryForList(query.getValue())).isEqualTo(results.get(query.getKey()));
            var plan = explain(db, query.getValue());
            assertThat(plan.findValuesAsText("Index Name")).contains(query.getKey());
            assertThat(sharedBuffers(plan)).isLessThan(baselineBuffers.get(query.getKey()));
            System.out.printf("%s shared buffers: %d -> %d%n",
                query.getKey(), baselineBuffers.get(query.getKey()), sharedBuffers(plan));
        }

        // The last deployed code has no V42 resource. Its application rollback
        // must validate the additive migration without dropping indexes.
        try (var migrations = Files.list(Path.of("src/main/resources/db/migration"))) {
            for (var path : migrations.toList()) {
                if (!path.getFileName().toString().startsWith("V42__")) {
                    Files.copy(path, rollbackMigrations.resolve(path.getFileName()));
                }
            }
        }
        var previousApp = Flyway.configure().dataSource(source).locations("filesystem:" + rollbackMigrations).load();
        assertThatCode(previousApp::validate).doesNotThrowAnyException();
    }

    private record Prebuild(int exitCode, String output) {}

    private Prebuild runPrebuild(String url, String user) throws Exception {
        var file = Path.of("src/main/resources/db/migration/V42__index_order_detail_and_print_job_reads.sql").toAbsolutePath();
        var process = new ProcessBuilder("psql", "-X", "-v", "ON_ERROR_STOP=1", "-U", user,
            url.substring("jdbc:".length()), "-f", file.toString()).redirectErrorStream(true).start();
        if (!process.waitFor(30, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new AssertionError("The isolated prebuild did not complete in time");
        }
        try (var output = process.getInputStream()) {
            return new Prebuild(process.exitValue(), new String(output.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private long sharedBuffers(JsonNode plan) {
        var root = plan.get(0).get("Plan");
        return root.path("Shared Hit Blocks").asLong() + root.path("Shared Read Blocks").asLong();
    }

    private void seed(JdbcTemplate db) {
        db.execute("""
            insert into orders(id, status, store_id)
            select n, 'completed', case when n % 3 = 0 then 2 else 1 end from generate_series(1, 24000) n;
            insert into order_items(id, order_id, created_at, quantity)
            select n, (n + 2) / 3, timestamp '2026-11-01' + n * interval '1 second', 1
            from generate_series(1, 72000) n;
            insert into order_item_options(order_item_id, option_code_snapshot)
            select ((n + 2) / 3), 'synthetic' from generate_series(1, 216000) n;
            insert into kitchen_tasks(order_id, created_at, status)
            select (n + 2) / 3, timestamp '2026-11-01' + n * interval '1 second', 'completed'
            from generate_series(1, 72000) n;
            insert into frontdesk_beverage_items(order_id, created_at, status)
            select (n + 1) / 2, timestamp '2026-11-01' + n * interval '1 second', 'served'
            from generate_series(1, 48000) n;
            insert into print_jobs(store_id, order_id, created_at, module_code, status, payload_snapshot, rendered_text_snapshot, escpos_payload_base64)
            select case when n % 3 = 0 then 2 else 1 end, (n + 2) / 3, timestamp '2026-11-01' + n * interval '1 second',
                case when n % 2 = 0 then 'GRAB' else 'HOT_KITCHEN' end,
                case when n % 121 = 0 then 'FAILED' else 'PRINTED' end,
                'synthetic-payload', 'synthetic-ticket', 'c3ludGhldGlj' from generate_series(1, 72000) n;
            analyze order_items;
            analyze order_item_options;
            analyze kitchen_tasks;
            analyze frontdesk_beverage_items;
            analyze print_jobs;
            """);
    }

    private JsonNode explain(JdbcTemplate db, String query) throws Exception {
        var plan = db.queryForObject("explain (analyze, buffers, format json) " + query, String.class);
        return JSON.readTree(plan);
    }
}
