package com.moodbuds.shipping;

import static com.moodbuds.shipping.ShippingDtos.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.moodbuds.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class ShippingReconciliationService {
    private static final Set<String> TERMINAL = Set.of(
            "DELIVERED", "CANCELLED", "RTO_DELIVERED", "RETURN_DELIVERED",
            "LOST", "DESTROYED", "DISPOSED_OFF");
    private final JdbcClient jdbc;
    private final ShippingGateway gateway;
    private final ShippingService shipping;
    private final ShippingProperties properties;

    public ShippingReconciliationService(JdbcClient jdbc, ShippingGateway gateway,
                                         ShippingService shipping, ShippingProperties properties) {
        this.jdbc = jdbc;
        this.gateway = gateway;
        this.shipping = shipping;
        this.properties = properties;
    }

    public ReconciliationSettingsResponse settings() {
        return jdbc.sql("SELECT * FROM shipping_reconciliation_settings WHERE id=1")
                .query((rs, n) -> settings(rs)).single();
    }

    public ReconciliationSettingsResponse update(UpdateReconciliationSettingsRequest request, long adminId) {
        ReconciliationSettingsResponse current = settings();
        boolean enabled = request.enabled() == null ? current.enabled() : request.enabled();
        int interval = request.intervalMinutes() == null ? current.intervalMinutes() : request.intervalMinutes();
        int batch = request.batchSize() == null ? current.batchSize() : request.batchSize();
        if (interval < 1 || interval > 1440) throw ApiException.badRequest(
                "INVALID_RECONCILIATION_INTERVAL", "Reconciliation interval must be between 1 and 1440 minutes");
        if (batch < 1 || batch > 100) throw ApiException.badRequest(
                "INVALID_RECONCILIATION_BATCH", "Reconciliation batch size must be between 1 and 100");
        jdbc.sql("""
                UPDATE shipping_reconciliation_settings
                SET enabled=:enabled,interval_minutes=:interval,batch_size=:batch,
                    next_run_at=CASE WHEN :enabled THEN UTC_TIMESTAMP() ELSE NULL END,
                    updated_by=:admin,updated_at=UTC_TIMESTAMP() WHERE id=1
                """).param("enabled", enabled).param("interval", interval).param("batch", batch)
                .param("admin", adminId).update();
        return settings();
    }

    public ReconciliationRunResponse runScheduled() {
        if (!properties.shiprocketMode() || !properties.available() || !acquire(true)) return null;
        return runLeasedBatch(settings().batchSize(), true);
    }

    public ReconciliationRunResponse runNow() {
        requireShiprocket();
        if (!acquire(false)) throw new ApiException(HttpStatus.CONFLICT,
                "SHIPPING_RECONCILIATION_RUNNING", "A shipping reconciliation is already running");
        return runLeasedBatch(settings().batchSize(), false);
    }

    public ShipmentResponse reconcile(long shipmentId) {
        requireShiprocket();
        Candidate candidate = candidate(shipmentId);
        if (terminal(candidate.status())) return shipping.byId(shipmentId);
        return reconcileCandidate(candidate);
    }

    private ReconciliationRunResponse runLeasedBatch(int batchSize, boolean dueOnly) {
        Instant started = Instant.now();
        int succeeded = 0, failed = 0;
        var errors = new ArrayList<String>();
        List<Candidate> candidates = candidates(batchSize, dueOnly);
        try {
            for (Candidate candidate : candidates) {
                try {
                    reconcileCandidate(candidate);
                    succeeded++;
                } catch (RuntimeException exception) {
                    failed++;
                    errors.add(candidate.orderNumber() + ": " + safeMessage(exception));
                }
            }
            Instant completed = Instant.now();
            jdbc.sql("""
                    UPDATE shipping_reconciliation_settings SET last_completed_at=UTC_TIMESTAMP(),
                        last_attempted=:attempted,last_succeeded=:succeeded,last_failed=:failed,
                        last_error=:error,lease_until=NULL,updated_at=UTC_TIMESTAMP() WHERE id=1
                    """).param("attempted", candidates.size()).param("succeeded", succeeded)
                    .param("failed", failed).param("error", errors.isEmpty() ? null : String.join("; ", errors)).update();
            return new ReconciliationRunResponse(candidates.size(), succeeded, failed, started, completed,
                    List.copyOf(errors));
        } catch (RuntimeException exception) {
            releaseWithError(exception);
            throw exception;
        }
    }

    private ShipmentResponse reconcileCandidate(Candidate candidate) {
        try {
            ShippingGateway.Tracking tracking = gateway.track(candidate.awb());
            ShipmentResponse result = shipping.applyTracking(candidate.id(), tracking);
            jdbc.sql("""
                    UPDATE shipments SET next_reconcile_at=CASE WHEN :terminal THEN NULL
                        ELSE DATE_ADD(UTC_TIMESTAMP(),INTERVAL :interval MINUTE) END,
                        reconciliation_failure_count=0,last_reconcile_error=NULL WHERE id=:id
                    """).param("terminal", terminal(result.status())).param("interval", settings().intervalMinutes())
                    .param("id", candidate.id()).update();
            return result;
        } catch (RuntimeException exception) {
            jdbc.sql("""
                    UPDATE shipments SET last_reconciled_at=UTC_TIMESTAMP(),
                        next_reconcile_at=DATE_ADD(UTC_TIMESTAMP(),INTERVAL :interval MINUTE),
                        reconciliation_failure_count=reconciliation_failure_count+1,
                        last_reconcile_error=:error WHERE id=:id
                    """).param("interval", settings().intervalMinutes()).param("error", safeMessage(exception))
                    .param("id", candidate.id()).update();
            throw exception;
        }
    }

    private boolean acquire(boolean scheduled) {
        String due = scheduled ? " AND enabled=1 AND (next_run_at IS NULL OR next_run_at<=UTC_TIMESTAMP())" : "";
        return jdbc.sql("""
                UPDATE shipping_reconciliation_settings SET lease_until=DATE_ADD(UTC_TIMESTAMP(),INTERVAL 15 MINUTE),
                    last_started_at=UTC_TIMESTAMP(),last_error=NULL,
                    next_run_at=CASE WHEN enabled=1 THEN DATE_ADD(UTC_TIMESTAMP(),INTERVAL interval_minutes MINUTE)
                                     ELSE next_run_at END
                WHERE id=1 AND (lease_until IS NULL OR lease_until<UTC_TIMESTAMP())
                """ + due).update() == 1;
    }

    private List<Candidate> candidates(int limit, boolean dueOnly) {
        String due = dueOnly ? " AND (s.next_reconcile_at IS NULL OR s.next_reconcile_at<=UTC_TIMESTAMP())" : "";
        return jdbc.sql("""
                SELECT s.id,s.awb_code,s.status,o.order_number
                FROM shipments s JOIN orders o ON o.id=s.order_id
                WHERE s.provider='SHIPROCKET' AND s.awb_code IS NOT NULL
                  AND s.status NOT IN ('DELIVERED','CANCELLED','RTO_DELIVERED','RETURN_DELIVERED',
                    'LOST','DESTROYED','DISPOSED_OFF')
                """ + due + " ORDER BY COALESCE(s.next_reconcile_at,s.updated_at),s.id LIMIT :limit")
                .param("limit", limit).query((rs, n) -> candidate(rs)).list();
    }

    private Candidate candidate(long shipmentId) {
        return jdbc.sql("""
                SELECT s.id,s.awb_code,s.status,o.order_number
                FROM shipments s JOIN orders o ON o.id=s.order_id
                WHERE s.id=:id AND s.provider='SHIPROCKET' AND s.awb_code IS NOT NULL
                """).param("id", shipmentId).query((rs, n) -> candidate(rs)).optional()
                .orElseThrow(() -> ApiException.notFound("Shipment"));
    }

    private void releaseWithError(RuntimeException exception) {
        jdbc.sql("""
                UPDATE shipping_reconciliation_settings SET last_completed_at=UTC_TIMESTAMP(),
                    last_error=:error,lease_until=NULL,updated_at=UTC_TIMESTAMP() WHERE id=1
                """).param("error", safeMessage(exception)).update();
    }

    private void requireShiprocket() {
        if (!properties.shiprocketMode() || !properties.available()) throw new ApiException(
                HttpStatus.SERVICE_UNAVAILABLE, "SHIPROCKET_RECONCILIATION_UNAVAILABLE",
                "Shiprocket reconciliation is not available in the current shipping mode");
    }

    static boolean terminal(String status) { return status != null && TERMINAL.contains(status); }

    private static String safeMessage(Throwable throwable) {
        String message = throwable.getMessage();
        if (message == null || message.isBlank()) message = throwable.getClass().getSimpleName();
        return message.length() > 1000 ? message.substring(0, 1000) : message;
    }

    private static Candidate candidate(ResultSet rs) throws SQLException {
        return new Candidate(rs.getLong("id"), rs.getString("order_number"),
                rs.getString("awb_code"), rs.getString("status"));
    }

    private static ReconciliationSettingsResponse settings(ResultSet rs) throws SQLException {
        return new ReconciliationSettingsResponse(rs.getBoolean("enabled"), rs.getInt("interval_minutes"),
                rs.getInt("batch_size"), instant(rs, "last_started_at"), instant(rs, "last_completed_at"),
                instant(rs, "next_run_at"), rs.getInt("last_attempted"), rs.getInt("last_succeeded"),
                rs.getInt("last_failed"), rs.getString("last_error"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        var value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private record Candidate(long id, String orderNumber, String awb, String status) {}
}
