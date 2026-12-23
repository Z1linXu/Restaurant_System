package com.restaurant.system.printing.renderer;

import com.restaurant.system.allo.AlloMoney;
import com.restaurant.system.allo.AlloPromotions;
import com.restaurant.system.common.pricing.TaxCalculator;
import com.restaurant.system.order.entity.Order;
import com.restaurant.system.order.entity.OrderItem;
import com.restaurant.system.order.entity.OrderItemOption;
import com.restaurant.system.printing.PrintModuleCode;
import com.restaurant.system.printing.dto.PrintRenderRequest;
import com.restaurant.system.printing.dto.ReceiptPresentation;
import com.restaurant.system.common.exception.BusinessException;
import com.restaurant.system.printing.rules.PrintingDisplayRuleContext;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

@Component
public class FrontdeskReceiptRenderer implements ReceiptRenderer {

    private static final String COMBO_ROLE_MAIN = "main";
    private static final String COMBO_ROLE_SIDE = "combo_side";
    private static final String COMBO_ROLE_EGG = "combo_egg";
    private static final String OPTION_TYPE_ADDON = "addon";
    private static final String OPTION_TYPE_NOODLE_TYPE = "noodle_type";
    private static final String OPTION_TYPE_SIZE = "size";
    private static final String OPTION_TYPE_SPICY_LEVEL = "spicy_level";
    private static final String OPTION_GROUP_COMBO = "COMBO";
    private static final String OPTION_GROUP_COMBO_EGG = "COMBO_EGG";
    private static final String OPTION_GROUP_COMBO_SIDE = "COMBO_SIDE";
    private static final String OPTION_GROUP_COMBO_SIDE_REMOVE = "COMBO_SIDE_REMOVE";
    private static final String SOUP_NOODLE_CATEGORY = "SOUP_NOODLE";
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Override
    public String getModuleCode() {
        return PrintModuleCode.FRONTDESK_RECEIPT;
    }

    @Override
    public String render(PrintRenderRequest request) {
        com.restaurant.system.allo.AlloReceiptSupport.merge(request);
        Order order = request.order;
        ReceiptPresentation presentation = request.receipt_context;
        if (presentation != null) presentation.requireValid();
        PrintingDisplayRuleContext printingRules = request.printing_rules;
        Map<Long, List<OrderItemOption>> optionsByItemId = (request.order_item_options == null ? List.<OrderItemOption>of() : request.order_item_options).stream()
            .collect(Collectors.groupingBy(option -> option.order_item_id));
        boolean updateTicket = Boolean.TRUE.equals(request.is_update_ticket);
        List<OrderItem> allItems = request.order_items == null ? List.of() : request.order_items.stream()
            .filter(item -> presentation == null || presentation.includesItem(item.id))
            .filter(item -> !"cancelled".equals(item.status))
            .sorted(Comparator.comparing(item -> item.id))
            .toList();

        if (presentation != null && !updateTicket && (presentation.subtotal == null || presentation.total == null)) {
            throw new BusinessException("RECEIPT_FROZEN_TOTALS_REQUIRED");
        }
        BigDecimal subtotal = updateTicket ? calculateItemsSubtotal(allItems)
            : safeMoney(presentation == null ? order.subtotal_amount : presentation.subtotal);
        boolean frozenUpdate = updateTicket && presentation != null && presentation.hasFrozenUpdateAmounts();
        if (frozenUpdate && subtotal.compareTo(presentation.update_subtotal) != 0) {
            throw new BusinessException("RECEIPT_UPDATE_SUBTOTAL_MISMATCH");
        }
        BigDecimal total = frozenUpdate ? presentation.update_total
            : updateTicket ? TaxCalculator.calculateTotal(subtotal)
            : safeMoney(presentation == null ? order.total_amount : presentation.total);
        BigDecimal discount = request.allo_current
            ? safeMoney(updateTicket ? presentation == null ? null : presentation.update_discount : presentation == null ? order.discount_amount : presentation.discount) : BigDecimal.ZERO;
        BigDecimal tax = updateTicket && !frozenUpdate ? TaxCalculator.calculateTax(subtotal)
            : total.subtract(subtotal.subtract(discount)).setScale(2, RoundingMode.HALF_UP);

        StringBuilder builder = new StringBuilder();
        if (PrintTableDisplayFormatter.isDineIn(order)) {
            builder.append(presentation == null ? PrintTableDisplayFormatter.formatDineInHeader(order, updateTicket)
                : presentedDineInHeader(order, updateTicket, presentation)).append("\n");
        } else {
            ExternalOrderReceiptHeader.append(builder, request.order);
            if (!ExternalOrderReceiptHeader.isPresent(order)) appendLargeLine(builder, presentation == null
                ? resolveLargeDisplayLabel(order) : presentedDisplayLabel(order, presentation));
            if (updateTicket) {
                appendLargeLine(builder, presentation == null ? "UPDATED" : presentation.label("updated"));
                appendSizedLine(builder, presentation == null ? "Added items only" : presentation.label("added_only"));
            }
        }
        if (presentation != null && presentation.restaurant_name != null && !presentation.restaurant_name.isBlank()) {
            appendSizedLine(builder, presentation.restaurant_name);
        }
        if ("pickup".equalsIgnoreCase(order.order_type) || "takeout".equalsIgnoreCase(order.order_type)) {
            appendSizedLine(builder, presentation == null ? "Order Type: Takeout"
                : presentation.label("order_type") + ": " + presentation.label("takeout"));
        }
        appendSizedLine(builder, "--------------------------------");

        Map<Integer, List<OrderItem>> comboSideItemsByGroup = allItems.stream()
            .filter(item -> COMBO_ROLE_SIDE.equals(item.combo_role))
            .filter(item -> item.combo_group_no != null)
            .collect(Collectors.groupingBy(item -> item.combo_group_no));

        List<OrderItem> items = allItems.stream()
            .filter(item -> shouldDisplayItem(item, optionsByItemId.getOrDefault(item.id, List.of())))
            .toList();

        Map<String, List<OrderItem>> packages = items.stream()
            .filter(item -> item.fixedCombo != null)
            .collect(Collectors.groupingBy(item -> item.fixedCombo.group_id()));
        Set<String> displayedPackages = new HashSet<>();
        for (OrderItem item : items) {
            List<OrderItemOption> options = optionsByItemId.getOrDefault(item.id, List.of());
            if (request.allo_current && item.fixedCombo != null) {
                if (displayedPackages.add(item.fixedCombo.group_id())) {
                    List<OrderItem> members = packages.get(item.fixedCombo.group_id());
                    BigDecimal base = members.stream().map(member -> safeMoney(member.unit_price))
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                    appendSizedLine(builder, item.fixedCombo.displayName(presentation == null ? null : presentation.language)
                        + " " + formatMoney(base));
                    for (OrderItem member : members) {
                        appendPromotionItem(builder, member, optionsByItemId.getOrDefault(member.id, List.of()),
                            presentation, true);
                    }
                    builder.append("\n");
                }
                continue;
            }
            if (request.allo_current && (Boolean.TRUE.equals(item.bogo) || item.half_discount_amount != null)) {
                appendPromotionItem(builder, item, options, presentation, false);
                builder.append("\n");
                continue;
            }
            int displayCount = Math.max(1, item.quantity == null ? 1 : item.quantity);
            for (int copy = 0; copy < (request.allo_current ? 1 : displayCount); copy += 1) {
                if (presentation != null) {
                    appendSizedLine(builder, (request.allo_current ? displayCount : 1) + " x " + presentation.itemName(item));
                    for (OrderItemOption option : options) {
                        if (option.quantity != null && option.quantity <= 0) continue;
                        appendSizedLine(builder, presentation.optionName(option) + " x"
                            + com.restaurant.system.allo.AlloMoney.printedOptionQuantity(option, request.allo_current ? displayCount : 1));
                    }
                    if (item.notes != null && !item.notes.isBlank()) {
                        appendSizedLine(builder, presentation.label("notes") + ": " + item.notes);
                    }
                    appendSizedLine(builder, request.allo_current ? formatMoney(item.line_amount) : formatSingleItemMoney(item, copy));
                    builder.append("\n");
                    continue;
                }
                appendSizedLine(builder, buildItemLine(item, options, request.allo_current ? displayCount : 1, printingRules));
                String noodleType = resolveNoodleTypeLabel(options);
                if (noodleType != null) {
                    appendSizedLine(builder, noodleType);
                }
                String soupBase = resolveSoupBaseLabel(item, options, printingRules);
                if (soupBase != null) {
                    appendSizedLine(builder, "汤底：" + soupBase);
                }
                String spicyLevel = resolveSpicyLevelLabel(options, printingRules);
                if (spicyLevel != null) {
                    appendSizedLine(builder, "辣度: " + spicyLevel);
                }
                List<String> chargeableLines = resolveChargeableOptionLines(options);
                for (String chargeableLine : chargeableLines) {
                    appendSizedLine(builder, chargeableLine);
                }
                for (String comboSideLine : resolveComboSideLines(
                    item,
                    options,
                    comboSideItemsByGroup.getOrDefault(item.combo_group_no, List.of()),
                    optionsByItemId,
                    printingRules
                )) {
                    appendSizedLine(builder, comboSideLine);
                }
                String itemNote = resolveItemNote(item);
                if (itemNote != null) {
                    appendSizedLine(builder, "备注：" + itemNote);
                }
                appendSizedLine(builder, request.allo_current ? formatMoney(item.line_amount) : formatSingleItemMoney(item, copy));
                builder.append("\n");
            }
        }

        appendSizedLine(builder, "--------------------------------");
        appendSizedLine(builder, (presentation == null ? "Subtotal" : presentation.label("subtotal")) + ": " + formatMoney(subtotal));
        if (request.allo_current) {
            appendSizedLine(builder, "Discount: " + formatMoney(discount));
            appendSizedLine(builder, "Net Sales: " + formatMoney(subtotal.subtract(discount)));
        }
        appendSizedLine(builder, (presentation == null ? "Tax" : presentation.label(frozenUpdate ? "update_tax" : "tax")) + " (" + TaxCalculator.TAX_RATE_LABEL + "): " + formatMoney(tax));
        appendSizedLine(builder, (presentation == null ? "Total" : presentation.label("total")) + ": " + formatMoney(total));
        if (request.allo_current && !updateTicket && request.allo_cash_received != null
                && request.allo_cash_rounding != null && AlloMoney.cashTotal(total).compareTo(request.allo_cash_received)==0) {
            appendSizedLine(builder, "Cash rounding: " + formatMoney(request.allo_cash_received.subtract(total)));
            appendSizedLine(builder, "Cash paid: " + formatMoney(request.allo_cash_received));
        }
        appendSizedLine(builder, "--------------------------------");
        if (order.submitted_at != null) {
            appendSizedLine(builder, (presentation == null ? "Submitted" : presentation.label("submitted")) + ": " + order.submitted_at.format(TIME_FORMATTER));
        } else if (request.happened_at != null) {
            appendSizedLine(builder, (presentation == null ? "Printed" : presentation.label("printed")) + ": " + request.happened_at.format(TIME_FORMATTER));
        } else if (order.created_at != null) {
            appendSizedLine(builder, (presentation == null ? "Created" : presentation.label("created")) + ": " + order.created_at.format(TIME_FORMATTER));
        }
        builder.append("\n");
        return builder.toString();
    }

    private void appendPromotionItem(StringBuilder builder, OrderItem item, List<OrderItemOption> options,
            ReceiptPresentation presentation, boolean partOfCombo) {
        String name = presentation == null ? firstPresent(item.item_name_snapshot_zh, item.item_name_snapshot_en)
            : presentation.itemName(item);
        boolean bogo = Boolean.TRUE.equals(item.bogo);
        String line = item.quantity + " x " + name;
        if (!partOfCombo && bogo) {
            line += " " + formatMoney(safeMoney(item.unit_price).multiply(BigDecimal.valueOf(item.quantity)));
        }
        appendSizedLine(builder, line);
        if (bogo) {
            String free = presentation == null ? "free" : switch (presentation.language) {
                case "zh-CN" -> "赠送";
                case "fr-CA" -> "offert";
                default -> "free";
            };
            appendSizedLine(builder, "BOGO " + item.quantity + " x " + free + " " + formatMoney(BigDecimal.ZERO));
        }
        for (OrderItemOption option : options) {
            if (option.quantity != null && option.quantity <= 0) continue;
            int count = AlloMoney.printedOptionQuantity(option, AlloPromotions.preparationQuantity(item));
            String optionName = presentation == null
                ? firstPresent(option.option_name_snapshot_zh, option.option_name_snapshot_en) : presentation.optionName(option);
            BigDecimal price = AlloPromotions.chargedOptionPrice(item, option);
            int paid = AlloMoney.printedOptionQuantity(option,
                Math.multiplyExact(item.quantity, AlloPromotions.optionChargeMultiplier(item, option)));
            appendSizedLine(builder, optionName + " x" + count
                + (price.signum() != 0 ? " " + formatMoney(price.multiply(BigDecimal.valueOf(paid))) : ""));
        }
        if (item.notes != null && !item.notes.isBlank()) {
            appendSizedLine(builder, (presentation == null ? "Notes" : presentation.label("notes")) + ": " + item.notes);
        }
        if (item.half_discount_amount != null && item.half_discount_amount.signum() > 0) {
            appendSizedLine(builder, formatMoney(item.line_amount) + " - 50% OFF (x" + item.half_discount_quantity
                + ") " + formatMoney(item.half_discount_amount) + " = "
                + formatMoney(item.line_amount.subtract(item.half_discount_amount)));
        } else if (!partOfCombo) {
            appendSizedLine(builder, formatMoney(item.line_amount));
        }
    }

    private String presentedDineInHeader(Order order, boolean update, ReceiptPresentation presentation) {
        String label = firstPresent(order.table_display_name, PrintTableDisplayFormatter.formatSplitTableLabel(order.table_no));
        if (label == null) label = presentation.label("walk_in");
        return PrintMarkup.withTopFeed(PrintMarkup.large(label) + (update ? " (" + presentation.label("updated") + ")" : ""));
    }

    private String presentedDisplayLabel(Order order, ReceiptPresentation presentation) {
        if (order.table_no != null && !order.table_no.isBlank()) {
            return presentation.label("table") + ": " + PrintTableDisplayFormatter.formatSplitTableLabel(order.table_no);
        }
        if (order.pickup_no != null && !order.pickup_no.isBlank()) return presentation.label("pickup") + ": " + order.pickup_no;
        return presentation.label("table") + ": " + presentation.label("walk_in");
    }

    private void appendSizedLine(StringBuilder builder, String value) {
        builder.append(PrintMarkup.doubleHeight(value)).append("\n");
    }

    private void appendLargeLine(StringBuilder builder, String value) {
        builder.append(PrintMarkup.large(value)).append("\n");
    }

    private boolean shouldDisplayItem(OrderItem item, List<OrderItemOption> options) {
        if (COMBO_ROLE_SIDE.equals(item.combo_role) || COMBO_ROLE_EGG.equals(item.combo_role)) {
            return safeMoney(item.line_amount).compareTo(BigDecimal.ZERO) > 0;
        }
        return true;
    }

    private String buildItemLine(OrderItem item, List<OrderItemOption> options) {
        return buildItemLine(item, options, item.quantity == null ? 1 : item.quantity, null);
    }

    private String buildItemLine(
        OrderItem item,
        List<OrderItemOption> options,
        int displayQuantity,
        PrintingDisplayRuleContext printingRules
    ) {
        String baseName = resolveReceiptDisplayName(item, printingRules);
        StringBuilder builder = new StringBuilder();
        int quantity = Math.max(1, displayQuantity);
        boolean soupNoodle = isSoupNoodle(item);
        boolean combo = isComboItem(item, options);
        if (soupNoodle) {
            baseName = prependBowlSize(baseName, resolveSizeZhLabel(options, printingRules));
        }
        if (soupNoodle && combo) {
            builder.append(quantity).append("* combo ");
        } else if (soupNoodle && quantity == 1) {
            // A single bowl reads more naturally without a redundant quantity prefix.
        } else {
            builder.append(quantity).append(" x ");
            if (combo) {
                builder.append("Combo ");
            }
        }
        builder.append(baseName);
        if (!soupNoodle) {
            String sizeEn = resolveSizeEnLabel(options, printingRules);
            if (sizeEn != null) {
                builder.append(" ").append(sizeEn);
            }
        }
        return builder.toString();
    }

    private boolean isComboItem(OrderItem item, List<OrderItemOption> options) {
        if (options.stream().anyMatch(option -> isOptionGroup(option, OPTION_GROUP_COMBO))) {
            return true;
        }
        if (COMBO_ROLE_MAIN.equals(item.combo_role)) {
            return true;
        }
        return options.stream()
            .filter(option -> OPTION_TYPE_ADDON.equals(option.option_type_snapshot))
            .anyMatch(option -> containsComboLabel(option.option_name_snapshot_zh) || containsComboLabel(option.option_name_snapshot_en));
    }

    private boolean isSoupNoodle(OrderItem item) {
        return item.category_code_snapshot != null
            && SOUP_NOODLE_CATEGORY.equalsIgnoreCase(item.category_code_snapshot.trim());
    }

    private String resolveReceiptDisplayName(OrderItem item, PrintingDisplayRuleContext printingRules) {
        String baseName = firstPresent(item.item_name_snapshot_zh, item.item_name_snapshot_en);
        if (printingRules != null) {
            String configured = printingRules.resolveItemAlias(
                PrintModuleCode.FRONTDESK_RECEIPT,
                item.item_sku_snapshot,
                baseName
            );
            if (configured != null && !configured.isBlank()) {
                return configured;
            }
        }
        if (baseName != null && baseName.contains("传统牛肉面")) {
            return baseName.replace("传统牛肉面", "牛肉面");
        }
        return baseName == null ? "Item" : baseName;
    }

    private String prependBowlSize(String baseName, String sizeLabel) {
        if (sizeLabel == null || sizeLabel.isBlank()) {
            return baseName;
        }
        if (baseName.startsWith("小碗") || baseName.startsWith("中碗") || baseName.startsWith("大碗")) {
            return baseName;
        }
        return sizeLabel + baseName;
    }

    private String resolveSizeZhLabel(List<OrderItemOption> options, PrintingDisplayRuleContext printingRules) {
        return options.stream()
            .filter(option -> OPTION_TYPE_SIZE.equals(option.option_type_snapshot))
            .map(option -> printingRules == null
                ? mapSizeZh(option.option_name_snapshot_zh, option.option_name_snapshot_en)
                : printingRules.resolveDictionaryOutputKey(
                    "SIZE",
                    "FRONTDESK_RECEIPT_ZH",
                    option.option_code_snapshot,
                    option.option_name_snapshot_zh,
                    option.option_name_snapshot_en,
                    mapSizeZh(option.option_name_snapshot_zh, option.option_name_snapshot_en)
                ))
            .filter(label -> label != null && !label.isBlank())
            .findFirst()
            .orElse(null);
    }

    private String resolveSizeEnLabel(List<OrderItemOption> options, PrintingDisplayRuleContext printingRules) {
        return options.stream()
            .filter(option -> OPTION_TYPE_SIZE.equals(option.option_type_snapshot))
            .map(option -> printingRules == null
                ? mapSizeEn(option.option_name_snapshot_zh, option.option_name_snapshot_en)
                : printingRules.resolveDictionaryOutputKey(
                    "SIZE",
                    "FRONTDESK_RECEIPT_EN",
                    option.option_code_snapshot,
                    option.option_name_snapshot_zh,
                    option.option_name_snapshot_en,
                    mapSizeEn(option.option_name_snapshot_zh, option.option_name_snapshot_en)
                ))
            .filter(label -> label != null && !label.isBlank())
            .findFirst()
            .orElse(null);
    }

    private String mapSizeZh(String optionZh, String optionEn) {
        String zh = optionZh == null ? "" : optionZh.trim();
        String en = optionEn == null ? "" : optionEn.trim();
        if ("大".equals(zh) || "大碗".equals(zh) || "large".equalsIgnoreCase(en)) {
            return "大碗";
        }
        if ("小".equals(zh) || "小碗".equals(zh) || "small".equalsIgnoreCase(en)) {
            return "小碗";
        }
        if ("中".equals(zh)
            || "中碗".equals(zh)
            || "标准".equals(zh)
            || "标准碗".equals(zh)
            || "regular".equalsIgnoreCase(en)
            || "standard".equalsIgnoreCase(en)) {
            return "中碗";
        }
        return null;
    }

    private String mapSizeEn(String optionZh, String optionEn) {
        String zh = optionZh == null ? "" : optionZh.trim();
        String en = optionEn == null ? "" : optionEn.trim().toLowerCase();
        if (zh.contains("大") || en.contains("large")) {
            return "Large";
        }
        if (zh.contains("小") || en.contains("small")) {
            return "Small";
        }
        if (zh.contains("中") || zh.contains("标") || en.contains("regular") || en.contains("standard")) {
            return "Regular";
        }
        return null;
    }

    private String resolveNoodleTypeLabel(List<OrderItemOption> options) {
        return options.stream()
            .filter(option -> OPTION_TYPE_NOODLE_TYPE.equals(option.option_type_snapshot))
            .map(option -> firstPresent(option.option_name_snapshot_zh, option.option_name_snapshot_en))
            .filter(Objects::nonNull)
            .findFirst()
            .orElse(null);
    }

    private String resolveSpicyLevelLabel(List<OrderItemOption> options, PrintingDisplayRuleContext printingRules) {
        return options.stream()
            .filter(this::isSpicyLevelOption)
            .map(option -> printingRules == null
                ? firstPresent(option.option_name_snapshot_zh, option.option_name_snapshot_en)
                : printingRules.resolveDictionaryOutput(
                    "SPICINESS",
                    PrintModuleCode.FRONTDESK_RECEIPT,
                    option.option_code_snapshot,
                    option.option_name_snapshot_zh,
                    option.option_name_snapshot_en,
                    firstPresent(option.option_name_snapshot_zh, option.option_name_snapshot_en)
                ))
            .filter(Objects::nonNull)
            .findFirst()
            .orElse(null);
    }

    private String resolveSoupBaseLabel(OrderItem item, List<OrderItemOption> options, PrintingDisplayRuleContext printingRules) {
        List<OrderItemOption> soupOptions = options.stream().filter(this::isSoupBaseOption).toList();
        if (soupOptions.isEmpty()) {
            // Older vegetable-noodle orders may lack a selection; never infer a historical broth.
            return "vegetable_noodle".equals(item.item_sku_snapshot) ? "未记录" : null;
        }
        return soupOptions.stream().map(option -> {
            String snapshotLabel = firstPresent(option.option_name_snapshot_zh, option.option_name_snapshot_en);
            String configured = printingRules == null ? null : printingRules.resolveDictionaryOutput(
                "SOUP_BASE", PrintModuleCode.FRONTDESK_RECEIPT, option.option_code_snapshot,
                option.option_name_snapshot_zh, option.option_name_snapshot_en, null
            );
            String label = firstPresent(configured, snapshotLabel);
            return label == null ? "未记录" : label;
        }).distinct().collect(Collectors.joining(" / "));
    }

    private boolean isSoupBaseOption(OrderItemOption option) {
        if (option.option_group_snapshot != null && !option.option_group_snapshot.isBlank()) {
            return "SOUP_BASE".equalsIgnoreCase(option.option_group_snapshot.trim());
        }
        if (option.option_type_snapshot != null && !option.option_type_snapshot.isBlank()) {
            return "soup_base".equalsIgnoreCase(option.option_type_snapshot.trim());
        }
        String code = option.option_code_snapshot == null ? "" : option.option_code_snapshot.trim();
        return "soup_vegan".equalsIgnoreCase(code)
            || "soup_beef".equalsIgnoreCase(code);
    }

    private boolean isSpicyLevelOption(OrderItemOption option) {
        if (OPTION_TYPE_SPICY_LEVEL.equals(option.option_type_snapshot)) {
            return true;
        }
        if (isOptionGroup(option, "SPICY_LEVEL")) {
            return true;
        }
        String code = option.option_code_snapshot == null ? "" : option.option_code_snapshot.trim().toLowerCase();
        return code.contains("_spicy_level_") || code.startsWith("spicy_");
    }

    private List<String> resolveChargeableOptionLines(List<OrderItemOption> options) {
        return options.stream()
            .filter(option -> safeMoney(option.price_delta).compareTo(BigDecimal.ZERO) > 0)
            .filter(option -> !OPTION_TYPE_SIZE.equals(option.option_type_snapshot))
            .filter(option -> !isSoupBaseOption(option))
            .filter(option -> !isOptionGroup(option, OPTION_GROUP_COMBO))
            .filter(option -> !isOptionGroup(option, OPTION_GROUP_COMBO_EGG))
            .filter(option -> !isOptionGroup(option, OPTION_GROUP_COMBO_SIDE))
            .filter(option -> !isOptionGroup(option, OPTION_GROUP_COMBO_SIDE_REMOVE))
            .filter(option -> !containsComboLabel(option.option_name_snapshot_zh) && !containsComboLabel(option.option_name_snapshot_en))
            .map(this::formatChargeableOption)
            .toList();
    }

    private List<String> resolveComboSideLines(
        OrderItem item,
        List<OrderItemOption> options,
        List<OrderItem> comboSideItems,
        Map<Long, List<OrderItemOption>> optionsByItemId,
        PrintingDisplayRuleContext printingRules
    ) {
        if (!isComboItem(item, options)) {
            return List.of();
        }
        List<String> lines = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        List<OrderItemOption> eggOptions = options.stream()
            .filter(option -> isOptionGroup(option, OPTION_GROUP_COMBO_EGG))
            .toList();
        if (eggOptions.isEmpty()) {
            addUniqueLine(lines, seen, comboLabel(printingRules, "NO_EGG", "走蛋"));
        } else {
            eggOptions.stream()
                .map(option -> cleanComboEggLabel(firstPresent(option.option_name_snapshot_zh, option.option_name_snapshot_en)))
                .forEach(label -> addUniqueLine(lines, seen, comboLabel(printingRules, "EGG_LABEL", "鸡蛋") + ": " + label));
        }

        List<OrderItemOption> sideOptions = options.stream()
            .filter(this::isComboSideOption)
            .toList();
        for (OrderItemOption sideOption : sideOptions) {
            addUniqueLine(lines, seen, comboLabel(printingRules, "SIDE_LABEL", "小菜") + ": " + cleanComboSideLabel(firstPresent(sideOption.option_name_snapshot_zh, sideOption.option_name_snapshot_en)));
            options.stream()
                .filter(option -> isOptionGroup(option, OPTION_GROUP_COMBO_SIDE_REMOVE))
                .filter(option -> sideOption.option_id != null && sideOption.option_id.equals(option.parent_option_id_snapshot))
                .map(option -> firstPresent(option.option_name_snapshot_zh, option.option_name_snapshot_en))
                .filter(Objects::nonNull)
                .forEach(line -> addUniqueLine(lines, seen, line));
        }

        for (OrderItem sideItem : comboSideItems) {
            addUniqueLine(lines, seen, comboLabel(printingRules, "SIDE_LABEL", "小菜") + ": " + cleanComboSideLabel(firstPresent(sideItem.item_name_snapshot_zh, sideItem.item_name_snapshot_en)));
            optionsByItemId.getOrDefault(sideItem.id, List.of()).stream()
                .filter(option -> safeMoney(option.price_delta).compareTo(BigDecimal.ZERO) == 0)
                .map(option -> firstPresent(option.option_name_snapshot_zh, option.option_name_snapshot_en))
                .filter(Objects::nonNull)
                .forEach(line -> addUniqueLine(lines, seen, line));
        }

        return lines;
    }

    private String comboLabel(PrintingDisplayRuleContext printingRules, String semanticCode, String fallback) {
        if (printingRules == null) {
            return fallback;
        }
        return printingRules.content().path("dictionaries").path("COMBO").findValues("semantic_code").stream()
            .anyMatch(node -> semanticCode.equals(node.asText()))
            ? printingRules.content().path("dictionaries").path("COMBO").findParents("semantic_code").stream()
                .filter(node -> semanticCode.equals(node.path("semantic_code").asText()))
                .map(node -> node.path("outputs").path(PrintModuleCode.FRONTDESK_RECEIPT).asText(null))
                .filter(value -> value != null && !value.isBlank())
                .findFirst()
                .orElse(fallback)
            : fallback;
    }

    private void addUniqueLine(List<String> lines, Set<String> seen, String line) {
        if (line == null || line.isBlank()) {
            return;
        }
        String normalized = line.trim().replaceAll("\\s+", " ").toLowerCase();
        if (seen.add(normalized)) {
            lines.add(line.trim());
        }
    }

    private String cleanComboSideLabel(String label) {
        if (label == null || label.isBlank()) {
            return "小菜";
        }
        String cleaned = label.trim();
        if (cleaned.startsWith("套餐")) {
            cleaned = cleaned.substring("套餐".length()).trim();
        }
        if (cleaned.toLowerCase().startsWith("combo ")) {
            cleaned = cleaned.substring("combo ".length()).trim();
        }
        return cleaned.isBlank() ? label.trim() : cleaned;
    }

    private String cleanComboEggLabel(String label) {
        if (label == null || label.isBlank()) {
            return "鸡蛋";
        }
        String cleaned = label.trim();
        if (cleaned.startsWith("套餐")) {
            cleaned = cleaned.substring("套餐".length()).trim();
        }
        if (cleaned.toLowerCase().startsWith("combo ")) {
            cleaned = cleaned.substring("combo ".length()).trim();
        }
        return cleaned.isBlank() ? label.trim() : cleaned;
    }

    private boolean isOptionGroup(OrderItemOption option, String group) {
        return option.option_group_snapshot != null && group.equalsIgnoreCase(option.option_group_snapshot);
    }

    private boolean isComboSideOption(OrderItemOption option) {
        if (isOptionGroup(option, OPTION_GROUP_COMBO_SIDE)) {
            return true;
        }
        if (option.option_code_snapshot == null) {
            return false;
        }
        String code = option.option_code_snapshot.trim().toLowerCase();
        return code.equals("combo_edamame")
            || code.equals("combo_shredded_potato")
            || code.equals("combo_cucumber_salad");
    }

    private String formatChargeableOption(OrderItemOption option) {
        String label = firstPresent(option.option_name_snapshot_zh, option.option_name_snapshot_en);
        int quantity = option.quantity == null ? 1 : option.quantity;
        return label + " x" + quantity;
    }

    private String formatSingleItemMoney(OrderItem item, int copyIndex) {
        int quantity = Math.max(1, item.quantity == null ? 1 : item.quantity);
        // Allocate persisted cents; old receipts must reflect their charged line total,
        // even when historical pricing was wrong or the total is not divisible by quantity.
        BigInteger totalCents = safeMoney(item.line_amount).movePointRight(2).toBigIntegerExact();
        BigInteger[] allocation = totalCents.divideAndRemainder(BigInteger.valueOf(quantity));
        BigInteger cents = allocation[0];
        if (copyIndex < allocation[1].abs().intValueExact()) {
            cents = cents.add(BigInteger.valueOf(allocation[1].signum()));
        }
        return formatMoney(new BigDecimal(cents, 2));
    }

    private boolean containsComboLabel(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        String normalized = value.trim().toLowerCase();
        return normalized.contains("套餐") || normalized.contains("combo");
    }

    private String firstPresent(String primary, String secondary) {
        if (primary != null && !primary.isBlank()) {
            return primary.trim();
        }
        if (secondary != null && !secondary.isBlank()) {
            return secondary.trim();
        }
        return null;
    }

    private String resolveItemNote(OrderItem item) {
        if (item.notes == null || item.notes.isBlank()) {
            return null;
        }
        return item.notes.trim();
    }

    private BigDecimal safeMoney(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal calculateItemsSubtotal(List<OrderItem> items) {
        return items.stream()
            .map(item -> safeMoney(item.line_amount))
            .reduce(BigDecimal.ZERO, BigDecimal::add)
            .setScale(2, RoundingMode.HALF_UP);
    }

    private String formatMoney(BigDecimal value) {
        return "$" + safeMoney(value);
    }

    private String resolveDisplayLabel(Order order) {
        if (order.table_no != null && !order.table_no.isBlank()) {
            return PrintTableDisplayFormatter.formatSplitTableLabel(order.table_no);
        }
        if (order.pickup_no != null && !order.pickup_no.isBlank()) {
            return order.pickup_no;
        }
        return "Walk-in";
    }

    private String resolveLargeDisplayLabel(Order order) {
        if (order.table_no != null && !order.table_no.isBlank()) {
            return "桌号: " + PrintTableDisplayFormatter.formatSplitTableLabel(order.table_no);
        }
        if (order.pickup_no != null && !order.pickup_no.isBlank()) {
            return "取餐号: " + order.pickup_no;
        }
        return "桌号: Walk-in";
    }

    private String center(String value, int width) {
        if (value.length() >= width) {
            return value;
        }
        int padding = (width - value.length()) / 2;
        return " ".repeat(Math.max(0, padding)) + value;
    }
}
