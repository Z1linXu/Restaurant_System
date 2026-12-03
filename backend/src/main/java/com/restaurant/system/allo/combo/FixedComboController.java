package com.restaurant.system.allo.combo;

import com.restaurant.system.common.auth.AuthorizationService;
import com.restaurant.system.common.auth.Capability;
import com.restaurant.system.common.response.ApiResponse;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/allo/stores/{storeId}/fixed-combos")
public class FixedComboController {
    private final AuthorizationService authorization;
    private final FixedComboService combos;

    public FixedComboController(AuthorizationService authorization, FixedComboService combos) {
        this.authorization = authorization;
        this.combos = combos;
    }

    @GetMapping
    public ApiResponse<List<FixedComboService.Config>> list(
        @PathVariable Long storeId, @RequestParam(defaultValue = "false") boolean manage
    ) {
        if (manage) {
            requireManage(storeId);
        } else {
            authorization.requireForStore(storeId, Capability.ORDER_CREATE);
        }
        return ApiResponse.success(combos.list(storeId, manage));
    }

    @PostMapping
    public ApiResponse<FixedComboService.Config> create(@PathVariable Long storeId,
                                                        @RequestBody FixedComboService.Changes changes) {
        requireManage(storeId);
        return ApiResponse.success(combos.create(storeId, changes));
    }

    @PutMapping("/{id}")
    public ApiResponse<FixedComboService.Config> update(@PathVariable Long storeId, @PathVariable Long id,
                                                        @RequestBody FixedComboService.Changes changes) {
        requireManage(storeId);
        return ApiResponse.success(combos.update(storeId, id, changes));
    }

    private void requireManage(Long storeId) {
        authorization.requireManagerOrOwnerForStore(storeId, Capability.ADMIN_MENU_MANAGE);
    }
}
