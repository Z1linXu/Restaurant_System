package com.restaurant.system.order.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record OrderReconciliationRequest(
    @NotNull @Positive Long store_id,
    @NotEmpty @Size(max = 200) List<@NotNull @Positive Long> order_ids
) {}
