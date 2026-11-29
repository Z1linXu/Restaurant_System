package com.restaurant.system.integration.ubereats.repository;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Read only the print and dispatch status used by the Uber Inbox. */
@Repository
public class UberEatsInboxReadRepository {
    public record Job(Long orderId, String module, String status) {}
    public record Dispatch(String sourceKey, String status) {}

    private final NamedParameterJdbcTemplate db;

    public UberEatsInboxReadRepository(NamedParameterJdbcTemplate db) {
        this.db = db;
    }

    public List<Job> latestJobs(Long storeId, Collection<Long> orderIds) {
        if (orderIds.isEmpty()) {
            return List.of();
        }
        return db.query("""
                SELECT order_id, module_code, status FROM (
                    SELECT order_id, module_code, status,
                           row_number() OVER (
                               PARTITION BY order_id, module_code ORDER BY created_at DESC, id DESC
                           ) AS position
                    FROM print_jobs
                    WHERE store_id = :store AND order_id IN (:orders)
                      AND module_code IN ('GRAB', 'HOT_KITCHEN')
                ) latest
                WHERE position = 1
                """, Map.of("store", storeId, "orders", orderIds),
                (row, index) -> new Job(row.getLong("order_id"), row.getString("module_code"),
                        row.getString("status")));
    }

    public List<Dispatch> dispatches(Long storeId, Collection<String> sourceKeys) {
        if (sourceKeys.isEmpty()) {
            return List.of();
        }
        return db.query("""
                SELECT source_key, status FROM order_dispatch_outbox
                WHERE store_id = :store AND source_key IN (:keys)
                """, Map.of("store", storeId, "keys", sourceKeys),
                (row, index) -> new Dispatch(row.getString("source_key"), row.getString("status")));
    }
}
