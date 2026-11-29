package com.moodbuds.shipping.api;

import com.moodbuds.common.PageResponse;
import com.moodbuds.audit.AuditService;
import com.moodbuds.auth.CurrentAdmin;
import com.moodbuds.shipping.ShippingDtos.ReconciliationRunResponse;
import com.moodbuds.shipping.ShippingDtos.ReconciliationSettingsResponse;
import com.moodbuds.shipping.ShippingDtos.UpdateReconciliationSettingsRequest;
import com.moodbuds.shipping.ShippingDtos.MockShipmentUpdateRequest;
import com.moodbuds.shipping.ShippingDtos.ShipmentResponse;
import com.moodbuds.shipping.ShippingReconciliationService;
import com.moodbuds.shipping.ShippingService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/shipments")
public class ShippingAdminController {
    private final ShippingService shipping;
    private final ShippingReconciliationService reconciliation;
    private final AuditService audit;

    public ShippingAdminController(ShippingService shipping, ShippingReconciliationService reconciliation,
                                   AuditService audit) {
        this.shipping = shipping;
        this.reconciliation = reconciliation;
        this.audit = audit;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('orders.read') or hasRole('SUPER_ADMIN')")
    PageResponse<ShipmentResponse> list(@RequestParam(required = false) String direction,
                                        @RequestParam(required = false) String status,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "100") int size) {
        return shipping.list(direction, status, page, size);
    }

    @PostMapping("/orders/{orderNumber}/book")
    @PreAuthorize("hasAuthority('orders.manage') or hasRole('SUPER_ADMIN')")
    ShipmentResponse book(@PathVariable String orderNumber) {
        return shipping.bookForwardByOrderNumber(orderNumber);
    }

    @PostMapping("/orders/{orderNumber}/create")
    @PreAuthorize("hasAuthority('orders.manage') or hasRole('SUPER_ADMIN')")
    ShipmentResponse create(@PathVariable String orderNumber) {
        return shipping.createForwardByOrderNumber(orderNumber);
    }

    @PatchMapping("/{shipmentId}/mock")
    @PreAuthorize("hasAuthority('orders.manage') or hasRole('SUPER_ADMIN')")
    ShipmentResponse mock(@PathVariable long shipmentId, @RequestBody MockShipmentUpdateRequest request) {
        return shipping.mockUpdate(shipmentId, request);
    }

    @GetMapping("/reconciliation/settings")
    @PreAuthorize("hasAuthority('orders.read') or hasRole('SUPER_ADMIN')")
    ReconciliationSettingsResponse reconciliationSettings() {
        return reconciliation.settings();
    }

    @PutMapping("/reconciliation/settings")
    @PreAuthorize("hasAuthority('orders.manage') or hasRole('SUPER_ADMIN')")
    ReconciliationSettingsResponse updateReconciliationSettings(
            @RequestBody UpdateReconciliationSettingsRequest request, @AuthenticationPrincipal Jwt jwt) {
        var before = reconciliation.settings();
        var result = reconciliation.update(request, CurrentAdmin.id(jwt));
        audit.record(CurrentAdmin.id(jwt), "shipping.reconciliation_settings_updated",
                "shipping_reconciliation_settings", 1, before, result);
        return result;
    }

    @PostMapping("/reconciliation/run")
    @PreAuthorize("hasAuthority('orders.manage') or hasRole('SUPER_ADMIN')")
    ReconciliationRunResponse reconcileAll(@AuthenticationPrincipal Jwt jwt) {
        var result = reconciliation.runNow();
        audit.record(CurrentAdmin.id(jwt), "shipping.reconciliation_run", "shipment", "active", null, result);
        return result;
    }

    @PostMapping("/{shipmentId}/reconcile")
    @PreAuthorize("hasAuthority('orders.manage') or hasRole('SUPER_ADMIN')")
    ShipmentResponse reconcileOne(@PathVariable long shipmentId, @AuthenticationPrincipal Jwt jwt) {
        var result = reconciliation.reconcile(shipmentId);
        audit.record(CurrentAdmin.id(jwt), "shipping.shipment_reconciled", "shipment", shipmentId, null,
                java.util.Map.of("status", result.status(), "orderNumber", result.orderNumber()));
        return result;
    }
}
