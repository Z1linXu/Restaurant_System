package com.restaurant.system.allo;

import com.restaurant.system.order.entity.OrderItem;
import com.restaurant.system.order.entity.OrderItemOption;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Financial quantity remains the number sold. The kitchen receives every configured serving. */
public final class AlloPromotions {
    private AlloPromotions() {}

    public static int preparationQuantity(OrderItem item) {
        return Math.multiplyExact(item.quantity, Boolean.TRUE.equals(item.bogo) ? 2 : 1);
    }

    public static boolean isAddon(OrderItemOption option) {
        return "addon".equalsIgnoreCase(option.option_type_snapshot)
            || "ADD_ON".equals(option.option_group_snapshot);
    }

    public static BigDecimal chargedOptionPrice(OrderItem item, OrderItemOption option) {
        if (option.price_delta == null || item.fixedCombo != null && !isAddon(option)) {
            return BigDecimal.ZERO;
        }
        return option.price_delta;
    }

    public static int optionChargeMultiplier(OrderItem item, OrderItemOption option) {
        return Boolean.TRUE.equals(item.bogo) && isAddon(option)
            && chargedOptionPrice(item, option).signum() > 0 ? 2 : 1;
    }

    public static BigDecimal lineAmount(OrderItem item, List<OrderItemOption> options) {
        BigDecimal configuredPrice = item.unit_price == null ? BigDecimal.ZERO : item.unit_price;
        for (OrderItemOption option : options) {
            configuredPrice = configuredPrice.add(chargedOptionPrice(item, option)
                .multiply(BigDecimal.valueOf(option.quantity))
                .multiply(BigDecimal.valueOf(optionChargeMultiplier(item, option))));
        }
        return configuredPrice.multiply(BigDecimal.valueOf(item.quantity));
    }

    /** Allocate whole cents to components for reporting and independent adjustments. */
    public static BigDecimal allocatedComboPrice(BigDecimal price, int count, int position) {
        long cents = price.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();
        return BigDecimal.valueOf(cents / count + (position < cents % count ? 1L : 0L), 2);
    }
}
