package com.restaurant.system.order.controller;

import com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration;
import com.restaurant.system.audit.service.AuditLogService;
import com.restaurant.system.common.auth.AuthorizationService;
import com.restaurant.system.common.auth.Capability;
import com.restaurant.system.common.auth.ForbiddenException;
import com.restaurant.system.common.exception.GlobalExceptionHandler;
import com.restaurant.system.modules.ModuleKeys;
import com.restaurant.system.modules.StoreModuleAccessEvaluator;
import com.restaurant.system.order.entity.Order;
import com.restaurant.system.order.repository.OrderRepository;
import com.restaurant.system.order.service.OrderService;
import com.restaurant.system.printing.service.PrintDispatcherService;
import com.restaurant.system.printing.service.PrintJobService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.stream.Collectors;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DataJpaTest(properties = {"spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=create-drop", "spring.jpa.show-sql=false"})
@ContextConfiguration(classes = OrderReconciliationControllerTest.JpaConfiguration.class)
class OrderReconciliationControllerTest {
    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = MybatisPlusAutoConfiguration.class)
    @EntityScan(basePackageClasses = Order.class)
    @EnableJpaRepositories(basePackageClasses = OrderRepository.class,
        includeFilters = @org.springframework.context.annotation.ComponentScan.Filter(
            type = org.springframework.context.annotation.FilterType.ASSIGNABLE_TYPE, classes = OrderRepository.class))
    static class JpaConfiguration {}

    @Autowired private OrderRepository orders;
    private final AuthorizationService authorization = mock(AuthorizationService.class);
    private final StoreModuleAccessEvaluator modules = mock(StoreModuleAccessEvaluator.class);
    private final OrderService orderService = mock(OrderService.class);
    private MockMvc mvc;

    @BeforeEach void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new OrderController(orderService, authorization,
            mock(PrintDispatcherService.class), mock(PrintJobService.class), mock(AuditLogService.class),
            modules, orders)).setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test void returnsOnlyAuthorizedStoreStatusesForExactIdsWithoutOrderDetail() throws Exception {
        long completed = save(10L, "completed");
        long foreign = save(11L, "cancelled");
        long active = save(10L, "preparing");
        var ids = "[%d,%d,%d,%d,99999]".formatted(completed, foreign, active, completed);
        mvc.perform(post("/api/v1/orders/reconciliation-statuses")
                .contentType(MediaType.APPLICATION_JSON).content("{\"store_id\":10,\"order_ids\":" + ids + "}"))
            .andExpect(status().isOk())
            .andExpect(content().json("""
                {"success":true,"data":[{"id":%d,"status":"completed"},{"id":%d,"status":"preparing"}]}
                """.formatted(completed, active), false))
            .andExpect(jsonPath("$.data.length()").value(2))
            .andExpect(jsonPath("$.data[0].items").doesNotExist())
            .andExpect(jsonPath("$.data[0].store_id").doesNotExist());
        verify(authorization).requireForStore(10L, Capability.ORDER_VIEW_DETAIL);
        verify(modules).requireOperationalCapability(10L, ModuleKeys.ORDERING_POS);
        verifyNoInteractions(orderService);
    }

    @Test void deniesAnUnauthorizedStore() throws Exception {
        when(authorization.requireForStore(11L, Capability.ORDER_VIEW_DETAIL))
            .thenThrow(new ForbiddenException("Access denied"));
        mvc.perform(post("/api/v1/orders/reconciliation-statuses")
                .contentType(MediaType.APPLICATION_JSON).content("{\"store_id\":11,\"order_ids\":[1]}"))
            .andExpect(status().isForbidden());
        verifyNoInteractions(modules, orderService);
    }

    @Test void rejectsEmptyInvalidAndOversizedBatches() throws Exception {
        var oversized = Collections.nCopies(201, "1").stream().collect(Collectors.joining(",", "[", "]"));
        for (String ids : new String[]{"[]", "[0]", "[null]", oversized}) {
            mvc.perform(post("/api/v1/orders/reconciliation-statuses")
                    .contentType(MediaType.APPLICATION_JSON).content("{\"store_id\":10,\"order_ids\":" + ids + "}"))
                .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(authorization, modules, orderService);
    }

    private Long save(Long storeId, String status) {
        Order order = new Order();
        order.store_id = storeId;
        order.status = status;
        return orders.saveAndFlush(order).id;
    }
}
