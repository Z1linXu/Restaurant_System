package com.restaurant.system.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

public class CreateOrderItemRequest {

    // Only accepted by the internal Kitchen Mirror path; ordinary POS rejects this field.
    public ExternalKitchenSnapshot external_kitchen_snapshot;

    public Long menu_item_id;

    public Boolean bogo;
    public Long fixed_combo_id;
    public Long fixed_combo_revision;
    public String group_code;

    @Valid
    public List<@NotNull CreateOrderItemRequest> fixed_combo_components;

    @AssertTrue(message = "Choose a menu item or a fixed-price combo")
    @com.fasterxml.jackson.annotation.JsonIgnore
    public boolean isItemIdentityPresent() {
        return (menu_item_id != null) != (fixed_combo_id != null);
    }

    public String item_name_snapshot_zh;

    public String item_name_snapshot_en;
    public String item_name_snapshot_fr;

    public BigDecimal unit_price_snapshot;

    public String category_code_snapshot;

    public Long station_id_snapshot;

    public String item_sku_snapshot;

    public String item_type_snapshot;

    @NotNull
    @Min(1)
    public Integer quantity;

    public Integer combo_group_no;

    public String combo_role;

    public String notes;

    @Valid
    public List<CreateOrderItemOptionRequest> options = new ArrayList<>();
}
