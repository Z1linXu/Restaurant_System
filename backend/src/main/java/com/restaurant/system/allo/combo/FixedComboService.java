package com.restaurant.system.allo.combo;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FixedComboService {
    private static final List<String> GROUP_ORDER = List.of("APPETIZERS", "MAIN_COURSES", "DESSERTS", "DRINKS");
    private static final Set<String> ORDER_TYPES = Set.of("dine_in", "pickup", "takeout");
    private static final BigDecimal MAX_PRICE = new BigDecimal("9999999999.99");
    private static final TypeReference<List<Group>> GROUP_TYPE = new TypeReference<>() {};
    private static final String SELECT = """
        SELECT id, name, name_zh, name_fr, price, enabled, sort_order, revision, selection_groups
        FROM allo_fixed_combos WHERE store_id = ?
        """;

    public record Group(String group_code, Integer quantity, List<Long> category_ids, List<Long> item_ids) {}
    public record Config(Long id, String name, String name_zh, String name_fr, BigDecimal price, boolean enabled,
                         int sort_order, Long revision, List<Group> groups) {}
    public record Changes(String name, String name_zh, String name_fr, BigDecimal price, Boolean enabled,
                          Integer sort_order, Long revision, List<Group> groups) {}

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final AlloProductionPrintingPolicy policy;
    private final MenuCategoryRepository menuCategories;
    private final MenuItemRepository menuItems;

    public FixedComboService(JdbcTemplate jdbc, ObjectMapper json, AlloProductionPrintingPolicy policy,
                             MenuCategoryRepository menuCategories, MenuItemRepository menuItems) {
        this.jdbc = jdbc;
        this.json = json;
        this.policy = policy;
        this.menuCategories = menuCategories;
        this.menuItems = menuItems;
    }

    @Transactional(readOnly = true)
    public List<Config> list(Long storeId, boolean manage) {
        requireEnabled(storeId);
        String query = SELECT + (manage ? "" : " AND enabled") + " ORDER BY sort_order, id";
        return jdbc.query(query, this::read, storeId);
    }

    @Transactional
    public Config create(Long storeId, Changes changes) {
        requireEnabled(storeId);
        Config config = normalize(storeId, changes);
        Long id = jdbc.queryForObject("""
            INSERT INTO allo_fixed_combos (store_id, name, name_zh, name_fr, price, enabled, sort_order, selection_groups)
            VALUES (?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb)) RETURNING id
            """, Long.class, storeId, config.name(), config.name_zh(), config.name_fr(), config.price(), config.enabled(),
            config.sort_order(), writeGroups(config.groups()));
        return requireConfig(storeId, id);
    }

    @Transactional
    public Config update(Long storeId, Long id, Changes changes) {
        requireEnabled(storeId);
        Config current = requireConfig(storeId, id);
        if (changes == null || !Objects.equals(current.revision(), changes.revision())) {
            throw stale();
        }
        Config config = normalize(storeId, changes);
        int modified = jdbc.update("""
            UPDATE allo_fixed_combos
            SET name = ?, name_zh = ?, name_fr = ?, price = ?, enabled = ?, sort_order = ?,
                selection_groups = CAST(? AS jsonb), revision = revision + 1
            WHERE id = ? AND store_id = ? AND revision = ?
            """, config.name(), config.name_zh(), config.name_fr(), config.price(), config.enabled(), config.sort_order(),
            writeGroups(config.groups()), id, storeId, current.revision());
        if (modified != 1) {
            throw stale();
        }
        return requireConfig(storeId, id);
    }

    @Transactional(readOnly = true)
    public Config resolve(Order order, Long comboId, Long expectedRevision, List<CreateOrderItemRequest> components) {
        requireEnabled(order.store_id);
        if (order.kitchenMirror() || order.external_source != null || order.order_type == null
                || !ORDER_TYPES.contains(order.order_type)) {
            throw new BusinessException("Fixed-price combos require an in-store dine-in or takeout order");
        }
        Config config = requireConfig(order.store_id, comboId);
        if (!config.enabled() || !Objects.equals(config.revision(), expectedRevision)) {
            throw stale();
        }
        if (components == null || components.size() != config.groups().stream().mapToLong(Group::quantity).sum()) {
            throw invalidSelections();
        }

        Map<String, Group> groups = config.groups().stream().collect(Collectors.toMap(Group::group_code, Function.identity()));
        Set<Long> itemIds = new LinkedHashSet<>();
        for (CreateOrderItemRequest component : components) {
            if (component == null || component.menu_item_id == null || !Integer.valueOf(1).equals(component.quantity)
                    || !groups.containsKey(component.group_code) || component.fixed_combo_id != null
                    || component.fixed_combo_revision != null
                    || component.fixed_combo_components != null && !component.fixed_combo_components.isEmpty()
                    || component.combo_group_no != null || component.combo_role != null
                    || component.external_kitchen_snapshot != null) {
                throw invalidSelections();
            }
            itemIds.add(component.menu_item_id);
        }
        Map<Long, MenuItem> items = itemsById(itemIds);
        Map<Long, MenuCategory> categories = categoriesById(order.store_id);
        Map<String, Integer> counts = new HashMap<>();
        for (CreateOrderItemRequest component : components) {
            Group group = groups.get(component.group_code);
            MenuItem item = items.get(component.menu_item_id);
            if (!availableItem(order.store_id, item, categories)
                    || !group.category_ids().contains(item.category_id) && !group.item_ids().contains(item.id)) {
                throw invalidSelections();
            }
            if (counts.merge(group.group_code(), 1, Integer::sum) > group.quantity()) {
                throw invalidSelections();
            }
        }
        return config;
    }

    private Config normalize(Long storeId, Changes changes) {
        if (changes == null || changes.price() == null || changes.price().signum() < 0
                || changes.price().compareTo(MAX_PRICE) > 0 || changes.price().stripTrailingZeros().scale() > 2
                || changes.enabled() == null || changes.sort_order() == null
                || changes.groups() == null || changes.groups().isEmpty()) {
            throw new BusinessException("Fixed-price combo needs a valid price, state, sort order and selection groups");
        }
        Map<Long, MenuCategory> categories = categoriesById(storeId);
        Map<String, Group> groups = new HashMap<>();
        for (Group group : changes.groups()) {
            if (group == null || group.group_code() == null || !GROUP_ORDER.contains(group.group_code())
                    || group.quantity() == null || group.quantity() < 1 || groups.containsKey(group.group_code())) {
                throw new BusinessException("Invalid fixed-price combo selection group");
            }
            List<Long> categoryIds = normalizedIds(group.category_ids());
            List<Long> itemIds = normalizedIds(group.item_ids());
            if (categoryIds.isEmpty() && itemIds.isEmpty()) {
                throw new BusinessException("Each fixed-price combo group needs menu categories or items");
            }
            if (categoryIds.stream().anyMatch(id -> !eligibleCategory(categories.get(id)))) {
                throw new BusinessException("Fixed-price combo category is unavailable for this store");
            }
            Map<Long, MenuItem> items = itemsById(itemIds);
            if (itemIds.stream().anyMatch(id -> !eligibleItem(storeId, items.get(id), categories))) {
                throw new BusinessException("Fixed-price combo item is unavailable for this store");
            }
            groups.put(group.group_code(), new Group(group.group_code(), group.quantity(), categoryIds, itemIds));
        }
        String name = normalizedName(changes.name(), true);
        String nameZh = normalizedName(changes.name_zh(), false);
        String nameFr = normalizedName(changes.name_fr(), false);
        List<Group> ordered = GROUP_ORDER.stream().map(groups::get).filter(Objects::nonNull).toList();
        return new Config(null, name, nameZh, nameFr, changes.price().setScale(2), changes.enabled(),
            changes.sort_order(), changes.revision(), ordered);
    }

    private Map<Long, MenuCategory> categoriesById(Long storeId) {
        return menuCategories.findAllByStoreIdOrderByIdAsc(storeId).stream()
            .collect(Collectors.toMap(category -> category.id, Function.identity()));
    }

    private Map<Long, MenuItem> itemsById(Iterable<Long> ids) {
        return menuItems.findAllById(ids).stream().collect(Collectors.toMap(item -> item.id, Function.identity()));
    }

    private boolean eligibleCategory(MenuCategory category) {
        return category != null && !"CATEGORY_ADD_ON".equals(category.code);
    }

    private boolean eligibleItem(Long storeId, MenuItem item, Map<Long, MenuCategory> categories) {
        return item != null && Objects.equals(storeId, item.store_id)
            && (item.refill_category_code == null || item.refill_category_code.isBlank())
            && !"ADD_ON".equalsIgnoreCase(item.item_type) && !"ADDON".equalsIgnoreCase(item.item_type)
            && eligibleCategory(categories.get(item.category_id));
    }

    private boolean availableItem(Long storeId, MenuItem item, Map<Long, MenuCategory> categories) {
        return eligibleItem(storeId, item, categories) && Boolean.TRUE.equals(item.is_active)
            && !Boolean.TRUE.equals(item.is_sold_out) && Boolean.TRUE.equals(categories.get(item.category_id).is_active);
    }

    private Config requireConfig(Long storeId, Long id) {
        return jdbc.query(SELECT + " AND id = ?", this::read, storeId, id).stream().findFirst()
            .orElseThrow(() -> new OrderSubmissionException("FIXED_COMBO_NOT_FOUND", HttpStatus.NOT_FOUND,
                "Fixed-price combo is unavailable for this store"));
    }

    private void requireEnabled(Long storeId) {
        if (!policy.allowsPadDirect(storeId)) {
            throw new OrderSubmissionException("FIXED_COMBO_NOT_ENABLED", HttpStatus.NOT_FOUND,
                "Fixed-price combos are unavailable for this store");
        }
    }

    private static OrderSubmissionException stale() {
        return new OrderSubmissionException("FIXED_COMBO_CHANGED", HttpStatus.CONFLICT,
            "Refresh the menu and review the current fixed-price combo");
    }

    private static OrderSubmissionException invalidSelections() {
        return new OrderSubmissionException("FIXED_COMBO_SELECTION_INVALID", HttpStatus.BAD_REQUEST,
            "Choose the required number of available items in each fixed-price combo group");
    }

    private static List<Long> normalizedIds(List<Long> ids) {
        if (ids == null) return List.of();
        List<Long> result = new ArrayList<>();
        for (Long id : ids) {
            if (id == null || id < 1) {
                throw new BusinessException("Invalid fixed-price combo catalog id");
            }
            result.add(id);
        }
        return result.stream().distinct().sorted().toList();
    }

    private static String normalizedName(String name, boolean required) {
        String value = name == null ? "" : name.trim();
        if (value.length() > 120 || required && value.isBlank()) {
            throw new BusinessException("Fixed-price combo name is missing or too long");
        }
        return value.isBlank() ? null : value;
    }

    private Config read(ResultSet row, int rowNumber) throws SQLException {
        try {
            return new Config(row.getLong("id"), row.getString("name"), row.getString("name_zh"), row.getString("name_fr"),
                row.getBigDecimal("price"), row.getBoolean("enabled"), row.getInt("sort_order"), row.getLong("revision"),
                json.readValue(row.getString("selection_groups"), GROUP_TYPE));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid stored fixed-price combo groups", e);
        }
    }

    private String writeGroups(List<Group> groups) {
        try {
            return json.writeValueAsString(groups);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot store fixed-price combo groups", e);
        }
    }
}
