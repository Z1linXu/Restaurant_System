package com.restaurant.system.allo.combo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.restaurant.system.common.auth.AuthorizationService;
import com.restaurant.system.common.auth.Capability;
import com.restaurant.system.common.auth.ForbiddenException;
import com.restaurant.system.common.exception.BusinessException;
import com.restaurant.system.menu.entity.MenuCategory;
import com.restaurant.system.menu.entity.MenuItem;
import com.restaurant.system.menu.repository.MenuCategoryRepository;
import com.restaurant.system.menu.repository.MenuItemRepository;
import com.restaurant.system.order.dto.CreateOrderItemRequest;
import com.restaurant.system.order.entity.Order;
import com.restaurant.system.order.exception.OrderSubmissionException;
import com.restaurant.system.printing.AlloProductionPrintingPolicy;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class FixedComboServiceTest {
    private static final Long STORE_ID = 1L;
    private static final Long COMBO_ID = 3L;
    private static final Long REVISION = 7L;
    private static final String MAINS = "MAIN_COURSES";
    private static final String DRINKS = "DRINKS";

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final AlloProductionPrintingPolicy policy = mock(AlloProductionPrintingPolicy.class);
    private final MenuCategoryRepository categories = mock(MenuCategoryRepository.class);
    private final MenuItemRepository items = mock(MenuItemRepository.class);
    private final FixedComboService service = new FixedComboService(jdbc, new ObjectMapper(), policy, categories, items);

    private final Order order = new Order();
    private final MenuItem c6 = menuItem(23L, 3L, STORE_ID);
    private final MenuItem coke = menuItem(88L, 4L, STORE_ID);
    private final FixedComboService.Config config = new FixedComboService.Config(COMBO_ID, "06 Combo Famille",
        "06 家庭套餐", "06 Combo Famille", new BigDecimal("69.99"), true, 6, REVISION, List.of(
            new FixedComboService.Group(MAINS, 2, List.of(2L, 3L), List.of()),
            new FixedComboService.Group(DRINKS, 1, List.of(), List.of(coke.id))
        ));

    @BeforeEach
    void fixture() {
        order.store_id = STORE_ID;
        order.order_type = "pickup";
        when(policy.allowsPadDirect(STORE_ID)).thenReturn(true);
        when(jdbc.query(anyString(), ArgumentMatchers.<RowMapper<FixedComboService.Config>>any(),
            eq(STORE_ID), eq(COMBO_ID))).thenReturn(List.of(config));
        when(categories.findAllByStoreIdOrderByIdAsc(STORE_ID)).thenReturn(List.of(
            category(2L, "NOODLE"), category(3L, "RICE"), category(4L, "DRINK"), category(6L, "CATEGORY_ADD_ON")
        ));
        when(items.findAllById(any())).thenReturn(List.of(c6, coke));
    }

    @Test
    void repeatedSelectionsUseEachPortionAndBothAllowedCategoryAndItemIdentity() {
        var firstC6 = selection(MAINS, c6.id);
        var secondC6 = selection(MAINS, c6.id);
        firstC6.notes = "Chicken and pork";
        secondC6.notes = "Beef and shrimp";
        var resolved = service.resolve(order, COMBO_ID, REVISION, List.of(firstC6, secondC6, selection(DRINKS, coke.id)));
        assertThat(resolved.price()).isEqualByComparingTo("69.99");
        assertThat(firstC6.notes).isNotEqualTo(secondC6.notes);
    }

    @Test
    void correctTotalDoesNotAllowSwappingTheGroupOrChoosingAnUnconfiguredItem() {
        assertInvalid(List.of(selection(MAINS, c6.id), selection(DRINKS, coke.id), selection(DRINKS, coke.id)));
        var unconfiguredDrink = menuItem(89L, 4L, STORE_ID);
        when(items.findAllById(any())).thenReturn(List.of(c6, unconfiguredDrink));
        assertInvalid(List.of(selection(MAINS, c6.id), selection(MAINS, c6.id), selection(DRINKS, unconfiguredDrink.id)));
    }

    @Test
    void abandonedOrForeignItemsAndAddonsAreRejected() {
        var components = List.of(selection(MAINS, c6.id), selection(MAINS, c6.id), selection(DRINKS, coke.id));
        c6.is_sold_out = true;
        assertInvalid(components);
        c6.is_sold_out = false;
        c6.store_id = 2L;
        assertInvalid(components);
        c6.store_id = STORE_ID;
        c6.is_active = false;
        assertInvalid(components);
        c6.is_active = true;
        c6.refill_category_code = "RICE";
        assertInvalid(components);
    }

    @Test
    void staleConfigAndExternalOrderCannotResolveACombo() {
        var components = List.of(selection(MAINS, c6.id), selection(MAINS, c6.id), selection(DRINKS, coke.id));
        assertThatThrownBy(() -> service.resolve(order, COMBO_ID, REVISION - 1, components))
            .isInstanceOfSatisfying(OrderSubmissionException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo("FIXED_COMBO_CHANGED"));
        order.external_source = "UBER_EATS";
        assertThatThrownBy(() -> service.resolve(order, COMBO_ID, REVISION, components))
            .isInstanceOf(BusinessException.class);
    }

    @Test
    void managementCannotReferenceASeparateStoreOrTheAddOnCategory() {
        assertThatThrownBy(() -> service.create(STORE_ID, changes(List.of(310L), List.of())))
            .isInstanceOf(BusinessException.class).hasMessageContaining("category is unavailable");
        assertThatThrownBy(() -> service.create(STORE_ID, changes(List.of(6L), List.of())))
            .isInstanceOf(BusinessException.class).hasMessageContaining("category is unavailable");
        c6.store_id = 2L;
        assertThatThrownBy(() -> service.create(STORE_ID, changes(List.of(), List.of(c6.id))))
            .isInstanceOf(BusinessException.class).hasMessageContaining("item is unavailable");
        verifyNoInteractions(jdbc);
    }

    @Test
    void managementRequiresOwnerOrManagerEvenWhereFrontdeskCanEditTheMainMenu() {
        var authorization = mock(AuthorizationService.class);
        var combos = mock(FixedComboService.class);
        var controller = new FixedComboController(authorization, combos);
        when(authorization.requireManagerOrOwnerForStore(STORE_ID, Capability.ADMIN_MENU_MANAGE))
            .thenThrow(new ForbiddenException("manager or owner required"));
        assertThatThrownBy(() -> controller.create(STORE_ID, changes(List.of(3L), List.of())))
            .isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> controller.list(STORE_ID, true)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(combos);
        controller.list(STORE_ID, false);
        verify(authorization).requireForStore(STORE_ID, Capability.ORDER_CREATE);
        verify(combos).list(STORE_ID, false);
    }

    private void assertInvalid(List<CreateOrderItemRequest> selections) {
        assertThatThrownBy(() -> service.resolve(order, COMBO_ID, REVISION, selections))
            .isInstanceOfSatisfying(OrderSubmissionException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo("FIXED_COMBO_SELECTION_INVALID"));
    }

    private static FixedComboService.Changes changes(List<Long> categoryIds, List<Long> itemIds) {
        return new FixedComboService.Changes("05 Combo Duo", null, null, new BigDecimal("34.99"), true, 5, null,
            List.of(new FixedComboService.Group(MAINS, 2, categoryIds, itemIds)));
    }

    private static MenuCategory category(Long id, String code) {
        var category = new MenuCategory();
        category.id = id;
        category.code = code;
        category.store_id = STORE_ID;
        category.is_active = true;
        return category;
    }

    private static MenuItem menuItem(Long id, Long categoryId, Long storeId) {
        var item = new MenuItem();
        item.id = id;
        item.category_id = categoryId;
        item.store_id = storeId;
        item.is_active = true;
        item.is_sold_out = false;
        return item;
    }

    private static CreateOrderItemRequest selection(String group, Long itemId) {
        var request = new CreateOrderItemRequest();
        request.group_code = group;
        request.menu_item_id = itemId;
        request.quantity = 1;
        return request;
    }
}
