package com.restaurant.system.integration.ubereats.service;

import com.restaurant.system.integration.ubereats.entity.UberEatsOrder;
import com.restaurant.system.integration.ubereats.repository.UberEatsInboxReadRepository;
import com.restaurant.system.order.dto.CreateOrderRequest;

import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Read-only projection of durable kitchen jobs; cancel/edit warnings take precedence over printing.
 */
@Service
public class UberEatsKitchenView {
    public record State(String status, String grab, String hotKitchen) {}

    public record Content(List<String> mappedItems, List<String> rawItems, String orderNote) {}

    private static final List<String> MODULES = List.of("GRAB", "HOT_KITCHEN");

    private final UberEatsInboxReadRepository reads;
    private final UberEatsOrderTransactions tx;

    public UberEatsKitchenView(UberEatsInboxReadRepository reads, UberEatsOrderTransactions tx) {
        this.reads = reads;
        this.tx = tx;
    }

    public State state(UberEatsOrder row) {
        return states(row.storeId, List.of(row)).get(row);
    }

    /** A Store list needs one job read and at most one missing-module Outbox read. */
    public Map<UberEatsOrder, State> states(Long storeId, List<UberEatsOrder> rows) {
        var localOrderIds = new LinkedHashSet<Long>();
        for (var row : rows) {
            if (!Objects.equals(storeId, row.storeId)) {
                throw new IllegalArgumentException("Uber Inbox rows must belong to the requested Store");
            }
            if (row.localOrderId != null) {
                localOrderIds.add(row.localOrderId);
            }
        }

        Map<String, String> statuses = new HashMap<>();
        if (!localOrderIds.isEmpty()) {
            reads.latestJobs(storeId, localOrderIds).forEach(job ->
                    statuses.put(sourceKey(job.orderId(), job.module()), job.status()));
            var missing = localOrderIds.stream()
                    .flatMap(id -> MODULES.stream().map(module -> sourceKey(id, module)))
                    .filter(key -> !statuses.containsKey(key))
                    .toList();
            if (!missing.isEmpty()) {
                reads.dispatches(storeId, missing).forEach(event ->
                        statuses.putIfAbsent(event.sourceKey(), event.status()));
            }
        }

        Map<UberEatsOrder, State> result = new IdentityHashMap<>();
        for (var row : rows) {
            var state = row.localOrderId == null
                    ? new State(row.status, "WAITING", "WAITING")
                    : project(row,
                            statuses.getOrDefault(sourceKey(row.localOrderId, "GRAB"), "WAITING"),
                            statuses.getOrDefault(sourceKey(row.localOrderId, "HOT_KITCHEN"), "NOT_REQUIRED"));
            result.put(row, state);
        }
        return result;
    }

    private static String sourceKey(Long orderId, String module) {
        return "submit:" + orderId + ":" + module;
    }

    private State project(UberEatsOrder row, String grab, String hot) {
        String status = row.status;
        if ("KITCHEN_MIRROR".equals(row.processingMode) && "RELEASED_TO_KITCHEN".equals(status)) {
            var required =
                    List.of(grab, hot).stream().filter(s -> !"NOT_REQUIRED".equals(s)).toList();
            long done = required.stream().filter("PRINTED"::equals).count();
            if (!required.isEmpty() && done == required.size()) status = "PRINTED";
            else if (done > 0) status = "PRINT_PARTIAL";
            else if (required.stream()
                    .anyMatch(
                            s ->
                                    Set.of(
                                                    "FAILED",
                                                    "CANCELLED",
                                                    "POLICY_BLOCKED",
                                                    "CAPABILITY_UNAVAILABLE",
                                                    "SKIPPED")
                                            .contains(s))) status = "PRINT_FAILED";
        }
        return new State(status, grab, hot);
    }

    public Content content(UberEatsOrder row) {
        if (row.localRequestJson == null) return new Content(List.of(), List.of(), null);
        var request = tx.decode(row.localRequestJson, CreateOrderRequest.class);
        return new Content(mappedItems(request), rawItems(request), request.external_order_note_snapshot);
    }

    private List<String> mappedItems(CreateOrderRequest request) {
        return request.items.stream()
                .filter(item -> item.external_kitchen_snapshot == null || !item.external_kitchen_snapshot.rawRoot())
                .map(
                        item ->
                                item.item_name_snapshot_zh
                                        + " ×"
                                        + item.quantity
                                        + (item.options.isEmpty()
                                                ? ""
                                                : " · "
                                                        + String.join(
                                                                " / ",
                                                                item.options.stream()
                                                                        .map(
                                                                                option ->
                                                                                        option.option_name_snapshot_zh)
                                                                        .filter(Objects::nonNull)
                                                                        .toList())))
                .toList();
    }
    /** New imports freeze this separately; null identifies legacy requests without this field. */
    public String orderNote(UberEatsOrder row) {
        if (row.localRequestJson == null) return null;
        return tx.decode(row.localRequestJson, CreateOrderRequest.class).external_order_note_snapshot;
    }

    public List<String> rawItems(UberEatsOrder row) {
        if (row.localRequestJson == null) return List.of();
        return rawItems(tx.decode(row.localRequestJson, CreateOrderRequest.class));
    }

    private List<String> rawItems(CreateOrderRequest request) {
        List<String> lines = new ArrayList<>();
        for (var item : request.items) {
            var raw = item.external_kitchen_snapshot;
            if (raw == null) continue;
            lines.add((raw.rawRoot() ? raw.itemName() : item.item_name_snapshot_zh) + " ×" + item.quantity);
            appendRaw(lines, raw.modifiers(), 1);
        }
        return List.copyOf(lines);
    }

    private void appendRaw(List<String> lines, List<com.restaurant.system.order.dto.ExternalKitchenSnapshot.Modifier> modifiers, int multiplier) {
        for (var raw : modifiers) {
            if (raw.parentContext() != null && !raw.parentContext().isEmpty())
                lines.add("选项归属：" + raw.parentContext().stream().map(c -> c.name())
                        .collect(java.util.stream.Collectors.joining(" → ")));
            lines.add((raw.removed() ? "去除 " : "") + raw.name() + " ×" + Math.multiplyExact(multiplier, raw.quantity()));
            appendRaw(lines, raw.modifiers(), Math.multiplyExact(multiplier, raw.quantity()));
        }
    }

}
