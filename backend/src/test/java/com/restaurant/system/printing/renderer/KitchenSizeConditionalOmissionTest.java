package com.restaurant.system.printing.renderer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.restaurant.system.kitchen.entity.KitchenTask;
import com.restaurant.system.order.entity.Order;
import com.restaurant.system.order.entity.OrderItem;
import com.restaurant.system.order.entity.OrderItemOption;
import com.restaurant.system.printing.PrintModuleCode;
import com.restaurant.system.printing.dto.PrintRenderRequest;
import com.restaurant.system.printing.rules.PrintingDisplayRuleContext;
import com.restaurant.system.printing.semantic.HotKitchenPrintEligibilityService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class KitchenSizeConditionalOmissionTest {
    @ParameterizedTest
    @CsvSource({"size_regular,中碗,炸二", "size_large,大碗,大炸二", "size_small,小碗,小炸二"})
    void hotKitchenDropsOnlyConfiguredRegularSizeAndPreservesNoodleModifiersAndFrozenTask(String code, String label, String expected) {
        for (boolean update : List.of(false, true)) {
            var request = request(rules()); request.is_update_ticket = update;
            request.order_item_options.get(0).option_code_snapshot = code;
            request.order_item_options.get(0).option_name_snapshot_zh = label;
            var eligibility = mock(HotKitchenPrintEligibilityService.class);
            when(eligibility.resolveHotKitchenTasks(request)).thenReturn(request.kitchen_tasks);
            String text = new HotKitchenReceiptRenderer(eligibility).render(request);
            assertThat(text).contains(expected + "×1", "走黄瓜", "备注：保留中辣备注");
            assertThat(request.kitchen_tasks.get(0).special_instructions_snapshot).isEqualTo("中炸二 | 走黄瓜");
            assertThat(request.order_items.get(0).line_amount).isEqualByComparingTo("15.00");
        }
    }

    @Test
    void anotherStoreWithDefaultRulesStillPrintsRegularSize() {
        var request = request(PrintingDisplayRuleContext.defaultContext()); request.order.store_id = 1L;
        var eligibility = mock(HotKitchenPrintEligibilityService.class);
        when(eligibility.resolveHotKitchenTasks(request)).thenReturn(request.kitchen_tasks);
        assertThat(new HotKitchenReceiptRenderer(eligibility).render(request)).contains("中炸二×1");
    }

    @Test
    void anotherStableItemKeepsRegularSizeAndLiteralChineseTextIsNotStripped() {
        var request = request(rules());
        request.order_items.get(0).item_sku_snapshot = "dan_dan_noodle";
        var eligibility = mock(HotKitchenPrintEligibilityService.class);
        when(eligibility.resolveHotKitchenTasks(request)).thenReturn(request.kitchen_tasks);
        assertThat(new HotKitchenReceiptRenderer(eligibility).render(request)).contains("中担二×1", "保留中辣备注");
    }

    @Test
    void defaultNoodleStillOmitsItsOwnTokenAndConfiguredAliasRemainsUntouched() {
        var request = request(rules());
        request.order_item_options.get(1).option_code_snapshot = "noodle_leek_leaf";
        request.order_item_options.get(1).option_name_snapshot_zh = "韭叶";
        var eligibility = mock(HotKitchenPrintEligibilityService.class);
        when(eligibility.resolveHotKitchenTasks(request)).thenReturn(request.kitchen_tasks);
        assertThat(new HotKitchenReceiptRenderer(eligibility).render(request)).contains("炸×1").doesNotContain("中炸", "炸韭");
        ObjectNode content = (ObjectNode) request.printing_rules.content();
        for (var alias : content.withArray("item_aliases")) {
            if ("zha_jiang_noodle".equals(alias.path("item_sku").asText())) {
                ((ObjectNode) alias.path("outputs")).put("HOT_KITCHEN", "中炸店用别名");
            }
        }
        assertThat(new HotKitchenReceiptRenderer(eligibility).render(request)).contains("中炸店用别名×1");
    }

    @Test
    void frontdeskReceiptRetainsCustomerSizeAndStoredMoney() {
        var request = request(rules());
        String text = new FrontdeskReceiptRenderer().render(request);
        assertThat(text).contains("中碗炸酱面", "$15.00", "保留中辣备注");
    }

    @Test
    void grabDoesNotRewriteHistoricalTaskSnapshotsWhenNewRuleIsSelected() {
        var request = request(rules());
        String frozen = request.kitchen_tasks.get(0).special_instructions_snapshot;
        assertThat(new GrabReceiptRenderer().render(request)).contains("中炸二×1");
        assertThat(request.kitchen_tasks.get(0).special_instructions_snapshot).isEqualTo(frozen);
        request.kitchen_tasks.get(0).special_instructions_snapshot = "炸二 | 走黄瓜";
        assertThat(new GrabReceiptRenderer().render(request)).contains("炸二×1", "走黄瓜", "保留中辣备注").doesNotContain("中炸");
    }

    private PrintingDisplayRuleContext rules() {
        ObjectNode content = (ObjectNode) PrintingDisplayRuleContext.defaultContext().content().deepCopy();
        content.withArray("conditional_overrides").addObject().put("omit", true).putObject("condition")
            .put("item_sku", "zha_jiang_noodle").put("dictionary", "SIZE").put("semantic_code", "REGULAR");
        return new PrintingDisplayRuleContext(10L, 7, "fixture", content);
    }

    private PrintRenderRequest request(PrintingDisplayRuleContext rules) {
        var order = new Order(); order.id = 1L; order.store_id = 2L; order.order_type = "dine_in";
        order.table_no = "1"; order.submitted_at = LocalDateTime.of(2026, 11, 28, 20, 0);
        order.subtotal_amount = new BigDecimal("15.00"); order.total_amount = new BigDecimal("17.25");
        var item = new OrderItem(); item.id = 10L; item.order_id = 1L; item.item_sku_snapshot = "zha_jiang_noodle";
        item.item_name_snapshot_zh = "炸酱面"; item.category_code_snapshot = "SOUP_NOODLE";
        item.quantity = 1; item.unit_price = new BigDecimal("15.00"); item.line_amount = new BigDecimal("15.00");
        item.status = "submitted"; item.notes = "保留中辣备注";
        var task = new KitchenTask(); task.id = 20L; task.order_id = 1L; task.order_item_id = 10L;
        task.store_id = 2L; task.station_code = "NOODLE"; task.item_name_snapshot_zh = "炸";
        task.special_instructions_snapshot = "中炸二 | 走黄瓜"; task.status = "pending"; task.quantity = 1;
        var size = option("size", "SIZE", "size_regular", "中碗");
        var noodle = option("noodle_type", "NOODLE_TYPE", "noodle_erxi", "二细");
        var remove = option("remove", "REMOVE", "remove_cucumber", "走黄瓜");
        var request = new PrintRenderRequest(); request.module_code = PrintModuleCode.GRAB;
        request.order = order; request.order_items = List.of(item); request.order_item_options = List.of(size, noodle, remove);
        request.kitchen_tasks = List.of(task); request.printing_rules = rules; request.happened_at = order.submitted_at;
        return request;
    }

    private OrderItemOption option(String type, String group, String code, String name) {
        var option = new OrderItemOption(); option.order_item_id = 10L; option.option_type_snapshot = type;
        option.option_group_snapshot = group; option.option_code_snapshot = code; option.option_name_snapshot_zh = name;
        option.price_delta = BigDecimal.ZERO; option.quantity = 1;
        return option;
    }
}
