package com.restaurant.system.allo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.math.BigDecimal;
import com.restaurant.system.order.entity.*;
import static org.junit.jupiter.api.Assertions.*;
class AlloMoneyTest {
 @ParameterizedTest
 @CsvSource({"10.30,10.30","10.31,10.30","10.32,10.30","10.33,10.35","10.34,10.35",
     "10.35,10.35","10.36,10.35","10.37,10.35","10.38,10.40","10.39,10.40",
     "10.98,11.00","10.99,11.00","0.00,0.00","0.01,0.00","0.02,0.00","0.03,0.05"})
 void roundsOnlyTheCashTender(BigDecimal raw, BigDecimal expected) {
  assertEquals(expected,AlloMoney.tenderTotal(raw,"CASH"));
  assertEquals(raw,AlloMoney.tenderTotal(raw,"CARD"));
  assertEquals(raw,AlloMoney.registeredDue(raw,java.util.Map.of("method","CASH")));
  assertEquals(expected,AlloMoney.registeredDue(raw,java.util.Map.of("method","CASH","cash_rounding",BigDecimal.ZERO)));
 }

 @Test void standaloneAddonVoidRetainsOriginalPricesAndUsesActualRemainingPortions() {
  var item = new OrderItem();
  item.id = 1L;
  item.quantity = 2;
  item.voided_quantity = 0;
  item.line_amount = new BigDecimal("51.96");
  var shrimp = new OrderItemOption();
  shrimp.order_item_id = item.id;
  shrimp.option_type_snapshot = "addon";
  shrimp.quantity = 1;
  shrimp.price_delta = new BigDecimal("7.99");
  shrimp.voided_quantity = 1;
  var options = java.util.List.of(shrimp);
  assertEquals(new BigDecimal("43.97"), AlloMoney.effectiveLine(item, options));
  var remainingShrimp = AlloMoney.effectiveOptions(java.util.List.of(item), options).get(0);
  assertEquals(1, AlloMoney.printedOptionQuantity(remainingShrimp, 2));
  assertEquals(new BigDecimal("51.96"), item.line_amount);
  assertEquals(1, shrimp.quantity);
  assertNull(shrimp.effective_total_quantity);
  item.voided_quantity = 1;
  assertEquals(new BigDecimal("17.99"), AlloMoney.effectiveLine(item, options));
  assertTrue(AlloMoney.effectiveOptions(java.util.List.of(item), options).isEmpty());
 }
 @ParameterizedTest @CsvSource({"10,PERCENT,50,5.00,5.00,0.75,5.75","10,PERCENT,0,0.00,10.00,1.50,11.50","10,PERCENT,100,10.00,0.00,0.00,0.00","10,AMOUNT,20,10.00,0.00,0.00,0.00","0.03,PERCENT,50,0.02,0.01,0.00,0.01","20,AMOUNT,5,5.00,15.00,2.25,17.25"})
 void exactMoney(String g,String type,String v,String d,String n,String t,String total){
  var m=AlloMoney.calculate(new BigDecimal(g),type,new BigDecimal(v),true);
  assertEquals(new BigDecimal(d),m.discount());assertEquals(new BigDecimal(n),m.net());assertEquals(new BigDecimal(t),m.tax());assertEquals(new BigDecimal(total),m.total());assertEquals(m.total(),m.collected());
 }
 @Test void invalidAndIncomplete(){assertThrows(RuntimeException.class,()->AlloMoney.calculate(BigDecimal.TEN,"PERCENT",new BigDecimal("100.01"),true));assertThrows(RuntimeException.class,()->AlloMoney.calculate(BigDecimal.TEN,"AMOUNT",new BigDecimal("-1"),true));assertThrows(RuntimeException.class,()->AlloMoney.calculate(BigDecimal.TEN,"AMOUNT",new BigDecimal("1.001"),true));assertEquals(new BigDecimal("0.00"),AlloMoney.calculate(BigDecimal.TEN,null,null,false).collected());}
 @Test void voidThenCancelDiscountNeverRestoresItem(){var i=new OrderItem();i.quantity=2;i.line_amount=new BigDecimal("20");i.voided_quantity=1;var discounted=AlloMoney.calculate(AlloMoney.effectiveLine(i),"PERCENT",new BigDecimal("50"),true);assertEquals(new BigDecimal("5.00"),discounted.discount());assertEquals(new BigDecimal("11.50"),AlloMoney.calculate(AlloMoney.effectiveLine(i),null,null,true).total());assertEquals(2,i.quantity);assertEquals(new BigDecimal("20"),i.line_amount);}
 @Test void legacyDiscountTaxUsesNet(){var o=new Order();o.subtotal_amount=new BigDecimal("10");o.discount_amount=new BigDecimal("5");o.total_amount=new BigDecimal("5.75");o.status="completed";assertEquals(new BigDecimal("0.75"),AlloMoney.determined(o).tax());}
 @Test void effectiveProjectionCannotApplyVoidsTwice(){var i=new OrderItem();i.id=1L;i.order_id=1L;i.quantity=2;i.voided_quantity=1;i.line_amount=new BigDecimal("20.00");var projected=AlloMoney.effectiveItems(java.util.List.of(i));assertEquals(0,projected.get(0).voided_quantity);var o=new Order();o.id=1L;o.total_amount=new BigDecimal("11.50");var allocated=com.restaurant.system.analytics.support.SalesReporting.allocate(java.util.List.of(o),projected);assertEquals(1,allocated.size());assertEquals(1,allocated.get(0).item().quantity);assertEquals(new BigDecimal("11.50"),allocated.get(0).revenue());assertEquals(1,i.voided_quantity);}
 @Test void oldUiViewReconcilesNetWithoutChangingGrossSnapshots(){var o=new com.restaurant.system.order.dto.OrderResponse();o.financial_version=2;o.financial_adjusted=true;o.subtotal_amount=new BigDecimal("10.00");o.discount_amount=new BigDecimal("5.00");o.net_amount=new BigDecimal("5.00");o.tax_amount=new BigDecimal("0.75");o.total_amount=new BigDecimal("5.75");var i=new com.restaurant.system.order.dto.OrderItemResponse();i.id=1L;i.line_amount=new BigDecimal("10.00");o.items=java.util.List.of(i);var old=AlloLegacyOrderView.project(o,null);assertEquals(new BigDecimal("5.00"),old.subtotal_amount);assertEquals(new BigDecimal("5.00"),old.items.get(0).line_amount);assertEquals(new BigDecimal("10.00"),o.items.get(0).line_amount);assertSame(o,AlloLegacyOrderView.project(o,2));}

 @Test void halfOfOneServingIncludesItsPaidOptionsAndStacksWithTenDollarOrderDiscount() {
  var item = new OrderItem();
  item.id = 1L;
  item.quantity = 2;
  item.line_amount = new BigDecimal("48.00");
  item.half_discount_quantity = 1;
  var addon = new OrderItemOption();
  addon.order_item_id = item.id;
  addon.price_delta = new BigDecimal("4.00");
  addon.quantity = 1;
  addon.option_type_snapshot = "addon";
  var options = java.util.List.of(addon);

  var itemDiscount = AlloMoney.halfDiscountAmount(item, options);
  assertEquals(new BigDecimal("12.00"), itemDiscount);
  var stacked = AlloMoney.calculate(AlloMoney.effectiveLine(item, options), itemDiscount,
      "AMOUNT", new BigDecimal("10.00"), true);
  assertEquals(new BigDecimal("22.00"), stacked.discount());
  assertEquals(new BigDecimal("26.00"), stacked.net());
  assertEquals(new BigDecimal("29.89"), stacked.total());

  item.half_discount_quantity = 0;
  var restored = AlloMoney.calculate(AlloMoney.effectiveLine(item, options), AlloMoney.halfDiscountAmount(item, options),
      "AMOUNT", new BigDecimal("10.00"), true);
  assertEquals(new BigDecimal("38.00"), restored.net());
  assertEquals(new BigDecimal("48.00"), item.line_amount);
  assertEquals(2, item.quantity);
 }

 @Test void previewAndSalesUseTheSameRemainingOptionAmountForDiscountedBogo() {
  var item = new OrderItem();
  item.id = 1L;
  item.quantity = 1;
  item.bogo = true;
  item.line_amount = new BigDecimal("22.99");
  item.half_discount_quantity = 1;
  var shrimp = new OrderItemOption();
  shrimp.order_item_id = item.id;
  shrimp.price_delta = new BigDecimal("3.00");
  shrimp.quantity = 1;
  shrimp.option_type_snapshot = "addon";
  shrimp.voided_quantity = 1;
  var options = java.util.List.of(shrimp);
  assertEquals(2, AlloMoney.originalOptionQuantity(item, shrimp));
  assertEquals(1, AlloMoney.effectiveOptionQuantity(item, shrimp));
  assertEquals(new BigDecimal("19.99"), AlloMoney.effectiveLine(item, options));
  assertEquals(new BigDecimal("10.00"), AlloMoney.halfDiscountAmount(item, options));

  var receiptItem = AlloMoney.effectiveItems(java.util.List.of(item), options).get(0);
  var receiptOption = AlloMoney.effectiveOptions(java.util.List.of(item), options).get(0);
  assertEquals(new BigDecimal("10.00"), AlloMoney.halfDiscountAmount(receiptItem, java.util.List.of(receiptOption)));
  assertEquals(1, AlloMoney.printedOptionQuantity(receiptOption, AlloPromotions.preparationQuantity(receiptItem)));

  var salesItem = AlloMoney.effectiveSalesItems(java.util.List.of(item), options).get(0);
  assertEquals(2, salesItem.quantity);
  assertEquals(new BigDecimal("9.99"), salesItem.line_amount);
  assertEquals(new BigDecimal("22.99"), item.line_amount);
 }

 @Test void wholeDiscountIsCappedAfterItemDiscount() {
  var amount = AlloMoney.calculate(new BigDecimal("9.99"), new BigDecimal("5.00"),
      "AMOUNT", new BigDecimal("10.00"), true);
  assertEquals(new BigDecimal("9.99"), amount.discount());
  assertEquals(new BigDecimal("0.00"), amount.net());
  assertEquals(new BigDecimal("0.00"), amount.total());
 }
}
