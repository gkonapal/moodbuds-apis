package com.moodbuds.shipping;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ShippingReconciliationScheduler {
    private static final Logger log = LoggerFactory.getLogger(ShippingReconciliationScheduler.class);
    private final ShippingReconciliationService reconciliation;

    public ShippingReconciliationScheduler(ShippingReconciliationService reconciliation) {
        this.reconciliation = reconciliation;
    }

    @Scheduled(fixedDelayString = "${moodbuds.shipping.reconciliation-coordinator-interval:PT30S}",
            initialDelayString = "${moodbuds.shipping.reconciliation-initial-delay:PT30S}")
    public void reconcileActiveShipments() {
        try {
            var result = reconciliation.runScheduled();
            if (result != null && result.attempted() > 0) {
                log.info("Reconciled {} Shiprocket shipments: {} succeeded, {} failed",
                        result.attempted(), result.succeeded(), result.failed());
            }
        } catch (RuntimeException exception) {
            log.error("Could not run Shiprocket shipment reconciliation", exception);
        }
    }
}
