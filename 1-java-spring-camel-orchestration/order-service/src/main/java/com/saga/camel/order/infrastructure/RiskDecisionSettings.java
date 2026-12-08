package com.saga.camel.order.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Regras do estado AWAITING_RISK.
 *
 * @param timeout prazo para o bureau de risco responder pelo webhook; depois dele o
 *                pedido é cancelado e o estoque devolvido
 */
@ConfigurationProperties("order.risk-decision")
public record RiskDecisionSettings(@DefaultValue("30m") Duration timeout) {
}
