package com.restaurant.system.allo;

import com.restaurant.system.common.auth.*;
import com.restaurant.system.common.response.ApiResponse;
import com.restaurant.system.modules.ModuleKeys;
import com.restaurant.system.modules.StoreModuleAccessEvaluator;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/allo/stores/{storeId}/sales")
public class AlloCheckoutController {
    private final AuthorizationService auth;
    private final StoreModuleAccessEvaluator modules;
    private final AlloSalesService sales;
    private final AlloCheckoutLedger ledger;
    private final AlloCheckoutService checkout;
    public AlloCheckoutController(AuthorizationService auth, StoreModuleAccessEvaluator modules, AlloSalesService sales,
                                  AlloCheckoutLedger ledger, AlloCheckoutService checkout) {
        this.auth=auth; this.modules=modules; this.sales=sales; this.ledger=ledger; this.checkout=checkout;
    }
    private AuthenticatedUser operator(long store,long order, AlloCheckoutService.Request req) {
        var user=auth.requireForStore(store,Capability.ORDER_COMPLETE);
        auth.requireOrder(order,Capability.ORDER_COMPLETE);
        modules.requireOperationalCapability(store,ModuleKeys.ORDERING_POS);
        if(req!=null && (!"SETTLE".equals(req.action()) || req.coupon()!=null || req.remove_coupon()))
            auth.requireForStore(store,Capability.ORDER_MODIFY_SUBMITTED);
        return user;
    }
    @GetMapping("/pending-takeouts")
    public ApiResponse<?> pending(@PathVariable long storeId) {
        auth.requireForStore(storeId,Capability.ORDER_VIEW_ACTIVE);
        modules.requireOperationalCapability(storeId,ModuleKeys.ORDERING_POS);
        sales.requireEnabled(storeId);
        return ApiResponse.success(ledger.pending(storeId,true,null,false));
    }
    @PostMapping("/orders/{id}/checkout/preview")
    public ApiResponse<?> preview(@PathVariable long storeId,@PathVariable long id,@RequestBody AlloCheckoutService.Request req) {
        operator(storeId,id,req);
        return ApiResponse.success(checkout.preview(storeId,id,req));
    }
    @PostMapping("/orders/{id}/checkout")
    public ApiResponse<?> apply(@PathVariable long storeId,@PathVariable long id,@RequestBody AlloCheckoutService.Request req) {
        return ApiResponse.success(checkout.apply(storeId,id,req,operator(storeId,id,req)));
    }
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiResponse<Void>> failure(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(ApiResponse.failure(error.getReason(),error.getReason()));
    }
}
