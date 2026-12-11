package com.restaurant.system.order.service.impl;


import com.restaurant.system.menu.addon.StoreAddonOptionResolver;
import com.restaurant.system.menu.remove.RemoveSelectionValidator;

import com.restaurant.system.common.exception.BusinessException;
import com.restaurant.system.common.pricing.TaxCalculator;
import com.restaurant.system.printing.semantic.KitchenSpicinessDisplayResolver;
import com.restaurant.system.common.realtime.RealtimeEventPublisher;
import com.restaurant.system.common.realtime.RealtimeTopics;
import com.restaurant.system.common.realtime.RealtimeUpdateMessage;
import com.restaurant.system.inventory.entity.InventoryItem;
import com.restaurant.system.inventory.entity.InventoryTransaction;
import com.restaurant.system.inventory.repository.InventoryItemRepository;
import com.restaurant.system.inventory.repository.InventoryTransactionRepository;
import com.restaurant.system.kitchen.entity.KitchenTask;
import com.restaurant.system.kitchen.enums.KitchenTaskStatus;
import com.restaurant.system.kitchen.repository.KitchenTaskRepository;
import com.restaurant.system.menu.entity.MenuCategory;
import com.restaurant.system.menu.entity.MenuItem;
import com.restaurant.system.menu.entity.MenuItemBom;
import com.restaurant.system.menu.entity.MenuItemOption;
import com.restaurant.system.menu.entity.MenuItemOptionBom;
import com.restaurant.system.menu.repository.MenuCategoryRepository;
import com.restaurant.system.menu.repository.MenuItemBomRepository;
import com.restaurant.system.menu.repository.MenuItemOptionBomRepository;
import com.restaurant.system.menu.repository.MenuItemOptionRepository;
import com.restaurant.system.menu.repository.MenuItemRepository;
import com.restaurant.system.menu.service.StoreComboConfigurationService;
import com.restaurant.system.order.dto.CreateOrderItemOptionRequest;
import com.restaurant.system.allo.AlloPromotions;
import com.restaurant.system.allo.combo.FixedComboService;
import com.restaurant.system.allo.combo.FixedComboSnapshot;
import com.restaurant.system.order.dto.CreateOrderItemRequest;
import com.restaurant.system.order.dto.CreateOrderRequest;
import com.restaurant.system.order.dto.CreateOrderUpdateRequest;
import com.restaurant.system.order.dto.FrontdeskOrderBoardResponse;
import com.restaurant.system.order.dto.OrderItemOptionResponse;
import com.restaurant.system.order.dto.OrderItemResponse;
import com.restaurant.system.order.dto.OrderResponse;
import com.restaurant.system.order.dto.OrderUpdateResponse;
import com.restaurant.system.order.entity.FrontdeskBeverageItem;
import com.restaurant.system.order.dto.UpdateDraftOrderHeaderRequest;
import com.restaurant.system.order.dto.UpdateDraftOrderItemQuantityRequest;
import com.restaurant.system.order.dto.UpdateDraftOrderItemRequest;
import com.restaurant.system.order.repository.FrontdeskBeverageItemRepository;
import com.restaurant.system.order.entity.Order;
import com.restaurant.system.order.entity.OrderItem;
import com.restaurant.system.order.entity.OrderItemOption;
import com.restaurant.system.order.entity.OrderUpdateBatch;
import com.restaurant.system.order.exception.OrderSubmissionException;
import com.restaurant.system.order.repository.OrderItemOptionRepository;
import com.restaurant.system.order.repository.OrderItemRepository;
import com.restaurant.system.order.repository.OrderRepository;
import com.restaurant.system.order.repository.OrderUpdateBatchRepository;
import com.restaurant.system.order.service.OrderService;
import com.restaurant.system.production.entity.ProductionTask;
import com.restaurant.system.production.repository.ProductionTaskRepository;
import com.restaurant.system.printing.PrintModuleCode;
import com.restaurant.system.printing.rules.PrintingDisplayRuleContext;
import com.restaurant.system.printing.rules.PrintingDisplayRuleService;
import com.restaurant.system.printing.semantic.ComboComponentSemanticResolver;
import com.restaurant.system.printing.semantic.ComboComponentSemanticResolver.StandaloneSide;
import com.restaurant.system.printing.semantic.KitchenModifierTokenResolver;
import com.restaurant.system.printing.service.PrintDispatcherService;
import com.restaurant.system.station.entity.Station;
import com.restaurant.system.station.repository.StationRepository;
import com.restaurant.system.station.service.DiningTableDisplayService;
import com.restaurant.system.user.entity.Store;
import com.restaurant.system.user.repository.StoreRepository;
import jakarta.transaction.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.data.domain.PageRequest;

@Service
public class OrderServiceImpl implements OrderService {

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.restaurant.system.order.service.OrderSubmissionHashService orderNoteHashes;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.restaurant.system.delivery.ReceiptContextService orderNoteReceipts;

    private com.restaurant.system.menu.template.TemplateMenuService templateMenus;
    private com.restaurant.system.printing.routing.TemplateRoutingService templateRouting;
    @org.springframework.beans.factory.annotation.Autowired
    public void setTemplateMenus(com.restaurant.system.menu.template.TemplateMenuService value) {this.templateMenus=value;}
    @org.springframework.beans.factory.annotation.Autowired
    public void setTemplateRouting(com.restaurant.system.printing.routing.TemplateRoutingService value) {this.templateRouting=value;}

    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private com.restaurant.system.allo.AlloSalesService alloSales;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private FixedComboService fixedCombos;
    private static final String ORDER_STATUS_DRAFT = "draft";
    private static final String ORDER_STATUS_SUBMITTED = "submitted";
    private static final String ORDER_STATUS_PREPARING = "preparing";
    private static final String ORDER_STATUS_READY = "ready";
    private static final String ORDER_STATUS_COMPLETED = "completed";
    private static final String ORDER_STATUS_CANCELLED = "cancelled";
    private static final String ORDER_STATUS_PICKED_UP = "picked_up";
    private static final String ORDER_ITEM_STATUS_CANCELLED = "cancelled";
    private static final String INVENTORY_TXN_TYPE_CONSUME = "consume";
    private static final String INVENTORY_SOURCE_TYPE_ORDER = "order";
    private static final String COMBO_ROLE_MAIN = "main";
    private static final String COMBO_ROLE_SIDE = "combo_side";
    private static final String COMBO_ROLE_EGG = "combo_egg";
    private static final String COMBO_ROLE_STANDALONE = "standalone";
    private static final String CATEGORY_CODE_DRINK = "DRINK";
    private static final String CATEGORY_CODE_ALCOHOL = "ALCOHOL";
    private static final String CATEGORY_CODE_MILK_TEA = "MILK_TEA";
    private static final String CATEGORY_CODE_SIDE = "SIDE";
    private static final String OPTION_TYPE_NOODLE_TYPE = "noodle_type";
    private static final String OPTION_TYPE_SIZE = "size";
    private static final String OPTION_TYPE_ADDON = "addon";
    private static final String OPTION_TYPE_REMOVE = "remove";
    private static final String OPTION_TYPE_SOUP_BASE = "soup_base";
    private static final String OPTION_TYPE_SPICY_LEVEL = "spicy_level";
    private static final String BEVERAGE_STATUS_PENDING = "pending";
    private static final String BEVERAGE_STATUS_PREPARING = "preparing";
    private static final String BEVERAGE_STATUS_READY = "ready";
    private static final String BEVERAGE_STATUS_SERVED = "served";
    private static final String BEVERAGE_STATUS_CANCELLED = "cancelled";
    private static final String PRODUCTION_STATION_FRONTDESK_BEVERAGE = "FRONTDESK_BEVERAGE";
    private static final String PRODUCTION_SOURCE_KITCHEN_TASK = "kitchen_task";
    private static final String PRODUCTION_SOURCE_FRONTDESK_BEVERAGE = "frontdesk_beverage_item";
    private static final int DEFAULT_FRONTDESK_HISTORY_LIMIT = 20;
    private static final Set<String> ALLOWED_COMBO_ROLES = Set.of(
        COMBO_ROLE_MAIN,
        COMBO_ROLE_SIDE,
        COMBO_ROLE_EGG,
        COMBO_ROLE_STANDALONE
    );
    private static final Set<String> KITCHEN_RELEVANT_OPTION_TYPES = Set.of(
        OPTION_TYPE_NOODLE_TYPE,
        OPTION_TYPE_SIZE,
        OPTION_TYPE_ADDON,
        OPTION_TYPE_REMOVE,
        OPTION_TYPE_SOUP_BASE,
        OPTION_TYPE_SPICY_LEVEL
    );
    private static final Set<String> ACTIVE_ORDER_STATUSES = Set.of(
        ORDER_STATUS_SUBMITTED,
        ORDER_STATUS_PREPARING,
        ORDER_STATUS_READY
    );
    private static final Set<String> MODIFIABLE_AFTER_SUBMIT_ORDER_STATUSES = Set.of(
        ORDER_STATUS_SUBMITTED,
        ORDER_STATUS_PREPARING,
        ORDER_STATUS_READY
    );
    private static final Set<String> DEFAULT_HISTORY_ORDER_STATUSES = Set.of(
        ORDER_STATUS_COMPLETED,
        ORDER_STATUS_CANCELLED
    );
    private static final Set<String> EDITABLE_TABLE_ORDER_STATUSES = Set.of(
        ORDER_STATUS_DRAFT,
        ORDER_STATUS_SUBMITTED,
        ORDER_STATUS_PREPARING,
        ORDER_STATUS_READY
    );

    private final StoreAddonOptionResolver addonResolver;
    private RemoveSelectionValidator removeSelectionValidator;
    private final DiningTableDisplayService diningTableDisplayService;

    @org.springframework.beans.factory.annotation.Autowired
    public void setRemoveSelectionValidator(RemoveSelectionValidator validator) {
        this.removeSelectionValidator = validator;
    }
    private final jakarta.persistence.EntityManager entityManager;
    private final OrderRepository orderRepository;
    private final OrderUpdateBatchRepository orderUpdateBatchRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderItemOptionRepository orderItemOptionRepository;
    private final FrontdeskBeverageItemRepository frontdeskBeverageItemRepository;
    private final MenuItemRepository menuItemRepository;
    private final MenuItemOptionRepository menuItemOptionRepository;
    private final MenuCategoryRepository menuCategoryRepository;
    private final MenuItemBomRepository menuItemBomRepository;
    private final MenuItemOptionBomRepository menuItemOptionBomRepository;
    private final KitchenTaskRepository kitchenTaskRepository;
    private final ProductionTaskRepository productionTaskRepository;
    private final InventoryItemRepository inventoryItemRepository;
    private final InventoryTransactionRepository inventoryTransactionRepository;
    private final StationRepository stationRepository;
    private final StoreRepository storeRepository;
    private final RealtimeEventPublisher realtimeEventPublisher;
    private final PrintDispatcherService printDispatcherService;
    private final StoreComboConfigurationService storeComboConfigurationService;
    private final PrintingDisplayRuleService printingDisplayRuleService;

    public OrderServiceImpl(
        StoreAddonOptionResolver addonResolver,
        OrderRepository orderRepository,
        OrderUpdateBatchRepository orderUpdateBatchRepository,
        OrderItemRepository orderItemRepository,
        OrderItemOptionRepository orderItemOptionRepository,
        FrontdeskBeverageItemRepository frontdeskBeverageItemRepository,
        MenuItemRepository menuItemRepository,
        MenuItemOptionRepository menuItemOptionRepository,
        MenuCategoryRepository menuCategoryRepository,
        MenuItemBomRepository menuItemBomRepository,
        MenuItemOptionBomRepository menuItemOptionBomRepository,
        KitchenTaskRepository kitchenTaskRepository,
        ProductionTaskRepository productionTaskRepository,
        InventoryItemRepository inventoryItemRepository,
        InventoryTransactionRepository inventoryTransactionRepository,
        StationRepository stationRepository,
        StoreRepository storeRepository,
        RealtimeEventPublisher realtimeEventPublisher,
        PrintDispatcherService printDispatcherService,
        StoreComboConfigurationService storeComboConfigurationService,
        PrintingDisplayRuleService printingDisplayRuleService,
        jakarta.persistence.EntityManager entityManager,
        DiningTableDisplayService diningTableDisplayService
    ) {
        this.entityManager = entityManager;
        this.diningTableDisplayService = diningTableDisplayService;
        this.addonResolver = addonResolver;
        this.orderRepository = orderRepository;
        this.orderUpdateBatchRepository = orderUpdateBatchRepository;
        this.orderItemRepository = orderItemRepository;
        this.orderItemOptionRepository = orderItemOptionRepository;
        this.frontdeskBeverageItemRepository = frontdeskBeverageItemRepository;
        this.menuItemRepository = menuItemRepository;
        this.menuItemOptionRepository = menuItemOptionRepository;
        this.menuCategoryRepository = menuCategoryRepository;
        this.menuItemBomRepository = menuItemBomRepository;
        this.menuItemOptionBomRepository = menuItemOptionBomRepository;
        this.kitchenTaskRepository = kitchenTaskRepository;
        this.productionTaskRepository = productionTaskRepository;
        this.inventoryItemRepository = inventoryItemRepository;
        this.inventoryTransactionRepository = inventoryTransactionRepository;
        this.stationRepository = stationRepository;
        this.storeRepository = storeRepository;
        this.realtimeEventPublisher = realtimeEventPublisher;
        this.printDispatcherService = printDispatcherService;
        this.storeComboConfigurationService = storeComboConfigurationService;
        this.printingDisplayRuleService = printingDisplayRuleService;
    }

    @Override
    @Transactional
    public OrderResponse createOrder(CreateOrderRequest request) {
        rejectExternalOrderNote(request);
        return createOrder(request, null, null, null);
    }

    private void rejectExternalOrderNote(CreateOrderRequest request) {
        if (request.external_order_note_snapshot != null) {
            throw new BusinessException("External order note requires trusted integration creation");
        }
    }

    @Override
    @Transactional
    public OrderResponse createKitchenMirror(CreateOrderRequest request, String externalOrderId, String displayId, String customerName) {
        if (externalOrderId == null || externalOrderId.isBlank() || !"delivery".equals(request.order_type)
                || request.table_no != null || request.pickup_no != null)
            throw new BusinessException("Invalid kitchen mirror identity");
        var draft = createOrder(request, externalOrderId, displayId, customerName);
        return submitOrder(draft.id);
    }

    private OrderResponse createOrder(CreateOrderRequest request, String externalOrderId, String displayId, String customerName) {
        LocalDateTime now = LocalDateTime.now();
        lockTableContexts(request.store_id, request.order_type, request.table_no);
        Order existingEditableOrder = findExistingEditableOrder(request.store_id, request.table_no, request.pickup_no);
        if (existingEditableOrder != null) {
            return loadOrderResponse(existingEditableOrder.id);
        }

        Order order = new Order();
        order.store_id = request.store_id;
        applyOrderNotes(order, request.order_notes);
        order.created_by = request.created_by;
        if (externalOrderId != null) {
            order.external_source = "UBER_EATS";
            order.external_order_id = externalOrderId;
            order.external_display_id = displayId;
            order.external_customer_display_name = customerName;
            order.external_order_note_snapshot = request.external_order_note_snapshot;
            order.financial_mode = "EXTERNAL_PLATFORM";
        }
        order.order_type = request.order_type;
        order.table_no = request.table_no;
        order.pickup_no = request.pickup_no;
        order.order_no = generateOrderNo();
        order.status = ORDER_STATUS_DRAFT;
        order.subtotal_amount = BigDecimal.ZERO;
        order.discount_amount = BigDecimal.ZERO;
        order.total_amount = BigDecimal.ZERO;
        order.is_modified_after_submit = false;
        order.current_revision = 1;
        order.created_at = now;
        order.updated_at = now;
        Order savedOrder = orderRepository.save(order);

        for (CreateOrderItemRequest itemRequest : normalizeItemRequests(request.items)) {
            addDraftOrderLines(savedOrder, itemRequest, now);
        }

        if (savedOrder.kitchenMirror()) {
            // Kitchen prices are deliberately non-financial. Uber charges live in the integration snapshot.
            var items = orderItemRepository.findAllByOrderId(savedOrder.id);
            for (var item : items) { item.unit_price = BigDecimal.ZERO; item.line_amount = BigDecimal.ZERO; }
            for (var option : loadOptionsForOrderItems(items)) option.price_delta = BigDecimal.ZERO;
        }
        recalculateOrderAmounts(savedOrder, now);
        publishOrderEvent("order.created", savedOrder, null, null, null);
        return loadOrderResponse(savedOrder.id);
    }

    @Override
    public OrderResponse findOpenDraftOrder(Long storeId, String tableNo, String pickupNo) {
        Order order = null;
        if (tableNo != null && !tableNo.isBlank()) {
            order = orderRepository.findLatestDraftByStoreIdAndTableNo(storeId, tableNo);
        } else if (pickupNo != null && !pickupNo.isBlank()) {
            order = orderRepository.findLatestDraftByStoreIdAndPickupNo(storeId, pickupNo);
        }

        return order == null ? null : loadOrderResponse(order.id);
    }

    @Override
    public OrderResponse findOpenEditableOrder(Long storeId, String tableNo, String pickupNo) {
        Order order = findExistingEditableOrder(storeId, tableNo, pickupNo);

        return order == null ? null : loadOrderResponse(order.id);
    }

    @Override
    public OrderResponse getOrderDetail(Long id) {
        return loadOrderResponse(id);
    }

    @Override
    @Transactional
    public OrderResponse updateDraftOrderHeader(Long id, UpdateDraftOrderHeaderRequest request) {
        Order before = requireOrder(id);
        Order order = lockOrderForTableChange(before, before.store_id,
            request.order_type == null ? before.order_type : request.order_type,
            request.table_no == null ? before.table_no : request.table_no);
        requireInStoreOrder(order);
        if (!ORDER_STATUS_DRAFT.equals(order.status)) throw new BusinessException("Only draft orders can be edited");
        if (request.order_type != null) {
            if (request.order_type.isBlank()) {
                throw new BusinessException("order_type cannot be blank");
            }
            order.order_type = request.order_type;
        }
        if (request.table_no != null) {
            order.table_no = request.table_no;
        }
        if (request.pickup_no != null) {
            order.pickup_no = request.pickup_no;
        }
        applyOrderNotes(order, request.order_notes);
        order.updated_at = LocalDateTime.now();
        orderRepository.save(order);
        return loadOrderResponse(order.id);
    }

    @Override
    @Transactional
    public OrderResponse addDraftOrderItem(Long id, CreateOrderItemRequest request) {
        Order order = requireItemEditableOrder(id);
        requireDraftForLegacyItemMutation(order);
        LocalDateTime now = LocalDateTime.now();
        addDraftOrderLines(order, request, now);
        recalculateOrderAmounts(order, now);
        return loadOrderResponse(order.id);
    }

    @Override
    @Transactional
    public OrderResponse updateDraftOrderItemQuantity(Long id, Long itemId, UpdateDraftOrderItemQuantityRequest request) {
        Order order = requireItemEditableOrder(id);
        requireDraftForLegacyItemMutation(order);
        OrderItem orderItem = requireEditableOrderItem(order, itemId);
        LocalDateTime now = LocalDateTime.now();
        requireEditableDraftComponent(orderItem);
        validateBogoQuantity(orderItem.bogo, request.quantity);
        orderItem.quantity = request.quantity;
        orderItem.line_amount = AlloPromotions.lineAmount(orderItem, loadOrderItemOptions(orderItem.id));
        orderItem.updated_at = now;
        if (isSubmittedOrder(order)) {
            markSubmittedModification(order, now);
            markSubmittedModification(orderItem, now);
            synchronizeOperationalRecordForOrderItem(order, orderItem, now);
            recalculateOrderStatusAfterSubmittedModification(order, now);
            publishOrderEvent("order.modified_after_submit", order, orderItem.id, null, null);
        }
        orderItemRepository.save(orderItem);
        recalculateOrderAmounts(order, now);
        return loadOrderResponse(order.id);
    }

    @Override
    @Transactional
    public OrderResponse updateDraftOrderItem(Long id, Long itemId, UpdateDraftOrderItemRequest request) {
        Order order = requireItemEditableOrder(id);
        requireDraftForLegacyItemMutation(order);
        OrderItem orderItem = requireEditableOrderItem(order, itemId);
        LocalDateTime now = LocalDateTime.now();

        requireEditableDraftComponent(orderItem);
        if (request.quantity != null) {
            validateBogoQuantity(orderItem.bogo, request.quantity);
            if (request.quantity < 1) {
                throw new BusinessException("quantity must be at least 1");
            }
            orderItem.quantity = request.quantity;
        }
        orderItem.notes = request.notes;

        String comboRole = request.combo_role == null ? normalizeComboRole(orderItem.combo_role) : normalizeComboRole(request.combo_role);
        Integer comboGroupNo = request.combo_group_no == null ? orderItem.combo_group_no : request.combo_group_no;
        orderItem.combo_role = comboRole;
        orderItem.combo_group_no = normalizeComboGroupNo(comboRole, comboGroupNo);
        orderItem.updated_at = now;
        orderItemRepository.save(orderItem);

        replaceOrderItemOptions(orderItem, order.store_id, normalizeOptionRequests(request.options), now);
        orderItem.line_amount = AlloPromotions.lineAmount(orderItem, loadOrderItemOptions(orderItem.id));
        orderItem.updated_at = now;
        if (isSubmittedOrder(order)) {
            markSubmittedModification(order, now);
            markSubmittedModification(orderItem, now);
            synchronizeOperationalRecordForOrderItem(order, orderItem, now);
            recalculateOrderStatusAfterSubmittedModification(order, now);
            publishOrderEvent("order.modified_after_submit", order, orderItem.id, null, null);
        }
        orderItemRepository.save(orderItem);

        recalculateOrderAmounts(order, now);
        return loadOrderResponse(order.id);
    }

    @Override
    @Transactional
    public OrderResponse removeDraftOrderItem(Long id, Long itemId) {
        Order order = requireItemEditableOrder(id);
        requireDraftForLegacyItemMutation(order);
        OrderItem orderItem = requireEditableOrderItem(order, itemId);
        LocalDateTime now = LocalDateTime.now();
        if (isSubmittedOrder(order)) {
            markSubmittedModification(order, now);
            markSubmittedModification(orderItem, now);
            cancelOperationalRecordsForRemovedOrderItem(order, orderItem, now);
            orderItem.status = ORDER_ITEM_STATUS_CANCELLED;
            orderItem.updated_at = now;
            orderItemRepository.save(orderItem);
            recalculateOrderStatusAfterSubmittedModification(order, now);
            publishOrderEvent("order.modified_after_submit", order, orderItem.id, null, null);
        } else {
            List<OrderItem> removed = orderItem.fixedCombo == null ? List.of(orderItem)
                : orderItemRepository.findAllByOrderId(order.id).stream()
                    .filter(member -> member.fixedCombo != null
                        && member.fixedCombo.group_id().equals(orderItem.fixedCombo.group_id()))
                    .toList();
            for (OrderItem member : removed) {
                orderItemOptionRepository.deleteByOrderItemId(member.id);
                orderItemRepository.delete(member);
            }
        }
        recalculateOrderAmounts(order, now);
        return loadOrderResponse(order.id);
    }

    @Override
    @Transactional
    public OrderResponse submitOrder(Long id) {
        LocalDateTime now = LocalDateTime.now();
        Order before = requireOrder(id);
        Order order = lockOrderForTableChange(before, before.store_id, before.order_type, before.table_no);

        if (!ORDER_STATUS_DRAFT.equals(order.status)) {
            throw new BusinessException("Only draft orders can be submitted");
        }

        List<OrderItem> orderItems = orderItemRepository.findAllByOrderId(order.id);
        if (orderItems.isEmpty()) {
            throw new BusinessException("Draft order must contain at least one item before submission");
        }

        List<OrderItemOption> orderItemOptions = loadOptionsForOrderItems(orderItems);

        if(templateMenus!=null) templateMenus.validateSnapshots(order,orderItems,orderItemOptions);
        validateDraftAddons(order, orderItems, orderItemOptions);
        if (removeSelectionValidator != null) {
            removeSelectionValidator.validateSnapshots(order, orderItems, orderItemOptions);
        }
        if (!order.kitchenMirror()) {
            // Repair pre-upgrade drafts using their own frozen prices, never the live menu.
            Map<Long, List<OrderItemOption>> optionsByItemId = groupOptionsByOrderItemId(orderItemOptions);
            for (OrderItem item : orderItems) {
                if (!isActiveOrderItem(item)) continue;
                item.line_amount = AlloPromotions.lineAmount(item, optionsByItemId.getOrDefault(item.id, List.of()));
                item.updated_at = now;
                orderItemRepository.save(item);
            }
            recalculateOrderAmounts(order, now);
        }

        order.status = ORDER_STATUS_SUBMITTED;
        order.submitted_at = now;
        order.updated_at = now;
        orderRepository.save(order);

        List<KitchenTask> kitchenTasks = createKitchenTasks(order, orderItems, orderItemOptions, now);
        List<FrontdeskBeverageItem> beverageItems = createFrontdeskBeverageItems(order, orderItems, orderItemOptions, now);
        createProductionTasks(order, kitchenTasks, beverageItems, now);
        deductInventory(order, orderItems, orderItemOptions, now);

        order.status = kitchenTasks.isEmpty() ? ORDER_STATUS_READY : ORDER_STATUS_PREPARING;
        if (kitchenTasks.isEmpty()) {
            order.ready_at = now;
        }
        if (alloSales != null && alloSales.enabled(order.store_id) && !order.kitchenMirror() && order.external_source == null) {
            alloSales.trackCheckout(order.id);
            if (Set.of("pickup", "takeout").contains(order.order_type)) {
                order.status = ORDER_STATUS_COMPLETED;
                order.completed_at = now;
            }
        }
        order.updated_at = now;
        orderRepository.save(order);

        publishOrderEvent("order.submitted", order, null, null, null);
        if (ORDER_STATUS_READY.equals(order.status)) {
            publishOrderEvent("order.ready", order, null, null, null);
        }
        boolean configuredKitchen = !order.kitchenMirror() && templateRouting != null && templateRouting.enabled(order.store_id);
        if (configuredKitchen) templateRouting.enqueue(order,null,orderItems,orderItemOptions);
        else printDispatcherService.dispatchAfterCommit(PrintModuleCode.GRAB,order.store_id,order.id);
        if (!order.kitchenMirror()) printDispatcherService.dispatchAfterCommit(PrintModuleCode.FRONTDESK_RECEIPT,order.store_id,order.id);
        boolean alloKitchen = alloSales != null && alloSales.enabled(order.store_id);
        if (!configuredKitchen && (alloKitchen || printDispatcherService.hasPrintableContent(PrintModuleCode.HOT_KITCHEN, order.store_id, order.id)))
            printDispatcherService.dispatchAfterCommit(PrintModuleCode.HOT_KITCHEN,order.store_id,order.id);
        return loadOrderResponse(order.id);
    }

    @Override
    @Transactional
    public OrderResponse createOrReplaceDraftAndSubmit(CreateOrderRequest request, Long serverOrderId) {
        rejectExternalOrderNote(request);
        OrderResponse draft;
        if (serverOrderId == null) {
            lockTableContexts(request.store_id, request.order_type, request.table_no);
            Order existingOrder = findExistingEditableOrder(request.store_id, request.table_no, request.pickup_no);
            if (existingOrder != null) {
                throw new OrderSubmissionException(
                    "ORDER_CONTEXT_CONFLICT",
                    HttpStatus.CONFLICT,
                    "This table or pickup context already has active order " + existingOrder.id
                );
            }
            draft = createOrder(request);
        } else {
            Order before = orderRepository.findExistingById(serverOrderId);
            if (before == null) {
                throw new BusinessException("Server draft order not found: " + serverOrderId);
            }
            Order existingDraft = lockOrderForTableChange(before, request.store_id, request.order_type, request.table_no);
            if (!request.store_id.equals(existingDraft.store_id)) {
                throw new BusinessException("STORE_MISMATCH: Server draft belongs to another store");
            }
            if (!ORDER_STATUS_DRAFT.equals(existingDraft.status)) {
                throw new OrderSubmissionException(
                    "SERVER_ORDER_UPDATE_REQUIRED",
                    HttpStatus.CONFLICT,
                    "Existing server order is no longer a draft; refresh before continuing"
                );
            }

            List<OrderItem> existingItems = orderItemRepository.findAllByOrderId(existingDraft.id);
            for (OrderItem existingItem : existingItems) {
                orderItemOptionRepository.deleteByOrderItemId(existingItem.id);
            }
            orderItemRepository.deleteAll(existingItems);

            LocalDateTime now = LocalDateTime.now();
            existingDraft.order_type = request.order_type;
            existingDraft.table_no = request.table_no;
            existingDraft.pickup_no = request.pickup_no;
            applyOrderNotes(existingDraft, request.order_notes);
            if (request.created_by != null) {
                existingDraft.created_by = request.created_by;
            }
            existingDraft.updated_at = now;
            orderRepository.save(existingDraft);
            for (CreateOrderItemRequest itemRequest : normalizeItemRequests(request.items)) {
                addDraftOrderLines(existingDraft, itemRequest, now);
            }
            recalculateOrderAmounts(existingDraft, now);
            draft = loadOrderResponse(existingDraft.id);
        }
        return submitOrder(draft.id);
    }

    @Override
    @Transactional
    public OrderUpdateResponse createOrderUpdate(Long id, CreateOrderUpdateRequest request, Long userId) {
        Order order = orderRepository.findByIdForUpdate(id);
        if (order == null) {
            throw new BusinessException("Order not found: " + id);
        }
        if (alloSales != null && alloSales.enabled(order.store_id)) entityManager.refresh(order,jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        requireInStoreOrder(order);
        String idempotencyKey = request.idempotency_key == null ? "" : request.idempotency_key.trim();
        if (idempotencyKey.isEmpty()) {
            throw new BusinessException("idempotency_key is required");
        }
        OrderUpdateBatch existingBatch = orderUpdateBatchRepository
            .findByOrderIdAndIdempotencyKey(order.id, idempotencyKey)
            .orElse(null);
        boolean hashUpdate = request.order_notes != null || normalizeItemRequests(request.items).stream()
            .anyMatch(item -> item.fixed_combo_id != null || Boolean.TRUE.equals(item.bogo));
        if (existingBatch != null) {
            if (hashUpdate || existingBatch.notes_request_hash != null) {
                if (!hashUpdate || !Objects.equals(existingBatch.notes_request_hash, orderNoteHashes.hashNotesUpdate(request))) {
                    throw new OrderSubmissionException("IDEMPOTENCY_CONFLICT", HttpStatus.CONFLICT,
                        "This update key was already used with different order content");
                }
            }
            return buildOrderUpdateResponse(order.id, existingBatch, true);
        }
        if(alloSales!=null && alloSales.enabled(order.store_id) && !Integer.valueOf(2).equals(request.financial_version)
            && alloSales.hasFinancialAdjustment(order))
            throw new OrderSubmissionException("ALLO_FINANCIAL_CLIENT_UPDATE_REQUIRED",HttpStatus.CONFLICT,"订单金额已调整，请更新 Allô App 后继续加菜；订单页仍可查看准确金额。");
        if (!MODIFIABLE_AFTER_SUBMIT_ORDER_STATUSES.contains(order.status)) {
            throw new BusinessException("Only submitted, preparing, or ready orders can receive an update batch");
        }
        int currentRevision = order.current_revision == null ? 1 : order.current_revision;
        String previousNotes = order.order_notes;
        if (request.order_notes != null) {
            if (!Objects.equals(request.expected_revision, currentRevision)) {
                throw new OrderSubmissionException("ORDER_REVISION_STALE", HttpStatus.CONFLICT,
                    "Order changed; review the current order before updating its notes");
            }
            applyOrderNotes(order, request.order_notes);
        }
        boolean notesChanged = !Objects.equals(previousNotes, order.order_notes);
        boolean notesOnly = request.items == null || request.items.isEmpty();
        if (notesOnly && !notesChanged) {
            throw new BusinessException("At least one new item is required for Update Order");
        }

        LocalDateTime now = LocalDateTime.now();
        int nextRevision = currentRevision + 1;

        OrderUpdateBatch batch = new OrderUpdateBatch();
        batch.order_id = order.id;
        batch.revision = nextRevision;
        batch.idempotency_key = idempotencyKey;
        batch.order_notes_changed = notesChanged;
        batch.notes_request_hash = hashUpdate ? orderNoteHashes.hashNotesUpdate(request) : null;
        batch.created_by = userId;
        batch.created_at = now;
        batch = orderUpdateBatchRepository.save(batch);

        List<OrderItem> addedItems = new ArrayList<>();
        for (CreateOrderItemRequest itemRequest : request.items == null ? List.<CreateOrderItemRequest>of() : request.items) {
            for (OrderItem addedItem : addDraftOrderLines(order, itemRequest, now)) {
                addedItem.added_revision = nextRevision;
                addedItem.order_update_batch_id = batch.id;
                markSubmittedModification(addedItem, now);
                addedItems.add(orderItemRepository.save(addedItem));
            }
        }

        List<OrderItemOption> addedOptions = notesOnly ? List.of() : loadOptionsForOrderItems(addedItems);
        if (!notesOnly) {
            if (templateMenus != null) templateMenus.validateRefillEligibility(order, orderItemRepository.findAllByOrderId(order.id));
            List<KitchenTask> kitchenTasks = createKitchenTasks(order, addedItems, addedOptions, now);
            List<FrontdeskBeverageItem> beverageItems = createFrontdeskBeverageItems(order, addedItems, addedOptions, now);
            createProductionTasks(order, kitchenTasks, beverageItems, now);
            deductInventory(order, addedItems, addedOptions, now);
        }

        order.current_revision = nextRevision;
        order.modified_after_submit_by = userId;
        markSubmittedModification(order, now);
        if (notesOnly) {
            order.updated_at = now;
            orderRepository.save(order);
        } else {
            recalculateOrderAmounts(order, now);
            recalculateOrderStatusAfterSubmittedModification(order, now);
        }
        publishOrderEvent("order.updated", order, null, null, null);

        boolean configuredKitchen = templateRouting != null && templateRouting.enabled(order.store_id);
        if(configuredKitchen && !notesOnly) templateRouting.enqueue(order,batch.id,addedItems,addedOptions);
        else printDispatcherService.dispatchOrderUpdateAfterCommit(PrintModuleCode.GRAB,order.store_id,order.id,batch.id);
        if (!notesOnly) printDispatcherService.dispatchOrderUpdateAfterCommit(PrintModuleCode.FRONTDESK_RECEIPT,order.store_id,order.id,batch.id);
        boolean alloKitchen = alloSales != null && alloSales.enabled(order.store_id);
        if (!configuredKitchen && (alloKitchen || !notesOnly
                && printDispatcherService.hasPrintableUpdateContent(PrintModuleCode.HOT_KITCHEN, order.store_id, order.id, batch.id)))
            printDispatcherService.dispatchOrderUpdateAfterCommit(PrintModuleCode.HOT_KITCHEN,order.store_id,order.id,batch.id);
        return buildOrderUpdateResponse(order.id, batch, false);
    }

    private void applyOrderNotes(Order order, String requested) {
        if (requested == null) return; // Old clients never clear a note they cannot see.
        Store store = storeRepository.findById(order.store_id)
            .orElseThrow(() -> new BusinessException("Store not found: " + order.store_id));
        if (order.kitchenMirror() || orderNoteReceipts == null || !orderNoteReceipts.enabled(store, PrintModuleCode.GRAB)) {
            throw new BusinessException("ORDER_NOTES_UNAVAILABLE");
        }
        if (requested.length() > 2000 || requested.chars().anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t')) {
            throw new BusinessException("ORDER_NOTES_INVALID");
        }
        order.order_notes = requested.isBlank() ? null : requested.trim();
    }

    @Override
    public List<OrderResponse> getActiveOrders(Long storeId, List<String> statuses, String orderType, String sortBy) {
        Set<String> statusFilter = normalizeStatuses(statuses);
        List<Order> orders = orderRepository.findActiveOperationalOrders(storeId).stream()
            .filter(order -> !order.kitchenMirror())
            .filter(order -> statusFilter.contains(order.status))
            .filter(order -> orderType == null || orderType.isBlank() || orderType.equals(order.order_type))
            .sorted(resolveOrderComparator(sortBy))
            .toList();

        return orders.stream().map(order -> loadOrderResponse(order.id)).toList();
    }

    @Override
    public List<FrontdeskOrderBoardResponse> getFrontdeskOrderBoard(
        Long storeId,
        List<String> statuses,
        String orderType,
        String tableNo,
        String pickupNo,
        String keyword
    ) {
        Set<String> statusFilter = normalizeStatuses(statuses);
        List<Order> orders = orderRepository.findAllByStoreId(storeId).stream()
            .filter(order -> !order.kitchenMirror())
            .filter(order -> statusFilter.contains(order.status))
            .filter(order -> matchesOrderType(order, orderType))
            .filter(order -> matchesExact(order.table_no, tableNo))
            .filter(order -> matchesExact(order.pickup_no, pickupNo))
            .filter(order -> matchesKeyword(order, keyword))
            .sorted(resolveFrontdeskBoardComparator())
            .toList();
        return buildFrontdeskOrderBoardResponses(orders);
    }

    @Override
    public List<FrontdeskOrderBoardResponse> getFrontdeskOrderHistory(
        Long storeId,
        List<String> statuses,
        String orderType,
        String tableNo,
        String pickupNo,
        String keyword,
        Integer limit
    ) {
        Set<String> statusFilter = normalizeHistoryStatuses(statuses);
        int historyLimit = normalizeHistoryLimit(limit);
        List<Order> orders = orderRepository.findAllByStoreId(storeId).stream()
            .filter(order -> !order.kitchenMirror())
            .filter(order -> statusFilter.contains(order.status))
            .filter(order -> matchesOrderType(order, orderType))
            .filter(order -> matchesExact(order.table_no, tableNo))
            .filter(order -> matchesExact(order.pickup_no, pickupNo))
            .filter(order -> matchesKeyword(order, keyword))
            .sorted(resolveFrontdeskHistoryComparator())
            .limit(historyLimit)
            .toList();
        return buildFrontdeskOrderBoardResponses(orders);
    }

    @Override
    public List<FrontdeskOrderBoardResponse> getFrontdeskTodayOrderHistory(Long storeId, Integer limit) {
        int resolvedLimit = limit == null ? 100 : Math.max(1, Math.min(limit, 200));
        LocalDate today = LocalDate.now();
        List<Order> orders = orderRepository.findTodayByStoreId(
            storeId,
            today.atStartOfDay(),
            today.plusDays(1).atStartOfDay(),
            PageRequest.of(0, resolvedLimit)
        );
        return buildFrontdeskOrderBoardResponses(orders.stream().filter(order -> !order.kitchenMirror()).toList());
    }

    @Override
    @Transactional
    public OrderResponse completeOrder(Long id) {
        Order order = requireOrderForUpdate(id);
        requireInStoreOrder(order);

        if (ORDER_STATUS_COMPLETED.equals(order.status)) {
            throw new BusinessException("Order is already completed");
        }
        if (!ORDER_STATUS_READY.equals(order.status)
            && !ORDER_STATUS_PREPARING.equals(order.status)
            && !ORDER_STATUS_SUBMITTED.equals(order.status)) {
            throw new BusinessException("Only submitted, preparing, or ready orders can be completed");
        }

        LocalDateTime now = LocalDateTime.now();
        List<KitchenTask> tasks = kitchenTaskRepository.findAllByOrderId(order.id);
        for (KitchenTask task : tasks) {
            if (KitchenTaskStatus.cancelled.name().equals(task.status) || KitchenTaskStatus.served.name().equals(task.status)) {
                continue;
            }
            if (KitchenTaskStatus.ready_for_pickup.name().equals(task.status)) {
                task.status = KitchenTaskStatus.served.name();
                task.served_at = now;
            } else {
                task.status = KitchenTaskStatus.cancelled.name();
                task.cancelled_at = now;
            }
            kitchenTaskRepository.save(task);
        }

        List<FrontdeskBeverageItem> beverageItems = frontdeskBeverageItemRepository.findAllByOrderId(order.id);
        for (FrontdeskBeverageItem beverageItem : beverageItems) {
            if (BEVERAGE_STATUS_CANCELLED.equals(beverageItem.status) || BEVERAGE_STATUS_SERVED.equals(beverageItem.status)) {
                continue;
            }
            if (BEVERAGE_STATUS_READY.equals(beverageItem.status)) {
                beverageItem.status = BEVERAGE_STATUS_SERVED;
                beverageItem.served_at = now;
            } else {
                beverageItem.status = BEVERAGE_STATUS_CANCELLED;
                beverageItem.cancelled_at = now;
            }
            frontdeskBeverageItemRepository.save(beverageItem);
        }

        order.status = ORDER_STATUS_COMPLETED;
        order.completed_at = now;
        order.updated_at = now;
        orderRepository.save(order);
        publishOrderEvent("order.completed", order, null, null, null);
        return loadOrderResponse(order.id);
    }

    @Override
    @Transactional
    public OrderResponse cancelOrder(Long id) {
        Order order = requireOrderForUpdate(id);
        requireInStoreOrder(order);

        if (ORDER_STATUS_COMPLETED.equals(order.status)) {
            throw new BusinessException("Completed orders cannot be cancelled");
        }
        if (ORDER_STATUS_CANCELLED.equals(order.status)) {
            throw new BusinessException("Order is already cancelled");
        }

        List<KitchenTask> tasks = kitchenTaskRepository.findAllByOrderId(order.id);
        List<FrontdeskBeverageItem> beverageItems = frontdeskBeverageItemRepository.findAllByOrderId(order.id);
        if (!ORDER_STATUS_DRAFT.equals(order.status)) {
            if (!ORDER_STATUS_SUBMITTED.equals(order.status) && !ORDER_STATUS_PREPARING.equals(order.status)) {
                throw new BusinessException("Only draft or not-yet-processed active orders can be cancelled");
            }
            boolean kitchenStarted = tasks.stream().anyMatch(task -> !KitchenTaskStatus.pending.name().equals(task.status));
            if (kitchenStarted) {
                throw new BusinessException("Order cannot be cancelled after kitchen processing has started");
            }
        }

        LocalDateTime now = LocalDateTime.now();
        for (KitchenTask task : tasks) {
            task.status = KitchenTaskStatus.cancelled.name();
            task.cancelled_at = now;
        }
        if (!tasks.isEmpty()) {
            kitchenTaskRepository.saveAll(tasks);
        }
        for (FrontdeskBeverageItem beverageItem : beverageItems) {
            if (BEVERAGE_STATUS_SERVED.equals(beverageItem.status) || BEVERAGE_STATUS_CANCELLED.equals(beverageItem.status)) {
                continue;
            }
            beverageItem.status = BEVERAGE_STATUS_CANCELLED;
            beverageItem.cancelled_at = now;
        }
        if (!beverageItems.isEmpty()) {
            frontdeskBeverageItemRepository.saveAll(beverageItems);
        }

        order.status = ORDER_STATUS_CANCELLED;
        order.updated_at = now;
        orderRepository.save(order);
        publishOrderEvent("order.cancelled", order, null, null, null);
        return loadOrderResponse(order.id);
    }

    private OrderResponse loadOrderResponse(Long orderId) {
        Order order = requireOrder(orderId);
        List<OrderItem> orderItems = orderItemRepository.findAllByOrderId(order.id).stream()
            .filter(this::isActiveOrderItem)
            .toList();
        List<OrderItemOption> orderItemOptions = loadOptionsForOrderItems(orderItems);
        List<KitchenTask> kitchenTasks = kitchenTaskRepository.findAllByOrderId(order.id);
        List<FrontdeskBeverageItem> beverageItems = frontdeskBeverageItemRepository.findAllByOrderId(order.id);
        if (alloSales != null && alloSales.enabled(order.store_id)) {
            var effectiveItems = com.restaurant.system.allo.AlloMoney.effectiveItems(orderItems, orderItemOptions);
            orderItemOptions = com.restaurant.system.allo.AlloMoney.effectiveOptions(orderItems, orderItemOptions);
            orderItems = effectiveItems;
        }
        return toOrderResponse(order, orderItems, orderItemOptions, kitchenTasks, beverageItems);
    }

    private List<FrontdeskOrderBoardResponse> buildFrontdeskOrderBoardResponses(List<Order> orders) {
        if (orders.isEmpty()) {
            return List.of();
        }

        List<Long> orderIds = orders.stream().map(order -> order.id).toList();
        List<OrderItem> orderItems = orderItemRepository.findAllByOrderIds(orderIds).stream()
            .filter(this::isActiveOrderItem)
            .toList();
        Map<Long, List<OrderItem>> orderItemsByOrderId = new HashMap<>();
        for (OrderItem orderItem : orderItems) {
            orderItemsByOrderId.computeIfAbsent(orderItem.order_id, key -> new ArrayList<>()).add(orderItem);
        }

        Map<Long, List<KitchenTask>> kitchenTasksByOrderId = new HashMap<>();
        for (KitchenTask kitchenTask : kitchenTaskRepository.findAllByOrderIds(orderIds)) {
            kitchenTasksByOrderId.computeIfAbsent(kitchenTask.order_id, key -> new ArrayList<>()).add(kitchenTask);
        }

        Map<Long, List<FrontdeskBeverageItem>> beverageItemsByOrderId = new HashMap<>();
        for (FrontdeskBeverageItem beverageItem : frontdeskBeverageItemRepository.findAllByOrderIds(orderIds)) {
            beverageItemsByOrderId.computeIfAbsent(beverageItem.order_id, key -> new ArrayList<>()).add(beverageItem);
        }

        List<FrontdeskOrderBoardResponse> responses = new ArrayList<>();
        for (Order order : orders) {
            List<OrderItem> orderLevelItems = orderItemsByOrderId.getOrDefault(order.id, List.of());
            List<KitchenTask> kitchenTasks = kitchenTasksByOrderId.getOrDefault(order.id, List.of());
            List<FrontdeskBeverageItem> beverageItems = beverageItemsByOrderId.getOrDefault(order.id, List.of());

            if (ORDER_STATUS_DRAFT.equals(order.status) && orderLevelItems.isEmpty()) {
                continue;
            }

            int totalItemCount = orderLevelItems.size();
            int kitchenPendingCount = 0;
            int beveragePendingCount = 0;
            int readyItemCount = 0;

            Set<Long> readyKitchenOrderItemIds = new HashSet<>();
            Set<Long> readyBeverageOrderItemIds = new HashSet<>();
            for (KitchenTask kitchenTask : kitchenTasks) {
                if (isKitchenReadyOrHigher(kitchenTask.status)) {
                    readyKitchenOrderItemIds.add(kitchenTask.order_item_id);
                } else if (!KitchenTaskStatus.cancelled.name().equals(kitchenTask.status)) {
                    kitchenPendingCount++;
                }
            }
            for (FrontdeskBeverageItem beverageItem : beverageItems) {
                if (isBeverageReadyOrHigher(beverageItem.status)) {
                    readyBeverageOrderItemIds.add(beverageItem.order_item_id);
                } else if (isBeveragePending(beverageItem.status)) {
                    beveragePendingCount++;
                }
            }
            for (OrderItem orderItem : orderLevelItems) {
                if (readyKitchenOrderItemIds.contains(orderItem.id) || readyBeverageOrderItemIds.contains(orderItem.id)) {
                    readyItemCount++;
                }
            }

            FrontdeskOrderBoardResponse response = new FrontdeskOrderBoardResponse();
            response.order_id = order.id;
            response.order_no = order.order_no;
            response.order_type = order.order_type;
            response.table_no = order.table_no;
            response.table_display_name = tableDisplayName(order);
            response.pickup_no = order.pickup_no;
            response.order_status = order.status;
            response.is_modified_after_submit = Boolean.TRUE.equals(order.is_modified_after_submit);
            response.modified_after_submit_at = order.modified_after_submit_at;
            response.submitted_at = order.submitted_at;
            response.completed_at = order.completed_at;
            response.updated_at = order.updated_at;
            response.total_item_count = totalItemCount;
            response.ready_item_count = readyItemCount;
            response.beverage_pending_count = beveragePendingCount;
            response.kitchen_pending_count = kitchenPendingCount;
            response.total_amount = defaultIfNull(order.total_amount);
            responses.add(response);
        }
        return responses;
    }

    private void requireInStoreOrder(Order order) {
        if (order.kitchenMirror()) throw new BusinessException("Uber kitchen mirrors cannot use local cashier actions");
    }

    private Order requireDraftOrder(Long id) {
        Order order = requireOrder(id);
        requireInStoreOrder(order);
        if (!ORDER_STATUS_DRAFT.equals(order.status)) {
            throw new BusinessException("Only draft orders can be edited");
        }
        return order;
    }

    private Order requireItemEditableOrder(Long id) {
        Order order = requireOrder(id);
        requireInStoreOrder(order);
        if (ORDER_STATUS_COMPLETED.equals(order.status) || ORDER_STATUS_CANCELLED.equals(order.status)) {
            throw new BusinessException("Completed or cancelled orders cannot be modified");
        }
        if (!ORDER_STATUS_DRAFT.equals(order.status) && !MODIFIABLE_AFTER_SUBMIT_ORDER_STATUSES.contains(order.status)) {
            throw new BusinessException("Order status does not allow item modification: " + order.status);
        }
        return order;
    }

    private void requireDraftForLegacyItemMutation(Order order) {
        if (!ORDER_STATUS_DRAFT.equals(order.status)) {
            throw new BusinessException(
                "Submitted order items are locked. Add new items through POST /api/v1/orders/{orderId}/updates"
            );
        }
    }

    private OrderUpdateResponse buildOrderUpdateResponse(
        Long orderId,
        OrderUpdateBatch batch,
        boolean alreadyProcessed
    ) {
        OrderUpdateResponse response = new OrderUpdateResponse();
        response.order = loadOrderResponse(orderId);
        response.update_batch_id = batch.id;
        response.revision = batch.revision;
        response.already_processed = alreadyProcessed;
        return response;
    }

    private OrderItem requireEditableOrderItem(Order order, Long itemId) {
        OrderItem orderItem = requireOrderItem(itemId);
        if (!order.id.equals(orderItem.order_id)) {
            throw new BusinessException("Order item does not belong to order: " + itemId);
        }
        if (!isActiveOrderItem(orderItem)) {
            throw new BusinessException("Cancelled order item cannot be modified");
        }
        return orderItem;
    }

    private List<OrderItem> addDraftOrderLines(Order order, CreateOrderItemRequest request, LocalDateTime now) {
        if (request.fixed_combo_id == null) {
            if (request.fixed_combo_components != null || request.fixed_combo_revision != null || request.group_code != null) {
                throw new BusinessException("FIXED_COMBO_INVALID");
            }
            return List.of(addDraftOrderItemInternal(order, request, null, null, now));
        }
        if (request.menu_item_id != null || !Integer.valueOf(1).equals(request.quantity)
                || Boolean.TRUE.equals(request.bogo) || request.external_kitchen_snapshot != null
                || request.options != null && !request.options.isEmpty() || request.group_code != null) {
            throw new BusinessException("FIXED_COMBO_INVALID");
        }
        if (fixedCombos == null) throw new BusinessException("ALLO_FIXED_COMBOS_UNAVAILABLE");

        var components = request.fixed_combo_components;
        var config = fixedCombos.resolve(order, request.fixed_combo_id, request.fixed_combo_revision, components);
        String groupId = java.util.UUID.randomUUID().toString();
        List<OrderItem> lines = new ArrayList<>(components.size());
        for (int position = 0; position < components.size(); position++) {
            CreateOrderItemRequest selected = components.get(position);
            // Combo metadata, base allocation and routing always come from server-owned catalog data.
            CreateOrderItemRequest component = new CreateOrderItemRequest();
            component.menu_item_id = selected.menu_item_id;
            component.quantity = 1;
            component.notes = selected.notes;
            component.options = selected.options;
            component.bogo = selected.bogo;
            var snapshot = new FixedComboSnapshot(groupId, config.id(), config.revision(), selected.group_code,
                config.name(), config.name_zh(), config.name_fr(), config.price(), position);
            BigDecimal allocated = AlloPromotions.allocatedComboPrice(config.price(), components.size(), position);
            lines.add(addDraftOrderItemInternal(order, component, snapshot, allocated, now));
        }
        return lines;
    }

    private void requireEditableDraftComponent(OrderItem item) {
        if (item.fixedCombo != null) throw new BusinessException("FIXED_COMBO_REPLACE_AS_GROUP");
    }

    private void validateBogoQuantity(Boolean bogo, Integer quantity) {
        if (Boolean.TRUE.equals(bogo) && (quantity == null || quantity < 1 || quantity > Integer.MAX_VALUE / 2)) {
            throw new BusinessException("ITEM_QUANTITY_INVALID");
        }
    }

    private OrderItem addDraftOrderItemInternal(Order order, CreateOrderItemRequest itemRequest,
            FixedComboSnapshot combo, BigDecimal allocatedComboPrice, LocalDateTime now) {
        boolean raw = itemRequest.external_kitchen_snapshot != null && itemRequest.external_kitchen_snapshot.rawRoot();
        if (itemRequest.external_kitchen_snapshot != null && !order.kitchenMirror())
            throw new BusinessException("External kitchen fallback requires Kitchen Mirror");
        if (raw && (itemRequest.menu_item_id != null || !itemRequest.options.isEmpty()
                || !"RAW_UBER_FALLBACK".equals(itemRequest.category_code_snapshot)))
            throw new BusinessException("Raw kitchen line cannot grant local menu or option identity");
        if(templateMenus!=null && !raw)templateMenus.lockMenuIfEnabled(order.store_id);
        MenuItem menuItem = itemRequest.menu_item_id == null ? null : menuItemRepository.findById(itemRequest.menu_item_id).orElse(null);
        if (templateMenus != null && !raw) templateMenus.validateSelection(order.store_id,itemRequest);
        if (menuItem != null) {
            validateMenuItemBelongsToStore(menuItem, order.store_id);
        } else if (!raw && (itemRequest.station_id_snapshot == null || itemRequest.category_code_snapshot == null
            || itemRequest.unit_price_snapshot == null)) {
            throw new BusinessException("Cached menu item snapshot is incomplete: " + itemRequest.menu_item_id);
        }
        String categoryCode = itemRequest.category_code_snapshot;
        if (categoryCode == null || categoryCode.isBlank()) {
            categoryCode = findMenuCategory(menuItem).code;
        }
        boolean bogo = Boolean.TRUE.equals(itemRequest.bogo);
        if (bogo) {
            if (alloSales == null || !alloSales.enabled(order.store_id) || order.kitchenMirror()
                    || order.external_source != null || menuItem == null
                    || !Set.of("dine_in", "pickup", "takeout").contains(order.order_type == null ? "" : order.order_type)
                    || !Boolean.TRUE.equals(menuItem.is_active) || Boolean.TRUE.equals(menuItem.is_sold_out)
                    || "ADDON".equalsIgnoreCase(menuItem.item_type)
                    || "ADD_ON".equalsIgnoreCase(menuItem.item_type)
                    || "CATEGORY_ADD_ON".equals(findMenuCategory(menuItem).code)
                    || menuItem.refill_category_code != null) {
                throw new BusinessException("ALLO_BOGO_UNAVAILABLE");
            }
            if (itemRequest.unit_price_snapshot != null
                    && itemRequest.unit_price_snapshot.compareTo(menuItem.base_price) != 0) {
                throw new BusinessException("MENU_PRICE_CHANGED: refresh menu and retain draft");
            }
            validateBogoQuantity(true, itemRequest.quantity);
        }

        OrderItem orderItem = new OrderItem();
        orderItem.order_id = order.id;
        orderItem.menu_item_id = itemRequest.menu_item_id;
        orderItem.category_code_snapshot = categoryCode;
        orderItem.station_id_snapshot = itemRequest.station_id_snapshot != null
            ? itemRequest.station_id_snapshot
            : menuItem == null ? null : menuItem.station_id;
        orderItem.externalKitchenSnapshot = itemRequest.external_kitchen_snapshot;
        orderItem.item_sku_snapshot = firstNonBlank(itemRequest.item_sku_snapshot, menuItem == null ? null : menuItem.sku);
        orderItem.item_name_snapshot_zh = firstNonBlank(itemRequest.item_name_snapshot_zh, menuItem == null ? null : menuItem.name_zh);
        orderItem.item_name_snapshot_en = firstNonBlank(itemRequest.item_name_snapshot_en, menuItem == null ? null : menuItem.name_en);
        orderItem.item_name_snapshot_fr = menuItem == null ? null : menuItem.name_fr;
        orderItem.quantity = itemRequest.quantity;
        orderItem.unit_price = combo != null ? allocatedComboPrice : itemRequest.unit_price_snapshot != null
            ? itemRequest.unit_price_snapshot : defaultIfNull(menuItem.base_price);
        orderItem.fixedCombo = combo;
        orderItem.bogo = bogo ? true : null;
        orderItem.combo_role = normalizeComboRole(itemRequest.combo_role);
        orderItem.combo_group_no = normalizeComboGroupNo(orderItem.combo_role, itemRequest.combo_group_no);
        orderItem.status = null;
        orderItem.notes = itemRequest.notes;
        orderItem.is_modified_after_submit = false;
        orderItem.added_revision = order.current_revision == null ? 1 : order.current_revision;
        orderItem.order_update_batch_id = null;
        orderItem.created_at = now;
        orderItem.updated_at = now;

        OrderItem savedOrderItem = orderItemRepository.save(orderItem);
        List<OrderItemOption> savedOptions = raw ? List.of() : createOrderItemOptions(
            savedOrderItem,
            order.store_id,
            itemRequest.menu_item_id,
            normalizeOptionRequests(itemRequest.options),
            now
        );
        savedOrderItem.line_amount = AlloPromotions.lineAmount(savedOrderItem, savedOptions);
        if ((bogo || combo != null) && savedOrderItem.line_amount.signum() < 0) {
            throw new BusinessException("ITEM_AMOUNT_INVALID");
        }
        savedOrderItem.updated_at = now;
        return orderItemRepository.save(savedOrderItem);
    }

    private void replaceOrderItemOptions(
        OrderItem orderItem,
        Long storeId,
        List<CreateOrderItemOptionRequest> optionRequests,
        LocalDateTime now
    ) {
        orderItemOptionRepository.deleteByOrderItemId(orderItem.id);
        createOrderItemOptions(orderItem, storeId, orderItem.menu_item_id, optionRequests, now);
    }

    private List<OrderItemOption> createOrderItemOptions(
        OrderItem orderItem,
        Long storeId,
        Long menuItemId,
        List<CreateOrderItemOptionRequest> optionRequests,
        LocalDateTime now
    ) {
        if (removeSelectionValidator != null) {
            removeSelectionValidator.validateRequest(storeId, menuItemId, optionRequests);
        }
        MenuItem mainMenuItem = menuItemRepository.findById(menuItemId).orElse(null);
        Map<Long, MenuItemOption> requestedOptionsById = loadRequestedMenuItemOptions(optionRequests);
        Map<Long, Long> comboSideRemoveParentByOptionId = mainMenuItem == null
            ? Map.of()
            : buildComboSideRemoveParentMap(mainMenuItem, requestedOptionsById, optionRequests);

        List<OrderItemOption> savedOptions = new ArrayList<>();
        for (CreateOrderItemOptionRequest optionRequest : optionRequests) {
            MenuItemOption menuItemOption = requestedOptionsById.get(optionRequest.option_id);
            Long comboSideParentOptionId = optionRequest.parent_option_id_snapshot != null
                ? optionRequest.parent_option_id_snapshot
                : comboSideRemoveParentByOptionId.get(optionRequest.option_id);
            if (menuItemOption != null) {
                if (mainMenuItem != null) {
                    validateOptionBelongsToMenuItem(menuItemOption, menuItemId, comboSideParentOptionId != null);
                }
                if (comboSideParentOptionId == null) {
                    storeComboConfigurationService.requireOptionEnabledForNewSelection(storeId, menuItemOption);
                }
            } else if (optionRequest.option_price_snapshot == null
                || (firstNonBlank(optionRequest.option_name_snapshot_zh, optionRequest.option_name_snapshot_en) == null)) {
                throw new BusinessException("Cached menu item option snapshot is incomplete: " + optionRequest.option_id);
            } else if (comboSideParentOptionId == null) {
                storeComboConfigurationService.requireSnapshotEnabledForNewSelection(
                    storeId,
                    optionRequest.option_group_snapshot,
                    optionRequest.option_code_snapshot
                );
            }

            OrderItemOption orderItemOption = new OrderItemOption();
            orderItemOption.order_item_id = orderItem.id;
            orderItemOption.option_id = optionRequest.option_id;
            orderItemOption.option_type_snapshot = firstNonBlank(
                optionRequest.option_type_snapshot,
                menuItemOption == null ? null : menuItemOption.option_type
            );
            orderItemOption.option_code_snapshot = firstNonBlank(
                optionRequest.option_code_snapshot,
                menuItemOption == null ? null : menuItemOption.option_code
            );
            orderItemOption.option_group_snapshot = comboSideParentOptionId == null
                ? firstNonBlank(optionRequest.option_group_snapshot, menuItemOption == null ? null : menuItemOption.option_group)
                : "COMBO_SIDE_REMOVE";
            orderItemOption.parent_option_id_snapshot = comboSideParentOptionId == null
                ? (optionRequest.parent_option_id_snapshot != null
                    ? optionRequest.parent_option_id_snapshot
                    : menuItemOption == null ? null : menuItemOption.parent_option_id)
                : comboSideParentOptionId;
            orderItemOption.option_name_snapshot_zh = firstNonBlank(
                optionRequest.option_name_snapshot_zh,
                menuItemOption == null ? null : menuItemOption.name_zh
            );
            orderItemOption.option_name_snapshot_en = firstNonBlank(
                optionRequest.option_name_snapshot_en,
                menuItemOption == null ? null : menuItemOption.name_en
            );
            orderItemOption.price_delta = optionRequest.option_price_snapshot != null
                ? optionRequest.option_price_snapshot
                : defaultIfNull(menuItemOption.price_delta);
            orderItemOption.quantity = optionRequest.quantity;
            orderItemOption.created_at = now;
            if (menuItemOption != null && menuItemOption.store_addon_id != null) {
                // A linked option is an assignment, not independent name/price authority.
                validateOptionBelongsToMenuItem(menuItemOption, menuItemId);
                if (!Objects.equals(storeId, menuItemOption.store_addon_store_id)
                    || !Boolean.TRUE.equals(menuItemOption.is_active)) {
                    throw new BusinessException("ADDON_ASSIGNMENT_UNAVAILABLE");
                }
                if (optionRequest.option_price_snapshot != null
                    && optionRequest.option_price_snapshot.compareTo(menuItemOption.price_delta) != 0) {
                    throw new BusinessException("ADDON_CATALOG_CHANGED: refresh menu and confirm the current Add-on price");
                }
                orderItemOption.option_type_snapshot = "addon";
                orderItemOption.option_code_snapshot = menuItemOption.option_code;
                orderItemOption.option_group_snapshot = "ADD_ON";
                orderItemOption.parent_option_id_snapshot = menuItemOption.parent_option_id;
                orderItemOption.option_name_snapshot_zh = menuItemOption.name_zh;
                orderItemOption.option_name_snapshot_en = menuItemOption.name_en;
                orderItemOption.option_name_snapshot_fr = menuItemOption.name_fr;
                orderItemOption.price_delta = menuItemOption.price_delta;
            } else if (((menuItemOption != null && addonResolver.requiresAssignment(storeId, menuItemOption.option_group, menuItemOption.option_code))
                || addonResolver.requiresAssignment(storeId, orderItemOption.option_group_snapshot, orderItemOption.option_code_snapshot))
                && !isVerifiedIndependentTemplateChoice(storeId, menuItemId, menuItemOption,
                    orderItemOption.option_code_snapshot, orderItemOption.option_group_snapshot)) {
                throw new BusinessException("ADDON_ASSIGNMENT_REQUIRED: refresh menu and select the Store Add-on");
            }
            if (menuItemOption != null && menuItemOption.store_remove_id != null) {
                // Shared Remove assignments keep their stable identity and are always free.
                // Frozen labels remain the user's accepted draft labels.
                orderItemOption.option_type_snapshot = "remove";
                orderItemOption.option_code_snapshot = menuItemOption.option_code;
                orderItemOption.option_group_snapshot = comboSideParentOptionId == null ? "REMOVE" : "COMBO_SIDE_REMOVE";
                orderItemOption.price_delta = BigDecimal.ZERO;
            }
            if(menuItemOption != null && menuItemOption.template_group_code != null) {
                orderItemOption.option_type_snapshot=menuItemOption.option_type;
                orderItemOption.option_code_snapshot=menuItemOption.option_code;
                orderItemOption.option_group_snapshot=comboSideParentOptionId == null ? menuItemOption.option_group : "COMBO_SIDE_REMOVE";
                orderItemOption.parent_option_id_snapshot=comboSideParentOptionId == null ? menuItemOption.parent_option_id : comboSideParentOptionId;
                orderItemOption.option_name_snapshot_zh=menuItemOption.name_zh;
                orderItemOption.option_name_snapshot_en=menuItemOption.name_en;
                orderItemOption.option_name_snapshot_fr=menuItemOption.name_fr;
                orderItemOption.price_delta=menuItemOption.price_delta;
            }
            savedOptions.add(orderItemOptionRepository.save(orderItemOption));
        }
        return savedOptions;
    }

    private void validateDraftAddons(Order order, List<OrderItem> lines, List<OrderItemOption> snapshots) {
        Long storeId = order.store_id;
        Map<Long, Long> itemIds = new HashMap<>();
        lines.forEach(line -> itemIds.put(line.id, line.menu_item_id));
        List<MenuItemOption> raw = snapshots.stream().map(s -> s.option_id).filter(Objects::nonNull).distinct()
            .map(menuItemOptionRepository::findById).flatMap(java.util.Optional::stream).toList();
        Map<Long, MenuItemOption> current = addonResolver.resolve(raw).stream()
            .collect(Collectors.toMap(option -> option.id, option -> option));
        for (OrderItemOption snapshot : snapshots) {
            MenuItemOption option = current.get(snapshot.option_id);
            if (option != null && option.store_addon_id != null) {
                if (!Objects.equals(storeId, option.store_addon_store_id)
                    || !Objects.equals(itemIds.get(snapshot.order_item_id), option.menu_item_id)
                    || !Boolean.TRUE.equals(option.is_active)) {
                    throw new BusinessException("ADDON_ASSIGNMENT_UNAVAILABLE");
                }
                if ((!order.kitchenMirror() && (snapshot.price_delta == null || snapshot.price_delta.compareTo(option.price_delta) != 0))
                    || !Objects.equals(snapshot.option_code_snapshot, option.option_code)) {
                    throw new BusinessException("ADDON_CATALOG_CHANGED: refresh menu and confirm the current Add-on price");
                }
            } else if (((option != null && addonResolver.requiresAssignment(storeId, option.option_group, option.option_code))
                || addonResolver.requiresAssignment(storeId, snapshot.option_group_snapshot, snapshot.option_code_snapshot))
                && !isVerifiedIndependentTemplateChoice(storeId, itemIds.get(snapshot.order_item_id), option,
                    snapshot.option_code_snapshot, snapshot.option_group_snapshot)) {
                throw new BusinessException("ADDON_ASSIGNMENT_REQUIRED: refresh menu and select the Store Add-on");
            }
        }
    }

    private boolean isVerifiedIndependentTemplateChoice(Long storeId, Long itemId, MenuItemOption option,
                                                       String snapshotCode, String snapshotGroup) {
        return templateMenus != null && option != null
            && Objects.equals(snapshotCode, option.option_code)
            && Objects.equals(snapshotGroup, option.option_group)
            && templateMenus.isIndependentChoice(storeId, itemId, option);
    }

    private Map<Long, MenuItemOption> loadRequestedMenuItemOptions(List<CreateOrderItemOptionRequest> optionRequests) {
        Map<Long, MenuItemOption> optionsById = new HashMap<>();
        for (CreateOrderItemOptionRequest optionRequest : optionRequests) {
            if (optionRequest == null || optionRequest.option_id == null) {
                throw new BusinessException("Option id is required");
            }
            if (optionsById.containsKey(optionRequest.option_id)) {
                continue;
            }
            menuItemOptionRepository.findById(optionRequest.option_id)
                .ifPresent(option -> optionsById.put(option.id, option));
        }
        if (optionsById.values().stream().anyMatch(o -> o.store_addon_id != null)) {
            return addonResolver.resolve(new ArrayList<>(optionsById.values())).stream()
                .collect(Collectors.toMap(o -> o.id, o -> o));
        }
        return optionsById;
    }

    private Map<Long, Long> buildComboSideRemoveParentMap(
        MenuItem mainMenuItem,
        Map<Long, MenuItemOption> requestedOptionsById,
        List<CreateOrderItemOptionRequest> requests
    ) {
        Map<Long, Long> allowedParentByRemoveOptionId = new HashMap<>();
        for (CreateOrderItemOptionRequest selected : requests) {
            MenuItemOption current = requestedOptionsById.get(selected.option_id);
            String group = current == null ? selected.option_group_snapshot : current.option_group;
            if (!"COMBO_SIDE".equalsIgnoreCase(group == null ? "" : group)) continue;
            if (current != null && !mainMenuItem.id.equals(current.menu_item_id)) continue;
            String code = current == null ? selected.option_code_snapshot : current.option_code;
            Long sideItemId;
            if (removeSelectionValidator != null) {
                sideItemId = removeSelectionValidator.resolveSideItem(mainMenuItem.store_id, code);
            } else {
                // Compatibility for manually constructed legacy unit fixtures; Spring requires the validator.
                String sideSku = resolveComboSideSku(code, current == null ? selected.option_name_snapshot_zh : current.name_zh);
                sideItemId = sideSku == null ? null : menuItemRepository.findAll().stream()
                    .filter(item -> mainMenuItem.store_id.equals(item.store_id) && sideSku.equals(item.sku))
                    .map(item -> item.id).findFirst().orElse(null);
            }
            if (sideItemId == null) continue;
            menuItemOptionRepository.findAllByMenuItemIdOrdered(sideItemId).stream()
                .filter(this::isRemoveMenuOption)
                .forEach(removeOption -> allowedParentByRemoveOptionId.put(removeOption.id, selected.option_id));
        }
        return allowedParentByRemoveOptionId;
    }

    private void recalculateOrderAmounts(Order order, LocalDateTime now) {
        if (alloSales != null && alloSales.enabled(order.store_id)) {
            alloSales.recalculate(order, orderItemRepository.findAllByOrderId(order.id));
            order.updated_at=now; orderRepository.save(order); return;
        }
        BigDecimal subtotal = BigDecimal.ZERO;
        for (OrderItem orderItem : orderItemRepository.findAllByOrderId(order.id).stream().filter(this::isActiveOrderItem).toList()) {
            subtotal = subtotal.add(defaultIfNull(orderItem.line_amount));
        }
        order.subtotal_amount = subtotal;
        order.discount_amount = BigDecimal.ZERO;
        order.total_amount = TaxCalculator.calculateTotal(subtotal);
        order.updated_at = now;
        orderRepository.save(order);
    }

    private List<FrontdeskBeverageItem> createFrontdeskBeverageItems(
        Order order,
        List<OrderItem> orderItems,
        List<OrderItemOption> orderItemOptions,
        LocalDateTime now
    ) {
        Store store = loadStore(order.store_id);
        Map<Long, List<OrderItemOption>> optionsByOrderItemId = groupOptionsByOrderItemId(orderItemOptions);
        List<FrontdeskBeverageItem> beverageItems = new ArrayList<>();

        for (OrderItem orderItem : orderItems) {
            if (!isFrontdeskBeverageItem(orderItem.category_code_snapshot, store)) {
                continue;
            }
            FrontdeskBeverageItem beverageItem = new FrontdeskBeverageItem();
            beverageItem.order_id = order.id;
            beverageItem.order_item_id = orderItem.id;
            beverageItem.store_id = order.store_id;
            beverageItem.item_name_snapshot_zh = orderItem.item_name_snapshot_zh;
            beverageItem.item_name_snapshot_en = orderItem.item_name_snapshot_en;
            beverageItem.special_instructions_snapshot = buildBeverageInstructionsSnapshot(
                orderItem,
                optionsByOrderItemId.getOrDefault(orderItem.id, List.of())
            );
            beverageItem.status = BEVERAGE_STATUS_PENDING;
            beverageItem.quantity = AlloPromotions.preparationQuantity(orderItem);
            beverageItem.created_at = now;
            beverageItems.add(beverageItem);
        }

        if (!beverageItems.isEmpty()) {
            return frontdeskBeverageItemRepository.saveAll(beverageItems);
        }
        return List.of();
    }

    private void createProductionTasks(
        Order order,
        List<KitchenTask> kitchenTasks,
        List<FrontdeskBeverageItem> beverageItems,
        LocalDateTime now
    ) {
        List<ProductionTask> productionTasks = new ArrayList<>();

        for (KitchenTask kitchenTask : kitchenTasks) {
            ProductionTask productionTask = new ProductionTask();
            productionTask.order_id = order.id;
            productionTask.order_item_id = kitchenTask.order_item_id;
            productionTask.store_id = order.store_id;
            productionTask.source_type = PRODUCTION_SOURCE_KITCHEN_TASK;
            productionTask.source_id = kitchenTask.id;
            productionTask.station_code = kitchenTask.station_code;
            productionTask.item_name_snapshot_zh = kitchenTask.item_name_snapshot_zh;
            productionTask.item_name_snapshot_en = kitchenTask.item_name_snapshot_en;
            productionTask.special_instructions_snapshot = kitchenTask.special_instructions_snapshot;
            productionTask.status = kitchenTask.status;
            productionTask.quantity = kitchenTask.quantity;
            productionTask.priority = kitchenTask.priority;
            productionTask.started_at = kitchenTask.started_at;
            productionTask.completed_at = kitchenTask.completed_at;
            productionTask.served_at = kitchenTask.served_at;
            productionTask.cancelled_at = kitchenTask.cancelled_at;
            productionTask.created_at = kitchenTask.created_at;
            productionTask.updated_at = now;
            productionTasks.add(productionTask);
        }

        for (FrontdeskBeverageItem beverageItem : beverageItems) {
            ProductionTask productionTask = new ProductionTask();
            productionTask.order_id = order.id;
            productionTask.order_item_id = beverageItem.order_item_id;
            productionTask.store_id = order.store_id;
            productionTask.source_type = PRODUCTION_SOURCE_FRONTDESK_BEVERAGE;
            productionTask.source_id = beverageItem.id;
            productionTask.station_code = PRODUCTION_STATION_FRONTDESK_BEVERAGE;
            productionTask.item_name_snapshot_zh = beverageItem.item_name_snapshot_zh;
            productionTask.item_name_snapshot_en = beverageItem.item_name_snapshot_en;
            productionTask.special_instructions_snapshot = beverageItem.special_instructions_snapshot;
            productionTask.status = beverageItem.status;
            productionTask.quantity = beverageItem.quantity;
            productionTask.priority = null;
            productionTask.started_at = beverageItem.started_at;
            productionTask.ready_at = beverageItem.ready_at;
            productionTask.served_at = beverageItem.served_at;
            productionTask.cancelled_at = beverageItem.cancelled_at;
            productionTask.created_at = beverageItem.created_at;
            productionTask.updated_at = now;
            productionTasks.add(productionTask);
        }

        if (!productionTasks.isEmpty()) {
            productionTaskRepository.saveAll(productionTasks);
        }
    }

    private void synchronizeOperationalRecordForOrderItem(Order order, OrderItem orderItem, LocalDateTime now) {
        List<OrderItemOption> orderItemOptions = loadOrderItemOptions(orderItem.id);
        Store store = loadStore(order.store_id);

        if (isFrontdeskBeverageItem(orderItem.category_code_snapshot, store)) {
            FrontdeskBeverageItem beverageItem = frontdeskBeverageItemRepository.findByOrderItemId(orderItem.id);
            if (beverageItem == null) {
                beverageItem = new FrontdeskBeverageItem();
                beverageItem.order_id = order.id;
                beverageItem.order_item_id = orderItem.id;
                beverageItem.store_id = order.store_id;
                beverageItem.status = BEVERAGE_STATUS_PENDING;
                beverageItem.created_at = now;
            }
            if (BEVERAGE_STATUS_READY.equals(beverageItem.status) || BEVERAGE_STATUS_SERVED.equals(beverageItem.status)) {
                throw new BusinessException("Ready or served beverage item cannot be modified");
            }
            beverageItem.item_name_snapshot_zh = orderItem.item_name_snapshot_zh;
            beverageItem.item_name_snapshot_en = orderItem.item_name_snapshot_en;
            beverageItem.quantity = AlloPromotions.preparationQuantity(orderItem);
            beverageItem.special_instructions_snapshot = buildBeverageInstructionsSnapshot(orderItem, orderItemOptions);
            frontdeskBeverageItemRepository.save(beverageItem);
            return;
        }

        KitchenTask kitchenTask = findKitchenTaskByOrderItemId(order.id, orderItem.id);
        MenuItem menuItem = resolveMenuItemSnapshot(orderItem, order.store_id);
        PrintingDisplayRuleContext printingRules = printingDisplayRuleService.activeContext(order.store_id);
        if (kitchenTask == null) {
            kitchenTask = createKitchenTaskForOrderItem(order, orderItem, orderItemOptions, menuItem, now, printingRules);
        } else {
            if (KitchenTaskStatus.cancelled.name().equals(kitchenTask.status)
                || KitchenTaskStatus.ready_for_pickup.name().equals(kitchenTask.status)
                || KitchenTaskStatus.served.name().equals(kitchenTask.status)) {
                kitchenTask.status = KitchenTaskStatus.pending.name();
                kitchenTask.cancelled_at = null;
                kitchenTask.started_at = null;
                kitchenTask.completed_at = null;
                kitchenTask.served_at = null;
            }
            kitchenTask.item_name_snapshot_zh = buildKitchenDisplayNameZh(menuItem, orderItem, printingRules);
            kitchenTask.item_name_snapshot_en = orderItem.item_name_snapshot_en;
            kitchenTask.quantity = AlloPromotions.preparationQuantity(orderItem);
            kitchenTask.special_instructions_snapshot = buildSpecialInstructionsSnapshot(menuItem, orderItem, orderItemOptions, printingRules);
            kitchenTaskRepository.save(kitchenTask);
        }

        synchronizeComboSideKitchenTasks(order, orderItem, orderItemOptions, now, printingRules);
    }

    private KitchenTask createKitchenTaskForOrderItem(
        Order order,
        OrderItem orderItem,
        List<OrderItemOption> orderItemOptions,
        MenuItem menuItem,
        LocalDateTime now,
        PrintingDisplayRuleContext printingRules
    ) {
        if (menuItem.station_id == null) {
            throw new BusinessException("menu_items.station_id is required for kitchen task assignment: " + menuItem.id);
        }
        Station station = stationRepository.findActiveStationByIdAndStoreId(menuItem.station_id, order.store_id);
        if (station == null) {
            throw new BusinessException(
                "Assigned station is not enabled for store. menu_item_id=" + menuItem.id + ", station_id=" + menuItem.station_id
            );
        }

        KitchenTask kitchenTask = new KitchenTask();
        kitchenTask.order_id = order.id;
        kitchenTask.order_item_id = orderItem.id;
        kitchenTask.store_id = order.store_id;
        kitchenTask.station_code = station.code;
        kitchenTask.item_name_snapshot_zh = buildKitchenDisplayNameZh(menuItem, orderItem, printingRules);
        kitchenTask.item_name_snapshot_en = orderItem.item_name_snapshot_en;
        kitchenTask.special_instructions_snapshot = buildSpecialInstructionsSnapshot(menuItem, orderItem, orderItemOptions, printingRules);
        kitchenTask.status = KitchenTaskStatus.pending.name();
        kitchenTask.quantity = AlloPromotions.preparationQuantity(orderItem);
        kitchenTask.created_at = now;
        return kitchenTaskRepository.save(kitchenTask);
    }

    private void cancelOperationalRecordsForRemovedOrderItem(Order order, OrderItem orderItem, LocalDateTime now) {
        FrontdeskBeverageItem beverageItem = frontdeskBeverageItemRepository.findByOrderItemId(orderItem.id);
        if (beverageItem != null) {
            if (BEVERAGE_STATUS_READY.equals(beverageItem.status) || BEVERAGE_STATUS_SERVED.equals(beverageItem.status)) {
                throw new BusinessException("Ready or served beverage item cannot be modified");
            }
            beverageItem.status = BEVERAGE_STATUS_CANCELLED;
            beverageItem.cancelled_at = now;
            frontdeskBeverageItemRepository.save(beverageItem);
            return;
        }

        for (KitchenTask kitchenTask : findKitchenTasksByOrderItemId(order.id, orderItem.id)) {
            kitchenTask.status = KitchenTaskStatus.cancelled.name();
            kitchenTask.cancelled_at = now;
            kitchenTaskRepository.save(kitchenTask);
        }
    }

    private void recalculateOrderStatusAfterSubmittedModification(Order order, LocalDateTime now) {
        List<KitchenTask> kitchenTasks = kitchenTaskRepository.findAllByOrderId(order.id);
        boolean hasOpenKitchenTasks = kitchenTasks.stream()
            .filter(task -> !KitchenTaskStatus.cancelled.name().equals(task.status))
            .anyMatch(task -> KitchenTaskStatus.pending.name().equals(task.status)
                || KitchenTaskStatus.in_progress.name().equals(task.status));
        boolean shouldPublishReadyEvent = false;

        if (hasOpenKitchenTasks) {
            order.status = ORDER_STATUS_PREPARING;
            order.ready_at = null;
        } else {
            boolean wasReady = ORDER_STATUS_READY.equals(order.status);
            order.status = ORDER_STATUS_READY;
            if (order.ready_at == null) {
                order.ready_at = now;
            }
            shouldPublishReadyEvent = !wasReady;
        }
        order.updated_at = now;
        orderRepository.save(order);
        if (shouldPublishReadyEvent) {
            publishOrderEvent("order.ready", order, null, null, null);
        }
    }

    private void markSubmittedModification(Order order, LocalDateTime now) {
        order.is_modified_after_submit = true;
        order.modified_after_submit_at = now;
        order.updated_at = now;
        orderRepository.save(order);
    }

    private void markSubmittedModification(OrderItem orderItem, LocalDateTime now) {
        orderItem.is_modified_after_submit = true;
        orderItem.modified_after_submit_at = now;
        orderItem.updated_at = now;
    }

    private void validateSubmittedOrderItemCanBeModified(Long orderItemId) {
        FrontdeskBeverageItem beverageItem = frontdeskBeverageItemRepository.findByOrderItemId(orderItemId);
        if (beverageItem != null) {
            if (BEVERAGE_STATUS_READY.equals(beverageItem.status) || BEVERAGE_STATUS_SERVED.equals(beverageItem.status)) {
                throw new BusinessException("Ready or served beverage item cannot be modified");
            }
            return;
        }
        KitchenTask kitchenTask = findKitchenTaskByOrderItemId(null, orderItemId);
    }

    private KitchenTask findKitchenTaskByOrderItemId(Long orderId, Long orderItemId) {
        List<KitchenTask> tasks = findKitchenTasksByOrderItemId(orderId, orderItemId);
        return tasks.stream()
            .filter(task -> !isComboSideKitchenTask(task))
            .findFirst()
            .orElseGet(() -> tasks.stream().findFirst().orElse(null));
    }

    private List<KitchenTask> findKitchenTasksByOrderItemId(Long orderId, Long orderItemId) {
        Long resolvedOrderId = orderId == null ? orderItemsOrderId(orderItemId) : orderId;
        return kitchenTaskRepository.findAllByOrderId(resolvedOrderId).stream()
            .filter(task -> orderItemId.equals(task.order_item_id))
            .toList();
    }

    private Long orderItemsOrderId(Long orderItemId) {
        OrderItem orderItem = requireOrderItem(orderItemId);
        return orderItem.order_id;
    }

    private Order requireOrderForUpdate(Long id) {
        Order order = orderRepository.findByIdForUpdate(id);
        if (order == null) {
            throw new BusinessException("Order not found: " + id);
        }
        // Authorization may have loaded this Order into the HTTP request's OSIV
        // persistence context before another transaction completed it. A locking
        // query alone does not replace that managed state; refresh while locked.
        entityManager.refresh(order, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        return order;
    }

    private Order requireOrder(Long id) {
        Order order = orderRepository.findExistingById(id);
        if (order == null) {
            throw new BusinessException("Order not found: " + id);
        }
        return order;
    }

    private Order findExistingEditableOrder(Long storeId, String tableNo, String pickupNo) {
        if (tableNo != null && !tableNo.isBlank()) {
            return orderRepository.findLatestEditableByStoreIdAndTableNo(storeId, tableNo);
        }
        if (pickupNo != null && !pickupNo.isBlank()) {
            return orderRepository.findLatestEditableByStoreIdAndPickupNo(storeId, pickupNo);
        }
        return null;
    }

    private String tableDisplayName(Order order) {
        if (!"dine_in".equalsIgnoreCase(order.order_type) || order.kitchenMirror()) return order.table_no;
        return diningTableDisplayService.displayName(order.store_id, order.table_no);
    }

    private void lockTableContexts(Long storeId, String orderType, String... tableNos) {
        if (isDineInTableContext(orderType)) {
            diningTableDisplayService.lockContexts(storeId, tableNos);
        }
    }

    private static boolean isDineInTableContext(String orderType) {
        return orderType != null && "dine_in".equalsIgnoreCase(orderType.trim());
    }

    private Order lockOrderForTableChange(Order before, Long storeId, String newType, String newTableNo) {
        if (!Objects.equals(before.store_id, storeId)) throw new BusinessException("STORE_MISMATCH: Server draft belongs to another store");
        String oldType = before.order_type;
        String oldTable = before.table_no;
        String oldPickup = before.pickup_no;
        diningTableDisplayService.lockContexts(storeId,
            isDineInTableContext(oldType) ? oldTable : null,
            isDineInTableContext(newType) ? newTableNo : null);
        Order locked = requireOrderForUpdate(before.id);
        if (!Objects.equals(storeId, locked.store_id) || !Objects.equals(oldType, locked.order_type)
            || !Objects.equals(oldTable, locked.table_no) || !Objects.equals(oldPickup, locked.pickup_no)) {
            throw new OrderSubmissionException("ORDER_CONTEXT_CONFLICT", HttpStatus.CONFLICT, "Order context changed; refresh before continuing");
        }
        return locked;
    }

    private OrderItem requireOrderItem(Long itemId) {
        OrderItem orderItem = orderItemRepository.findExistingById(itemId);
        if (orderItem == null) {
            throw new BusinessException("Order item not found: " + itemId);
        }
        return orderItem;
    }

    private List<OrderItemOption> loadOptionsForOrderItems(List<OrderItem> orderItems) {
        List<Long> orderItemIds = orderItems.stream().map(orderItem -> orderItem.id).toList();
        if (orderItemIds.isEmpty()) {
            return List.of();
        }
        return orderItemOptionRepository.findAllByOrderItemIds(orderItemIds);
    }

    private List<OrderItemOption> loadOrderItemOptions(Long orderItemId) {
        return orderItemOptionRepository.findAllByOrderItemIds(List.of(orderItemId));
    }

    private List<KitchenTask> createKitchenTasks(
        Order order,
        List<OrderItem> orderItems,
        List<OrderItemOption> orderItemOptions,
        LocalDateTime now
    ) {
        Map<Long, List<OrderItemOption>> optionsByOrderItemId = groupOptionsByOrderItemId(orderItemOptions);
        List<KitchenTask> kitchenTasks = new ArrayList<>();
        Store store = loadStore(order.store_id);
        PrintingDisplayRuleContext printingRules = printingDisplayRuleService.activeContext(order.store_id);

        for (OrderItem orderItem : orderItems) {
            if (order.kitchenMirror() && orderItem.externalKitchenSnapshot != null
                    && orderItem.externalKitchenSnapshot.rawRoot()) {
                KitchenTask rawTask = new KitchenTask();
                rawTask.order_id = order.id; rawTask.order_item_id = orderItem.id;
                rawTask.store_id = order.store_id;
                rawTask.station_code = "RAW_UBER_FALLBACK"; // GRAB-only holding lane, never a guessed station.
                rawTask.item_name_snapshot_zh = "未映射 Uber 菜";
                rawTask.item_name_snapshot_en = "Unmapped Uber item";
                rawTask.quantity = orderItem.quantity;
                rawTask.status = KitchenTaskStatus.pending.name(); rawTask.created_at = now;
                kitchenTasks.add(rawTask);
                continue;
            }
            if (isDirectServe(orderItem.category_code_snapshot, store)) {
                continue;
            }
            MenuItem menuItem = resolveMenuItemSnapshot(orderItem, order.store_id);
            if (menuItem.station_id == null) {
                throw new BusinessException("menu_items.station_id is required for kitchen task assignment: " + menuItem.id);
            }

            Station station = stationRepository.findActiveStationByIdAndStoreId(menuItem.station_id, order.store_id);
            if (station == null) {
                throw new BusinessException(
                    "Assigned station is not enabled for store. menu_item_id=" + menuItem.id + ", station_id=" + menuItem.station_id
                );
            }

            KitchenTask kitchenTask = new KitchenTask();
            kitchenTask.order_id = order.id;
            kitchenTask.order_item_id = orderItem.id;
            kitchenTask.store_id = order.store_id;
            kitchenTask.station_code = station.code;
            kitchenTask.item_name_snapshot_zh = buildKitchenDisplayNameZh(menuItem, orderItem, printingRules);
            kitchenTask.item_name_snapshot_en = orderItem.item_name_snapshot_en;
            kitchenTask.special_instructions_snapshot = buildSpecialInstructionsSnapshot(
                menuItem,
                orderItem,
                optionsByOrderItemId.getOrDefault(orderItem.id, List.of()),
                printingRules
            );
            kitchenTask.status = KitchenTaskStatus.pending.name();
            kitchenTask.quantity = AlloPromotions.preparationQuantity(orderItem);
            kitchenTask.priority = null;
            kitchenTask.created_at = now;
            kitchenTasks.add(kitchenTask);

            kitchenTasks.addAll(createComboSideKitchenTasks(
                order,
                orderItem,
                optionsByOrderItemId.getOrDefault(orderItem.id, List.of()),
                now,
                printingRules
            ));
        }
        return kitchenTaskRepository.saveAll(kitchenTasks);
    }

    private void deductInventory(
        Order order,
        List<OrderItem> orderItems,
        List<OrderItemOption> orderItemOptions,
        LocalDateTime now
    ) {
        Map<Long, List<OrderItemOption>> optionsByOrderItemId = groupOptionsByOrderItemId(orderItemOptions);

        for (OrderItem orderItem : orderItems) {
            if (orderItem.menu_item_id == null) continue;
            List<MenuItemBom> itemBoms = menuItemBomRepository.findAllByMenuItemId(orderItem.menu_item_id);
            for (MenuItemBom itemBom : itemBoms) {
                BigDecimal qtyChange = itemBom.qty_per_unit
                    .multiply(BigDecimal.valueOf(AlloPromotions.preparationQuantity(orderItem)))
                    .negate();
                consumeInventory(order, itemBom.inventory_item_id, qtyChange, now);
            }

            for (OrderItemOption orderItemOption : optionsByOrderItemId.getOrDefault(orderItem.id, List.of())) {
                List<MenuItemOptionBom> optionBoms =
                    menuItemOptionBomRepository.findAllByMenuItemOptionId(orderItemOption.option_id);
                for (MenuItemOptionBom optionBom : optionBoms) {
                    BigDecimal qtyChange = optionBom.qty_per_unit
                        .multiply(BigDecimal.valueOf(Boolean.TRUE.equals(orderItem.bogo)
                            ? Math.multiplyExact(orderItemOption.quantity, AlloPromotions.preparationQuantity(orderItem))
                            : orderItemOption.quantity))
                        .negate();
                    consumeInventory(order, optionBom.inventory_item_id, qtyChange, now);
                }
            }
        }
    }

    private void consumeInventory(Order order, Long inventoryItemId, BigDecimal qtyChange, LocalDateTime now) {
        InventoryItem inventoryItem = inventoryItemRepository.findById(inventoryItemId)
            .orElseThrow(() -> new BusinessException("Inventory item not found: " + inventoryItemId));

        BigDecimal stockBefore = defaultIfNull(inventoryItem.current_stock);
        BigDecimal stockAfter = stockBefore.add(qtyChange);
        if (stockAfter.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("Insufficient inventory for item: " + inventoryItemId);
        }

        inventoryItem.current_stock = stockAfter;
        inventoryItem.updated_at = now;
        inventoryItemRepository.save(inventoryItem);

        InventoryTransaction inventoryTransaction = new InventoryTransaction();
        inventoryTransaction.inventory_item_id = inventoryItemId;
        inventoryTransaction.operated_by = order.created_by;
        inventoryTransaction.txn_type = INVENTORY_TXN_TYPE_CONSUME;
        inventoryTransaction.source_type = INVENTORY_SOURCE_TYPE_ORDER;
        inventoryTransaction.source_id = order.id;
        inventoryTransaction.qty_change = qtyChange;
        inventoryTransaction.stock_before = stockBefore;
        inventoryTransaction.stock_after = stockAfter;
        inventoryTransaction.remarks = "Order submission inventory deduction";
        inventoryTransaction.created_at = now;
        inventoryTransactionRepository.save(inventoryTransaction);
    }

    private void validateMenuItemBelongsToStore(MenuItem menuItem, Long storeId) {
        if (menuItem.store_id == null || !menuItem.store_id.equals(storeId)) {
            throw new BusinessException("Menu item does not belong to the order store: " + menuItem.id);
        }
    }

    private void validateOptionBelongsToMenuItem(MenuItemOption menuItemOption, Long menuItemId) {
        validateOptionBelongsToMenuItem(menuItemOption, menuItemId, false);
    }

    private void validateOptionBelongsToMenuItem(MenuItemOption menuItemOption, Long menuItemId, boolean allowComboSideRemove) {
        if (menuItemOption.menu_item_id == null || !menuItemOption.menu_item_id.equals(menuItemId)) {
            if (!allowComboSideRemove) {
                throw new BusinessException("Menu item option does not belong to menu item: " + menuItemOption.id);
            }
            if (!isRemoveMenuOption(menuItemOption)) {
                throw new BusinessException("Only combo side remove options can reference another menu item: " + menuItemOption.id);
            }
        }
    }

    private OrderResponse toOrderResponse(
        Order order,
        List<OrderItem> orderItems,
        List<OrderItemOption> orderItemOptions,
        List<KitchenTask> kitchenTasks,
        List<FrontdeskBeverageItem> beverageItems
    ) {
        Store store = storeRepository.findById(order.store_id)
            .orElseThrow(() -> new BusinessException("Store not found: " + order.store_id));

        Map<Long, List<OrderItemOptionResponse>> optionsByOrderItemId = new HashMap<>();
        for (OrderItemOption orderItemOption : orderItemOptions) {
            OrderItemOptionResponse response = new OrderItemOptionResponse();
            response.id = orderItemOption.id;
            response.option_id = orderItemOption.option_id;
            response.option_type_snapshot = orderItemOption.option_type_snapshot;
            response.option_code_snapshot = orderItemOption.option_code_snapshot;
            response.option_group_snapshot = orderItemOption.option_group_snapshot;
            response.parent_option_id_snapshot = orderItemOption.parent_option_id_snapshot;
            response.option_name_snapshot_zh = orderItemOption.option_name_snapshot_zh;
            response.option_name_snapshot_en = orderItemOption.option_name_snapshot_en;
            response.option_name_snapshot_fr = orderItemOption.option_name_snapshot_fr;
            response.price_delta = defaultIfNull(orderItemOption.price_delta);
            response.quantity = orderItemOption.quantity;
            response.effective_total_quantity = orderItemOption.effective_total_quantity;
            optionsByOrderItemId.computeIfAbsent(orderItemOption.order_item_id, key -> new ArrayList<>()).add(response);
        }

        Map<Long, List<KitchenTask>> tasksByOrderItemId = new HashMap<>();
        for (KitchenTask kitchenTask : kitchenTasks) {
            tasksByOrderItemId.computeIfAbsent(kitchenTask.order_item_id, key -> new ArrayList<>()).add(kitchenTask);
        }
        Map<Long, FrontdeskBeverageItem> beverageItemByOrderItemId = new HashMap<>();
        for (FrontdeskBeverageItem beverageItem : beverageItems) {
            beverageItemByOrderItemId.put(beverageItem.order_item_id, beverageItem);
        }

        List<OrderItemResponse> itemResponses = orderItems.stream().map(orderItem -> {
            KitchenTask kitchenTask = tasksByOrderItemId.getOrDefault(orderItem.id, List.of()).stream()
                .filter(task -> !isComboSideKitchenTask(task))
                .findFirst()
                .orElseGet(() -> tasksByOrderItemId.getOrDefault(orderItem.id, List.of()).stream().findFirst().orElse(null));
            FrontdeskBeverageItem beverageTracker = beverageItemByOrderItemId.get(orderItem.id);
            boolean beverageRow = isFrontdeskBeverageItem(orderItem.category_code_snapshot, store);

            OrderItemResponse response = new OrderItemResponse();
            response.id = orderItem.id;
            response.menu_item_id = orderItem.menu_item_id;
            response.category_code_snapshot = orderItem.category_code_snapshot;
            response.station_id_snapshot = orderItem.station_id_snapshot;
            response.item_sku_snapshot = orderItem.item_sku_snapshot;
            response.item_name_snapshot_zh = orderItem.item_name_snapshot_zh;
            response.item_name_snapshot_en = orderItem.item_name_snapshot_en;
            response.item_name_snapshot_fr = orderItem.item_name_snapshot_fr;
            response.quantity = orderItem.quantity;
            response.bogo = orderItem.bogo;
            response.fixed_combo = orderItem.fixedCombo;
            response.unit_price = defaultIfNull(orderItem.unit_price);
            response.line_amount = defaultIfNull(orderItem.line_amount);
            response.combo_group_no = orderItem.combo_group_no;
            response.combo_role = orderItem.combo_role;
            response.notes = orderItem.notes;
            response.is_modified_after_submit = Boolean.TRUE.equals(orderItem.is_modified_after_submit);
            response.modified_after_submit_at = orderItem.modified_after_submit_at;
            response.added_revision = orderItem.added_revision;
            response.order_update_batch_id = orderItem.order_update_batch_id;
            response.requires_kitchen_task = kitchenTask != null;
            response.is_beverage_item = beverageRow;
            response.is_kitchen_related_item = !beverageRow;
            response.station_code = kitchenTask == null ? null : kitchenTask.station_code;
            response.task_status = kitchenTask == null ? null : kitchenTask.status;
            response.started_at = kitchenTask == null ? null : kitchenTask.started_at;
            response.ready_for_pickup_at = kitchenTask == null ? null : kitchenTask.completed_at;
            response.served_at = kitchenTask == null ? null : kitchenTask.served_at;
            response.beverage_status = beverageTracker == null ? null : beverageTracker.status;
            response.beverage_special_instructions_snapshot = beverageTracker == null
                ? null
                : beverageTracker.special_instructions_snapshot;
            response.beverage_started_at = beverageTracker == null ? null : beverageTracker.started_at;
            response.beverage_ready_at = beverageTracker == null ? null : beverageTracker.ready_at;
            response.beverage_served_at = beverageTracker == null ? null : beverageTracker.served_at;
            response.beverage_cancelled_at = beverageTracker == null ? null : beverageTracker.cancelled_at;
            response.options = optionsByOrderItemId.getOrDefault(orderItem.id, List.of());
            return response;
        }).toList();

        OrderResponse response = new OrderResponse();
        response.id = order.id;
        response.order_no = order.order_no;
        response.status = order.status;
        response.store_id = order.store_id;
        response.created_by = order.created_by;
        response.order_type = order.order_type;
        response.table_no = order.table_no;
        response.table_display_name = tableDisplayName(order);
        response.pickup_no = order.pickup_no;
        response.order_notes = order.order_notes;
        if(alloSales!=null && alloSales.enabled(order.store_id)) {
            response.financial_version=2;
            response.financial_adjusted = alloSales.hasFinancialAdjustment(order);
            response.discount_type=order.discount_type;response.discount_value=order.discount_value;response.discount_name=order.discount_name;
            var money=com.restaurant.system.allo.AlloMoney.determined(order);response.net_amount=money.net();response.tax_amount=money.tax();
        }
        response.subtotal_amount = defaultIfNull(order.subtotal_amount);
        response.discount_amount = defaultIfNull(order.discount_amount);
        response.total_amount = defaultIfNull(order.total_amount);
        response.submitted_at = order.submitted_at;
        response.ready_at = order.ready_at;
        response.completed_at = order.completed_at;
        response.is_modified_after_submit = Boolean.TRUE.equals(order.is_modified_after_submit);
        response.modified_after_submit_at = order.modified_after_submit_at;
        response.modified_after_submit_by = order.modified_after_submit_by;
        response.current_revision = order.current_revision == null ? 1 : order.current_revision;
        response.created_at = order.created_at;
        response.updated_at = order.updated_at;
        response.items = itemResponses;
        response.beverage_items = itemResponses.stream().filter(item -> Boolean.TRUE.equals(item.is_beverage_item)).toList();
        response.kitchen_items = itemResponses.stream().filter(item -> Boolean.TRUE.equals(item.is_kitchen_related_item)).toList();
        return response;
    }

    private BigDecimal defaultIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private String firstNonBlank(String preferred, String fallback) {
        if (preferred != null && !preferred.isBlank()) return preferred;
        if (fallback != null && !fallback.isBlank()) return fallback;
        return null;
    }

    private String normalizeComboRole(String comboRole) {
        if (comboRole == null || comboRole.isBlank()) {
            return COMBO_ROLE_STANDALONE;
        }
        if (!ALLOWED_COMBO_ROLES.contains(comboRole)) {
            throw new BusinessException("Invalid combo_role: " + comboRole);
        }
        return comboRole;
    }

    private Integer normalizeComboGroupNo(String comboRole, Integer comboGroupNo) {
        if (COMBO_ROLE_STANDALONE.equals(comboRole)) {
            return null;
        }
        if (comboGroupNo == null) {
            throw new BusinessException("combo_group_no is required when combo_role is not standalone");
        }
        return comboGroupNo;
    }

    private MenuItem resolveMenuItemSnapshot(OrderItem orderItem, Long storeId) {
        MenuItem live = menuItemRepository.findById(orderItem.menu_item_id).orElse(null);
        if (live != null) {
            validateMenuItemBelongsToStore(live, storeId);
        }
        Long stationId = orderItem.station_id_snapshot != null
            ? orderItem.station_id_snapshot
            : live == null ? null : live.station_id;
        if (stationId == null) {
            throw new BusinessException("Cached menu item routing snapshot is incomplete: " + orderItem.menu_item_id);
        }
        MenuItem snapshot = new MenuItem();
        snapshot.id = orderItem.menu_item_id;
        snapshot.store_id = storeId;
        snapshot.station_id = stationId;
        snapshot.sku = firstNonBlank(orderItem.item_sku_snapshot, live == null ? null : live.sku);
        snapshot.name_zh = orderItem.item_name_snapshot_zh;
        snapshot.name_en = orderItem.item_name_snapshot_en;
        snapshot.name_fr = orderItem.item_name_snapshot_fr;
        snapshot.base_price = orderItem.unit_price;
        return snapshot;
    }

    private boolean isDirectServe(String categoryCode, Store store) {
        if (CATEGORY_CODE_DRINK.equals(categoryCode) || CATEGORY_CODE_ALCOHOL.equals(categoryCode)) {
            return true;
        }
        if (CATEGORY_CODE_MILK_TEA.equals(categoryCode)) {
            return !Boolean.TRUE.equals(store.enable_bar_kitchen_tasks);
        }
        return false;
    }

    private boolean isFrontdeskBeverageItem(String categoryCode, Store store) {
        return CATEGORY_CODE_DRINK.equals(categoryCode)
            || CATEGORY_CODE_ALCOHOL.equals(categoryCode)
            || (CATEGORY_CODE_MILK_TEA.equals(categoryCode) && !Boolean.TRUE.equals(store.enable_bar_kitchen_tasks));
    }

    private boolean isSubmittedOrder(Order order) {
        return MODIFIABLE_AFTER_SUBMIT_ORDER_STATUSES.contains(order.status);
    }

    private boolean isActiveOrderItem(OrderItem orderItem) {
        return !ORDER_ITEM_STATUS_CANCELLED.equals(orderItem.status);
    }

    private Store loadStore(Long storeId) {
        return storeRepository.findById(storeId)
            .orElseThrow(() -> new BusinessException("Store not found: " + storeId));
    }

    private MenuCategory findMenuCategory(MenuItem menuItem) {
        if (menuItem.category_id == null) {
            throw new BusinessException("menu_items.category_id is required for routing: " + menuItem.id);
        }
        return menuCategoryRepository.findById(menuItem.category_id)
            .orElseThrow(() -> new BusinessException("Menu category not found for menu item: " + menuItem.id));
    }

    private String buildSpecialInstructionsSnapshot(
        MenuItem menuItem,
        OrderItem orderItem,
        List<OrderItemOption> orderItemOptions,
        PrintingDisplayRuleContext printingRules
    ) {
        String primaryLine = buildKitchenPrimaryLine(menuItem, orderItemOptions, printingRules);
        List<String> secondaryParts = buildKitchenSecondaryParts(orderItem, orderItemOptions, printingRules);

        List<String> lines = new ArrayList<>();
        if (primaryLine != null && !primaryLine.isBlank()) {
            lines.add(primaryLine);
        }
        if (!secondaryParts.isEmpty()) {
            lines.add(String.join(" ", aggregateKitchenSecondaryParts(secondaryParts)));
        }
        return lines.isEmpty() ? null : String.join(" | ", lines);
    }

    private String buildBeverageInstructionsSnapshot(OrderItem orderItem, List<OrderItemOption> orderItemOptions) {
        List<String> parts = new ArrayList<>();
        if (orderItem.notes != null && !orderItem.notes.isBlank()) {
            parts.add(orderItem.notes.trim());
        }
        for (OrderItemOption orderItemOption : orderItemOptions) {
            String label = bilingualLabel(orderItemOption.option_name_snapshot_zh, orderItemOption.option_name_snapshot_en);
            if (label.isBlank()) {
                continue;
            }
            if (orderItemOption.quantity != null && orderItemOption.quantity > 1) {
                label = label + " x" + orderItemOption.quantity;
            }
            parts.add(label);
        }
        List<String> normalized = deduplicate(parts);
        return normalized.isEmpty() ? null : String.join(" | ", normalized);
    }

    private String bilingualLabel(String zh, String en) {
        if ((zh == null || zh.isBlank()) && (en == null || en.isBlank())) {
            return "";
        }
        if (en == null || en.isBlank()) {
            return zh;
        }
        if (zh == null || zh.isBlank() || zh.equals(en)) {
            return en;
        }
        return zh + " / " + en;
    }

    private List<String> deduplicate(List<String> values) {
        Set<String> seen = new HashSet<>();
        List<String> result = new ArrayList<>();
        for (String value : values) {
            if (value == null || value.isBlank() || !seen.add(value)) {
                continue;
            }
            result.add(value);
        }
        return result;
    }

    private List<String> aggregateKitchenSecondaryParts(List<String> values) {
        Map<String, Integer> addonQuantities = new LinkedHashMap<>();
        List<String> orderedKeys = new ArrayList<>();
        Set<String> seenOther = new HashSet<>();

        for (String value : values) {
            KitchenAddonToken addonToken = parseKitchenAddonToken(value);
            if (addonToken != null) {
                String key = "ADDON:" + addonToken.label();
                if (!addonQuantities.containsKey(key)) {
                    orderedKeys.add(key);
                    addonQuantities.put(key, 0);
                }
                addonQuantities.put(key, addonQuantities.get(key) + addonToken.quantity());
                continue;
            }

            if (value == null || value.isBlank() || !seenOther.add(value)) {
                continue;
            }
            orderedKeys.add("RAW:" + value);
        }

        List<String> result = new ArrayList<>();
        for (String key : orderedKeys) {
            if (key.startsWith("ADDON:")) {
                String label = key.substring("ADDON:".length());
                int quantity = addonQuantities.getOrDefault(key, 1);
                result.add(quantity > 1 ? label + "x" + quantity : label);
            } else if (key.startsWith("RAW:")) {
                result.add(key.substring("RAW:".length()));
            }
        }
        return result;
    }

    private KitchenAddonToken parseKitchenAddonToken(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isBlank() || !trimmed.startsWith("+")) {
            return null;
        }
        int quantity = 1;
        String label = trimmed;
        int markerIndex = Math.max(trimmed.lastIndexOf('x'), trimmed.lastIndexOf('*'));
        if (markerIndex > 0 && markerIndex < trimmed.length() - 1) {
            String quantityText = trimmed.substring(markerIndex + 1);
            if (quantityText.chars().allMatch(Character::isDigit)) {
                quantity = Integer.parseInt(quantityText);
                label = trimmed.substring(0, markerIndex);
            }
        }
        return new KitchenAddonToken(label, quantity);
    }

    private String buildKitchenDisplayNameZh(MenuItem menuItem, OrderItem orderItem, PrintingDisplayRuleContext printingRules) {
        if (menuItem.sku == null) return orderItem.item_name_snapshot_zh;
        String configured = printingRules.resolveItemAlias(PrintModuleCode.GRAB, menuItem.sku, null);
        if (configured != null && !configured.isBlank()) {
            return configured;
        }
        return switch (menuItem.sku) {
            case "beef_chow_mein" -> "牛炒";
            case "chicken_chow_mein" -> "鸡炒";
            case "tomato_chow_mein" -> "番炒";
            case "vegetable_chow_mein" -> "素炒";
            case "zha_jiang_noodle" -> "炸";
            case "dan_dan_noodle" -> "担";
            case "cold_noodle_shredded_chicken" -> "鸡凉";
            default -> orderItem.item_name_snapshot_zh;
        };
    }

    private String buildKitchenPrimaryLine(
        MenuItem menuItem,
        List<OrderItemOption> options,
        PrintingDisplayRuleContext printingRules
    ) {
        OrderItemOption sizeOption = findOption(options, OPTION_TYPE_SIZE);
        OrderItemOption noodleOption = findOption(options, OPTION_TYPE_NOODLE_TYPE);
        OrderItemOption spicyOption = findOption(options, OPTION_TYPE_SPICY_LEVEL);
        OrderItemOption soupBaseOption = findOption(options, OPTION_TYPE_SOUP_BASE);
        String sizeCode = mapSizeCode(sizeOption, printingRules);
        String baseCode = mapItemBaseCode(menuItem.sku, printingRules);
        String noodleCode = mapNoodleCode(menuItem.sku, noodleOption, printingRules);
        String spicyCode = mapSpicyCode(spicyOption, printingRules);
        String soupBaseCode = mapSoupBaseCode(menuItem.sku, soupBaseOption, printingRules);

        List<String> inline = new ArrayList<>();
        if (sizeCode != null) {
            inline.add(sizeCode);
        }
        if (baseCode != null) {
            inline.add(baseCode);
        }
        if (soupBaseCode != null) {
            inline.add(soupBaseCode);
        }
        if (noodleCode != null) {
            inline.add(noodleCode);
        }

        String primary = String.join("", inline);
        if (primary.isBlank()) {
            primary = null;
        }
        if (spicyCode != null) {
            primary = (primary == null ? "" : primary) + spicyCode;
        }
        return primary;
    }

    private String mapItemBaseCode(String sku, PrintingDisplayRuleContext printingRules) {
        if (sku == null) return null;
        String configured = printingRules.resolveItemAlias(PrintModuleCode.GRAB, sku, null);
        if (configured != null && !configured.isBlank()) {
            return configured;
        }
        return switch (sku) {
            case "braised_beef_tendon_noodle" -> "红";
            case "pickled_vegetable_beef_noodle" -> "酸";
            case "beef_chow_mein" -> "牛炒";
            case "chicken_chow_mein" -> "鸡炒";
            case "tomato_chow_mein" -> "番炒";
            case "vegetable_chow_mein" -> "素炒";
            case "zha_jiang_noodle" -> "炸";
            case "dan_dan_noodle" -> "担";
            case "cold_noodle_shredded_chicken" -> "鸡凉";
            case "cucumber_salad" -> "黄瓜";
            case "edamame" -> "毛豆";
            case "shredded_potato" -> "土豆";
            case "braised_beef_shank_salad" -> "牛展";
            default -> null;
        };
    }

    private List<String> buildKitchenSecondaryParts(
        OrderItem orderItem,
        List<OrderItemOption> options,
        PrintingDisplayRuleContext printingRules
    ) {
        List<String> parts = new ArrayList<>();
        for (OrderItemOption option : options) {
            if (OPTION_TYPE_ADDON.equals(option.option_type_snapshot)) {
                if (ComboComponentSemanticResolver.isStandaloneSide(option)) {
                    continue;
                }
                String token = KitchenModifierTokenResolver.resolveAddon(option, printingRules);
                if (token != null) {
                    parts.add(token);
                }
                continue;
            }
            if (OPTION_TYPE_REMOVE.equals(option.option_type_snapshot)) {
                if (isOptionGroup(option, "COMBO_SIDE_REMOVE")) {
                    continue;
                }
                String token = KitchenModifierTokenResolver.resolveRemove(option, printingRules);
                if (token != null) {
                    parts.add(token);
                }
            }
        }
        return parts;
    }

    private OrderItemOption findOption(List<OrderItemOption> options, String optionType) {
        for (OrderItemOption option : options) {
            if (optionType.equals(option.option_type_snapshot)) {
                return option;
            }
        }
        return null;
    }

    private String mapSizeCode(OrderItemOption option, PrintingDisplayRuleContext printingRules) {
        String sizeZh = option == null ? null : option.option_name_snapshot_zh;
        if (sizeZh == null || sizeZh.isBlank()) {
            return null;
        }
        String configured = printingRules.resolveDictionaryOutput(
            "SIZE",
            PrintModuleCode.GRAB,
            option.option_code_snapshot,
            option.option_name_snapshot_zh,
            option.option_name_snapshot_en,
            null
        );
        if (configured != null) {
            return configured;
        }
        if (sizeZh.contains("大")) {
            return "大";
        }
        if (sizeZh.contains("小")) {
            return "小";
        }
        return "中";
    }

    private String mapNoodleCode(String sku, OrderItemOption option, PrintingDisplayRuleContext printingRules) {
        String noodleZh = option == null ? null : option.option_name_snapshot_zh;
        if (noodleZh == null || noodleZh.isBlank()) {
            return null;
        }
        String semanticCode = printingRules.resolveSemanticCode(
            "NOODLE_TYPE",
            option.option_code_snapshot,
            option.option_name_snapshot_zh,
            option.option_name_snapshot_en
        );
        if (printingRules.shouldOmit(sku, "NOODLE_TYPE", semanticCode) || isDefaultNoodleType(sku, noodleZh)) {
            return null;
        }
        String configured = printingRules.resolveDictionaryOutput(
            "NOODLE_TYPE",
            PrintModuleCode.GRAB,
            option.option_code_snapshot,
            option.option_name_snapshot_zh,
            option.option_name_snapshot_en,
            null
        );
        if (configured != null) {
            return configured;
        }
        return switch (noodleZh) {
            case "二细" -> "二";
            case "三细" -> "三";
            case "细" -> "细";
            case "毛细" -> "毛";
            case "韭叶" -> "韭";
            case "宽" -> "宽";
            case "大宽" -> "大宽";
            default -> noodleZh;
        };
    }

    private boolean isDefaultNoodleType(String sku, String noodleZh) {
        if (sku == null) return false;
        return switch (sku) {
            case "traditional_beef_noodle",
                 "braised_beef_tendon_noodle",
                 "pickled_vegetable_beef_noodle",
                 "vegetable_noodle",
                 "dan_dan_noodle" -> "三细".equals(noodleZh);
            case "zha_jiang_noodle" -> "韭叶".equals(noodleZh);
            case "cold_noodle_shredded_chicken" -> "细".equals(noodleZh) || "细面".equals(noodleZh);
            default -> false;
        };
    }

    private String mapSpicyCode(OrderItemOption option, PrintingDisplayRuleContext printingRules) {
        return KitchenSpicinessDisplayResolver.resolve(PrintModuleCode.GRAB, option, printingRules);
    }

    private String mapSoupBaseCode(String sku, OrderItemOption option, PrintingDisplayRuleContext printingRules) {
        if (!"vegetable_noodle".equals(sku)) {
            return null;
        }
        String soupBaseZh = option == null ? null : option.option_name_snapshot_zh;
        if (soupBaseZh == null || soupBaseZh.isBlank()) {
            return "素";
        }
        String configured = printingRules.resolveDictionaryOutput(
            "SOUP_BASE",
            PrintModuleCode.GRAB,
            option.option_code_snapshot,
            option.option_name_snapshot_zh,
            option.option_name_snapshot_en,
            null
        );
        if (configured != null) {
            return configured;
        }
        if ("素汤".equals(soupBaseZh)) {
            return "素";
        }
        if ("肉汤".equals(soupBaseZh) || "牛汤".equals(soupBaseZh)) {
            return "素（肉汤）";
        }
        return null;
    }

    private boolean isComboSideKitchenTask(KitchenTask task) {
        return ComboComponentSemanticResolver.isSyntheticSideTask(task);
    }

    private record ComboSideSelection(String code, String labelZh, String labelEn, int quantity, List<String> instructions) {
    }

    private record KitchenAddonToken(String label, int quantity) {
    }

    private List<ComboSideSelection> extractComboSideSelections(
        OrderItem orderItem,
        List<OrderItemOption> options,
        PrintingDisplayRuleContext printingRules
    ) {
        Map<String, ComboSideSelection> selections = new LinkedHashMap<>();
        for (OrderItemOption option : options) {
            StandaloneSide side = ComboComponentSemanticResolver.resolveStandaloneSide(option);
            if (side == null) {
                continue;
            }
            int optionQuantity = option.quantity == null ? 1 : option.quantity;
            int totalQuantity = optionQuantity * (orderItem.quantity == null ? 1 : orderItem.quantity);
            List<String> childInstructions = extractComboSideChildInstructions(option, options, printingRules);
            ComboSideSelection selection = new ComboSideSelection(
                side.code(),
                side.labelZh(),
                side.labelEn(),
                totalQuantity,
                childInstructions
            );
            selections.put(selection.code(), selection);
        }
        return new ArrayList<>(selections.values());
    }

    private List<String> extractComboSideChildInstructions(
        OrderItemOption sideOption,
        List<OrderItemOption> options,
        PrintingDisplayRuleContext printingRules
    ) {
        List<String> instructions = new ArrayList<>();
        for (OrderItemOption option : options) {
            if (!ComboComponentSemanticResolver.isSideRemoval(option)) {
                continue;
            }
            if (sideOption.option_id == null || !sideOption.option_id.equals(option.parent_option_id_snapshot)) {
                continue;
            }
            String token = KitchenModifierTokenResolver.resolveRemove(option, printingRules);
            if (token != null) {
                instructions.add(token);
            }
        }
        return instructions;
    }

    private List<KitchenTask> createComboSideKitchenTasks(
        Order order,
        OrderItem orderItem,
        List<OrderItemOption> options,
        LocalDateTime now,
        PrintingDisplayRuleContext printingRules
    ) {
        List<ComboSideSelection> selections = extractComboSideSelections(orderItem, options, printingRules);
        if (selections.isEmpty()) {
            return List.of();
        }
        Station coldStation = stationRepository.findActiveStationByCodeAndStoreId("COLD", order.store_id);
        if (coldStation == null) {
            throw new BusinessException("Assigned station is not enabled for combo side items. station_code=COLD");
        }

        List<KitchenTask> tasks = new ArrayList<>();
        for (ComboSideSelection selection : selections) {
            KitchenTask kitchenTask = new KitchenTask();
            kitchenTask.order_id = order.id;
            kitchenTask.order_item_id = orderItem.id;
            kitchenTask.store_id = order.store_id;
            kitchenTask.station_code = coldStation.code;
            kitchenTask.item_name_snapshot_zh = selection.labelZh();
            kitchenTask.item_name_snapshot_en = selection.labelEn();
            kitchenTask.special_instructions_snapshot = selection.instructions().isEmpty()
                ? null
                : String.join(" ", selection.instructions());
            kitchenTask.status = KitchenTaskStatus.pending.name();
            kitchenTask.quantity = selection.quantity();
            kitchenTask.priority = ComboComponentSemanticResolver.SYNTHETIC_SIDE_TASK_PRIORITY;
            kitchenTask.created_at = now;
            tasks.add(kitchenTask);
        }
        return tasks;
    }

    private void synchronizeComboSideKitchenTasks(
        Order order,
        OrderItem orderItem,
        List<OrderItemOption> options,
        LocalDateTime now,
        PrintingDisplayRuleContext printingRules
    ) {
        List<KitchenTask> existingTasks = findKitchenTasksByOrderItemId(order.id, orderItem.id).stream()
            .filter(this::isComboSideKitchenTask)
            .toList();
        Map<String, KitchenTask> existingByLabel = new HashMap<>();
        for (KitchenTask task : existingTasks) {
            existingByLabel.put(task.item_name_snapshot_zh, task);
        }

        Map<String, ComboSideSelection> desiredByLabel = new HashMap<>();
        for (ComboSideSelection selection : extractComboSideSelections(orderItem, options, printingRules)) {
            desiredByLabel.put(selection.labelZh(), selection);
        }

        Station coldStation = null;
        if (!desiredByLabel.isEmpty()) {
            coldStation = stationRepository.findActiveStationByCodeAndStoreId("COLD", order.store_id);
            if (coldStation == null) {
                throw new BusinessException("Assigned station is not enabled for combo side items. station_code=COLD");
            }
        }

        for (ComboSideSelection selection : desiredByLabel.values()) {
            KitchenTask task = existingByLabel.get(selection.labelZh());
            if (task == null) {
                task = new KitchenTask();
                task.order_id = order.id;
                task.order_item_id = orderItem.id;
                task.store_id = order.store_id;
                task.created_at = now;
                task.priority = ComboComponentSemanticResolver.SYNTHETIC_SIDE_TASK_PRIORITY;
            }
            if (KitchenTaskStatus.cancelled.name().equals(task.status)
                || KitchenTaskStatus.ready_for_pickup.name().equals(task.status)
                || KitchenTaskStatus.served.name().equals(task.status)) {
                task.status = KitchenTaskStatus.pending.name();
                task.cancelled_at = null;
                task.started_at = null;
                task.completed_at = null;
                task.served_at = null;
            }
            task.station_code = coldStation.code;
            task.item_name_snapshot_zh = selection.labelZh();
            task.item_name_snapshot_en = selection.labelEn();
            task.special_instructions_snapshot = selection.instructions().isEmpty()
                ? null
                : String.join(" ", selection.instructions());
            task.quantity = selection.quantity();
            kitchenTaskRepository.save(task);
        }

        for (KitchenTask task : existingTasks) {
            if (desiredByLabel.containsKey(task.item_name_snapshot_zh)) {
                continue;
            }
            if (KitchenTaskStatus.served.name().equals(task.status)) {
                continue;
            }
            task.status = KitchenTaskStatus.cancelled.name();
            task.cancelled_at = now;
            kitchenTaskRepository.save(task);
        }
    }

    private boolean isComboSideOption(MenuItemOption option) {
        if (option.option_group != null && "COMBO_SIDE".equalsIgnoreCase(option.option_group)) {
            return true;
        }
        String code = resolveComboSideSku(option.option_code, option.name_zh);
        return code != null;
    }

    private boolean isRemoveMenuOption(MenuItemOption option) {
        if (option.option_group != null && "REMOVE".equalsIgnoreCase(option.option_group)) {
            return true;
        }
        return option.option_group == null
            && option.option_type != null
            && OPTION_TYPE_REMOVE.equalsIgnoreCase(option.option_type);
    }

    private String resolveComboSideSku(String optionCode, String nameZh) {
        if (optionCode != null && !optionCode.isBlank()) {
            String code = optionCode.trim().toLowerCase();
            if (code.contains("combo_shredded_potato")) {
                return "shredded_potato";
            }
            if (code.contains("combo_cucumber_salad")) {
                return "cucumber_salad";
            }
            if (code.contains("combo_edamame")) {
                return "edamame";
            }
            return switch (code) {
                case "edamame" -> "edamame";
                case "shredded_potato" -> "shredded_potato";
                case "cucumber_salad" -> "cucumber_salad";
                default -> null;
            };
        }
        // Legacy fallback for older menu option metadata.
        return switch (nameZh == null ? "" : nameZh.trim()) {
            case "套餐毛豆" -> "edamame";
            case "套餐土豆丝" -> "shredded_potato";
            case "套餐拌黄瓜" -> "cucumber_salad";
            default -> null;
        };
    }

    private boolean isOptionGroup(OrderItemOption option, String group) {
        return option.option_group_snapshot != null && group.equalsIgnoreCase(option.option_group_snapshot);
    }

    private List<CreateOrderItemRequest> normalizeItemRequests(List<CreateOrderItemRequest> requests) {
        return requests == null ? List.of() : requests;
    }

    private List<CreateOrderItemOptionRequest> normalizeOptionRequests(List<CreateOrderItemOptionRequest> requests) {
        return requests == null ? List.of() : requests;
    }

    private Map<Long, List<OrderItemOption>> groupOptionsByOrderItemId(List<OrderItemOption> orderItemOptions) {
        Map<Long, List<OrderItemOption>> optionsByOrderItemId = new HashMap<>();
        for (OrderItemOption orderItemOption : orderItemOptions) {
            optionsByOrderItemId.computeIfAbsent(orderItemOption.order_item_id, key -> new ArrayList<>())
                .add(orderItemOption);
        }
        return optionsByOrderItemId;
    }

    private Set<String> normalizeStatuses(List<String> statuses) {
        if (statuses == null || statuses.isEmpty()) {
            return ACTIVE_ORDER_STATUSES;
        }
        Set<String> normalized = new HashSet<>();
        for (String status : statuses) {
            if (status == null || status.isBlank()) {
                continue;
            }
            normalized.add(status);
        }
        if (normalized.contains("all")) {
            return Set.of(
                ORDER_STATUS_SUBMITTED,
                ORDER_STATUS_PREPARING,
                ORDER_STATUS_READY,
                ORDER_STATUS_COMPLETED,
                ORDER_STATUS_CANCELLED
            );
        }
        return normalized.isEmpty() ? ACTIVE_ORDER_STATUSES : normalized;
    }

    private Set<String> normalizeHistoryStatuses(List<String> statuses) {
        if (statuses == null || statuses.isEmpty()) {
            return DEFAULT_HISTORY_ORDER_STATUSES;
        }
        Set<String> normalized = new HashSet<>();
        for (String status : statuses) {
            if (status == null || status.isBlank()) {
                continue;
            }
            normalized.add(status);
        }
        if (normalized.contains("all")) {
            return Set.of(
                ORDER_STATUS_SUBMITTED,
                ORDER_STATUS_PREPARING,
                ORDER_STATUS_READY,
                ORDER_STATUS_COMPLETED,
                ORDER_STATUS_CANCELLED
            );
        }
        return normalized.isEmpty() ? DEFAULT_HISTORY_ORDER_STATUSES : normalized;
    }

    private int normalizeHistoryLimit(Integer limit) {
        if (limit == null || limit < 1) {
            return DEFAULT_FRONTDESK_HISTORY_LIMIT;
        }
        return limit;
    }

    private boolean matchesOrderType(Order order, String orderType) {
        return orderType == null || orderType.isBlank() || orderType.equals(order.order_type);
    }

    private boolean matchesExact(String actual, String filter) {
        if (filter == null || filter.isBlank()) {
            return true;
        }
        return actual != null && actual.equalsIgnoreCase(filter.trim());
    }

    private boolean matchesKeyword(Order order, String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return true;
        }
        String normalizedKeyword = keyword.trim().toLowerCase();
        return containsIgnoreCase(order.order_no, normalizedKeyword)
            || containsIgnoreCase(order.table_no, normalizedKeyword)
            || containsIgnoreCase(order.pickup_no, normalizedKeyword);
    }

    private boolean containsIgnoreCase(String value, String normalizedNeedle) {
        return value != null && value.toLowerCase().contains(normalizedNeedle);
    }

    private boolean isKitchenReadyOrHigher(String status) {
        return KitchenTaskStatus.ready_for_pickup.name().equals(status)
            || KitchenTaskStatus.served.name().equals(status);
    }

    private boolean isBeverageReadyOrHigher(String status) {
        return BEVERAGE_STATUS_READY.equals(status) || BEVERAGE_STATUS_SERVED.equals(status);
    }

    private boolean isBeveragePending(String status) {
        return BEVERAGE_STATUS_PENDING.equals(status) || BEVERAGE_STATUS_PREPARING.equals(status);
    }

    private Comparator<Order> resolveOrderComparator(String sortBy) {
        Comparator<Order> comparator;
        if ("updated_at".equals(sortBy)) {
            comparator = Comparator.comparing(order -> order.updated_at, Comparator.nullsLast(Comparator.naturalOrder()));
        } else {
            comparator = Comparator.comparing(order -> order.submitted_at, Comparator.nullsLast(Comparator.naturalOrder()));
        }
        return comparator.reversed().thenComparing(order -> order.id, Comparator.reverseOrder());
    }

    private Comparator<Order> resolveFrontdeskBoardComparator() {
        return Comparator.comparing(
                (Order order) -> order.submitted_at == null ? order.updated_at : order.submitted_at,
                Comparator.nullsLast(Comparator.naturalOrder())
            )
            .reversed()
            .thenComparing(order -> order.updated_at, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(order -> order.id, Comparator.reverseOrder());
    }

    private Comparator<Order> resolveFrontdeskHistoryComparator() {
        return Comparator.comparing(this::resolveFrontdeskHistoryTimestamp, Comparator.nullsLast(Comparator.naturalOrder()))
            .reversed()
            .thenComparing(order -> order.id, Comparator.reverseOrder());
    }

    private LocalDateTime resolveFrontdeskHistoryTimestamp(Order order) {
        if (ORDER_STATUS_COMPLETED.equals(order.status)) {
            return order.completed_at == null ? order.updated_at : order.completed_at;
        }
        if (ORDER_STATUS_CANCELLED.equals(order.status)) {
            return order.updated_at;
        }
        if (ORDER_STATUS_PICKED_UP.equals(order.status)) {
            return order.updated_at;
        }
        return order.updated_at;
    }

    private void publishOrderEvent(
        String eventType,
        Order order,
        Long orderItemId,
        String taskStatus,
        String beverageStatus
    ) {
        RealtimeUpdateMessage message = new RealtimeUpdateMessage();
        message.event_type = eventType;
        message.store_id = order.store_id;
        message.order_id = order.id;
        message.order_item_id = orderItemId;
        message.order_status = order.status;
        message.task_status = taskStatus;
        message.beverage_status = beverageStatus;
        message.is_modified_after_submit = Boolean.TRUE.equals(order.is_modified_after_submit);
        message.happened_at = LocalDateTime.now();
        realtimeEventPublisher.publish(message, List.of(
            RealtimeTopics.FRONTDESK_ORDERS,
            RealtimeTopics.FRONTDESK_BEVERAGES,
            RealtimeTopics.KDS_NOODLE,
            RealtimeTopics.KDS_HOT_KITCHEN,
            RealtimeTopics.KDS_PASS,
            RealtimeTopics.KDS_SERVING_SHELF,
            RealtimeTopics.HISTORY
        ));
    }

    private String generateOrderNo() {
        return "ORD-" + DateTimeFormatter.ofPattern("yyyyMMddHHmmss").format(LocalDateTime.now()) + "-"
            + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }
}
