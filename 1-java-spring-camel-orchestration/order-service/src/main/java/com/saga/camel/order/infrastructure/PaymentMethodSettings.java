package com.saga.camel.order.infrastructure;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Regras do fluxo AWAITING_PAYMENT_METHOD.
 *
 * @param timeout             prazo para o cliente enviar outra forma de pagamento
 * @param maxAttempts         tentativas de pagamento por pedido, contando a primeira
 * @param expiryCheckInterval intervalo do job que cancela pedidos fora do prazo (também os de risco)
 * @param linkSecret          chave HMAC que assina o link de troca de pagamento
 * @param publicUrl           endereço público do order-service, usado para montar o link
 */
@ConfigurationProperties("order.payment-method")
public record PaymentMethodSettings(
        @DefaultValue("15m") Duration timeout,
        @DefaultValue("3") int maxAttempts,
        @DefaultValue("30s") Duration expiryCheckInterval,
        @DefaultValue(PaymentMethodSettings.DEV_SECRET) String linkSecret,
        @DefaultValue("http://localhost:8081") String publicUrl
) {
    public static final String DEV_SECRET = "dev-only-payment-link-secret-change-me";
}
