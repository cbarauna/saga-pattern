package com.saga.camel.order.infrastructure;

import com.saga.camel.order.application.CheckoutRequest;
import com.saga.camel.order.application.PendingRiskStore;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;

@Repository
class JdbcPendingRiskStore implements PendingRiskStore {

    private final JdbcClient jdbc;
    private final JsonMapper json;

    JdbcPendingRiskStore(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public void save(CheckoutRequest request) {
        jdbc.sql("""
                        INSERT INTO pending_risk_checkouts (order_id, checkout_request)
                        VALUES (:orderId, CAST(:request AS JSONB))
                        ON CONFLICT (order_id) DO UPDATE SET checkout_request = EXCLUDED.checkout_request,
                                                             created_at = now()
                        """)
                .param("orderId", request.orderId())
                .param("request", json.writeValueAsString(request))
                .update();
    }

    @Override
    public Optional<CheckoutRequest> remove(String orderId) {
        return jdbc.sql("DELETE FROM pending_risk_checkouts WHERE order_id = :orderId RETURNING checkout_request")
                .param("orderId", orderId)
                .query(String.class)
                .optional()
                .map(body -> json.readValue(body, CheckoutRequest.class));
    }
}
