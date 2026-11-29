package com.restaurant.system.printing.rules;

import static org.assertj.core.api.Assertions.assertThat;

import com.restaurant.system.printing.PrintModuleCode;
import org.junit.jupiter.api.Test;

class PrintingDisplayRuleContextTest {

    @Test
    void sizeOmissionUsesStableItemAndSizeSemanticOnlyOnKitchenOutputs() {
        var content = (com.fasterxml.jackson.databind.node.ObjectNode) PrintingDisplayRuleContext.defaultContext().content().deepCopy();
        content.withArray("conditional_overrides").addObject().put("omit", true).putObject("condition")
            .put("item_sku", "zha_jiang_noodle").put("dictionary", "SIZE").put("semantic_code", "REGULAR");
        var context = new PrintingDisplayRuleContext(10L, 7, "fixture", content);
        for (String output : new String[] {PrintModuleCode.GRAB, PrintModuleCode.HOT_KITCHEN}) {
            assertThat(context.resolveKitchenSizeOutput("zha_jiang_noodle", output, "size_regular", "标准份", null, "fallback")).isEmpty();
            assertThat(context.resolveKitchenSizeOutput("zha_jiang_noodle", output, "size_large", "大碗", null, "fallback")).isEqualTo("大");
            assertThat(context.resolveKitchenSizeOutput("dan_dan_noodle", output, "size_regular", "中碗", null, "fallback")).isEqualTo("中");
            assertThat(context.resolveKitchenSizeOutput("zha_jiang_noodle", output, "unknown_size", "私人规格", null, "私人规格")).isEqualTo("私人规格");
        }
        assertThat(context.resolveKitchenSizeOutput("zha_jiang_noodle", PrintModuleCode.FRONTDESK_RECEIPT, "size_regular", "中碗", null, null)).isEqualTo("中碗");
        assertThat(PrintingDisplayRuleContext.defaultContext().resolveKitchenSizeOutput("zha_jiang_noodle", PrintModuleCode.GRAB, "size_regular", "中碗", null, null)).isEqualTo("中");
    }

    @Test
    void defaultRulesResolveIndependentOutputAliasesAndDictionaryTokens() {
        PrintingDisplayRuleContext context = PrintingDisplayRuleContext.defaultContext();

        assertThat(context.resolveItemAlias(PrintModuleCode.GRAB, "beef_chow_mein", "牛肉炒面"))
            .isEqualTo("牛炒");
        assertThat(context.resolveItemAlias(PrintModuleCode.HOT_KITCHEN, "beef_chow_mein", "牛肉炒面"))
            .isEqualTo("牛炒");
        assertThat(context.resolveItemAlias(PrintModuleCode.FRONTDESK_RECEIPT, "traditional_beef_noodle", "传统牛肉面"))
            .isEqualTo("牛肉面");
        assertThat(context.resolveItemAlias(PrintModuleCode.FRONTDESK_RECEIPT, "beef_chow_mein", "牛肉炒面"))
            .isEqualTo("牛肉炒面");

        assertThat(context.resolveDictionaryOutput("SIZE", PrintModuleCode.GRAB, "size_large", null, null, "大碗"))
            .isEqualTo("大");
        assertThat(context.resolveDictionaryOutputKey("SIZE", "FRONTDESK_RECEIPT_EN", "size_large", null, null, "Large"))
            .isEqualTo("Large");
        assertThat(context.resolveModifierToken("MODIFIER_ADD", "tea_egg", null))
            .isEqualTo("+蛋");
        assertThat(context.resolveModifierToken("MODIFIER_REMOVE", "green_onion", null))
            .isEqualTo("走葱");
    }

    @Test
    void constrainedConditionalRulesCanOmitKnownSemanticSelections() {
        PrintingDisplayRuleContext context = PrintingDisplayRuleContext.defaultContext();

        String semanticCode = context.resolveSemanticCode("NOODLE_TYPE", null, "三细", null);

        assertThat(semanticCode).isEqualTo("SAN_XI");
        assertThat(context.shouldOmit("traditional_beef_noodle", "NOODLE_TYPE", semanticCode)).isTrue();
        assertThat(context.shouldOmit("beef_chow_mein", "NOODLE_TYPE", semanticCode)).isFalse();
    }
}
