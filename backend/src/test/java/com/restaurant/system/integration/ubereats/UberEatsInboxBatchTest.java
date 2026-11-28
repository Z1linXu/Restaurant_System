package com.restaurant.system.integration.ubereats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.restaurant.system.audit.service.AuditLogService;
import com.restaurant.system.common.auth.AuthorizationService;
import com.restaurant.system.common.auth.StoreAccessService;
import com.restaurant.system.integration.ubereats.config.UberEatsProperties;
import com.restaurant.system.integration.ubereats.controller.UberEatsInboxController;
import com.restaurant.system.integration.ubereats.entity.UberEatsOrder;
import com.restaurant.system.integration.ubereats.mapping.UberEatsMenuMappingService;
import com.restaurant.system.integration.ubereats.repository.UberEatsInboxReadRepository;
import com.restaurant.system.integration.ubereats.repository.UberEatsInboxReadRepository.Dispatch;
import com.restaurant.system.integration.ubereats.repository.UberEatsInboxReadRepository.Job;
import com.restaurant.system.integration.ubereats.repository.UberEatsOrderRepository;
import com.restaurant.system.integration.ubereats.service.UberEatsConfigurationService;
import com.restaurant.system.integration.ubereats.service.UberEatsKitchenView;
import com.restaurant.system.integration.ubereats.service.UberEatsOrderImportService;
import com.restaurant.system.integration.ubereats.service.UberEatsOrderTransactions;
import com.restaurant.system.modules.StoreModuleAccessEvaluator;
import com.restaurant.system.order.dto.CreateOrderRequest;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

class UberEatsInboxBatchTest {
    private final UberEatsInboxReadRepository reads = mock(UberEatsInboxReadRepository.class);
    private final UberEatsOrderTransactions tx = mock(UberEatsOrderTransactions.class);
    private final UberEatsKitchenView kitchen = new UberEatsKitchenView(reads, tx);

    @Test
    void existingOrdersEndpointKeepsItsArrayOrderAndUsesOnlyTwoPrintStateReadsForTwoHundredRows() {
        List<UberEatsOrder> rows = new ArrayList<>();
        List<Job> jobs = new ArrayList<>();
        List<Long> ids = LongStream.iterate(200, id -> id - 1).limit(200).boxed().toList();
        for (Long id : ids) {
            rows.add(order(id, 1L, "RELEASED_TO_KITCHEN"));
            jobs.add(new Job(id, "GRAB", "PRINTED"));
        }
        var lookupIds = new LinkedHashSet<>(ids);
        var missing = ids.stream().map(id -> "submit:" + id + ":HOT_KITCHEN").toList();
        when(reads.latestJobs(1L, lookupIds)).thenReturn(jobs);
        when(reads.dispatches(1L, missing)).thenReturn(
                List.of(new Dispatch("submit:200:HOT_KITCHEN", "PENDING")));

        var orders = mock(UberEatsOrderRepository.class);
        var config = new UberEatsProperties();
        when(orders.todayInbox(eq(config.environment), eq(1L), any(), any(), any(), any(),
                eq(PageRequest.of(0, 200)))).thenReturn(rows);
        var controller = new UberEatsInboxController(mock(AuthorizationService.class),
                mock(StoreAccessService.class), config, orders, tx,
                mock(UberEatsOrderImportService.class), mock(UberEatsConfigurationService.class),
                mock(UberEatsMenuMappingService.class), mock(StoreModuleAccessEvaluator.class),
                mock(AuditLogService.class), kitchen);

        var result = controller.inbox(1L).getData();

        assertThat(result).extracting(UberEatsInboxController.InboxOrder::id).containsExactlyElementsOf(ids);
        assertThat(result.get(0).status()).isEqualTo("PRINT_PARTIAL");
        assertThat(result.get(0).hot_kitchen_status()).isEqualTo("PENDING");
        assertThat(result.get(1).status()).isEqualTo("PRINTED");
        assertThat(result.get(1).hot_kitchen_status()).isEqualTo("NOT_REQUIRED");
        verify(reads).latestJobs(1L, lookupIds);
        verify(reads).dispatches(1L, missing);
        verifyNoMoreInteractions(reads);
    }

    @Test
    void orderWithoutLocalOrderIdDoesNotQueryAndAnotherStoreIsRejectedBeforeAnyRead() {
        var waiting = order(3L, 1L, "WAITING_FOR_ACCEPTANCE");
        waiting.localOrderId = null;

        assertThat(kitchen.state(waiting))
                .isEqualTo(new UberEatsKitchenView.State("WAITING_FOR_ACCEPTANCE", "WAITING", "WAITING"));
        assertThatThrownBy(() -> kitchen.states(1L, List.of(waiting, order(3L, 2L, "RELEASED_TO_KITCHEN"))))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(reads);
    }

    @Test
    void durableJobsNeedNoOutboxReadAndKeepCancelEditAndUncertainSemantics() {
        var cancelled = order(1L, 1L, "CANCELLED_AFTER_RELEASE");
        var edited = order(2L, 1L, "EDIT_REVIEW_REQUIRED");
        var uncertain = order(3L, 1L, "RELEASED_TO_KITCHEN");
        var ids = new LinkedHashSet<>(List.of(1L, 2L, 3L));
        when(reads.latestJobs(1L, ids)).thenReturn(List.of(
                new Job(1L, "GRAB", "PRINTED"), new Job(1L, "HOT_KITCHEN", "PRINTED"),
                new Job(2L, "GRAB", "PRINTED"), new Job(2L, "HOT_KITCHEN", "PRINTED"),
                new Job(3L, "GRAB", "UNCERTAIN"), new Job(3L, "HOT_KITCHEN", "PENDING")));

        var result = kitchen.states(1L, List.of(cancelled, edited, uncertain));

        assertThat(result.get(cancelled).status()).isEqualTo(cancelled.status);
        assertThat(result.get(edited).status()).isEqualTo(edited.status);
        assertThat(result.get(uncertain)).isEqualTo(
                new UberEatsKitchenView.State("RELEASED_TO_KITCHEN", "UNCERTAIN", "PENDING"));
        verify(reads).latestJobs(1L, ids);
        verifyNoMoreInteractions(reads);
    }

    @Test
    void mappedRawAndNoteContentReadTheSameFrozenRequestOnce() {
        var request = new CreateOrderRequest();
        request.items = List.of();
        request.external_order_note_snapshot = "synthetic note";
        when(tx.decode("synthetic", CreateOrderRequest.class)).thenReturn(request);
        var row = order(1L, 1L, "RELEASED_TO_KITCHEN");
        row.localRequestJson = "synthetic";

        assertThat(kitchen.content(row)).isEqualTo(
                new UberEatsKitchenView.Content(List.of(), List.of(), "synthetic note"));
        verify(tx).decode("synthetic", CreateOrderRequest.class);
    }

    private static UberEatsOrder order(Long id, Long storeId, String status) {
        var row = new UberEatsOrder();
        row.id = id;
        row.localOrderId = id;
        row.storeId = storeId;
        row.status = status;
        row.processingMode = "KITCHEN_MIRROR";
        return row;
    }
}
