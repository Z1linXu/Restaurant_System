package com.restaurant.system.allo.combo;

import java.math.BigDecimal;

/** Immutable package identity and price shared by the actual items in one sold combo. */
public record FixedComboSnapshot(
    String group_id, Long id, Long revision, String group_code,
    String name, String name_zh, String name_fr, BigDecimal price, int position
) {
    public String displayName(String language) {
        if ("zh-CN".equals(language) && name_zh != null && !name_zh.isBlank()) return name_zh;
        if ("fr-CA".equals(language) && name_fr != null && !name_fr.isBlank()) return name_fr;
        return name;
    }
}
