package com.saga.camel.order.infrastructure;

import com.saga.camel.order.application.PaymentAttemptsExhaustedException;
import com.saga.camel.order.application.RiskRejectedException;
import org.apache.camel.http.base.HttpOperationFailedException;
import org.springframework.http.HttpStatus;

import java.io.IOException;

/**
 * Traduz a exceção que encerrou a saga numa resposta para o cliente.
 * A mensagem nunca expõe detalhes internos (ids do Camel, URLs) e a recusa
 * de risco aparece como uma falha genérica de pagamento.
 */
record CheckoutFailure(HttpStatus status, String logReason, String customerMessage, boolean unexpected) {

    static final String TRY_ANOTHER_PAYMENT = "The payment could not be completed. Try another payment method.";

    static CheckoutFailure from(Throwable error) {
        PaymentAttemptsExhaustedException exhausted = find(error, PaymentAttemptsExhaustedException.class);
        if (exhausted != null) {
            return business(HttpStatus.UNPROCESSABLE_CONTENT, "tentativas de pagamento esgotadas",
                    "The payment could not be completed and the order was cancelled.");
        }
        RiskRejectedException risk = find(error, RiskRejectedException.class);
        if (risk != null) {
            return business(HttpStatus.UNPROCESSABLE_CONTENT, "análise de risco recusada", TRY_ANOTHER_PAYMENT);
        }
        HttpOperationFailedException http = find(error, HttpOperationFailedException.class);
        if (http != null) {
            return fromHttp(http);
        }
        IOException io = find(error, IOException.class);
        if (io != null) {
            return unavailable(io.getClass().getSimpleName() + ": " + io.getMessage());
        }
        return new CheckoutFailure(HttpStatus.INTERNAL_SERVER_ERROR, "erro inesperado: " + error.getMessage(),
                "Checkout failed unexpectedly and was cancelled.", true);
    }

    private static CheckoutFailure fromHttp(HttpOperationFailedException http) {
        int code = http.getStatusCode();
        String uri = http.getUri() == null ? "" : http.getUri();
        if (code >= 500) {
            return unavailable("HTTP " + code + " em " + path(uri));
        }
        if (uri.contains("/inventory/") && code == 422) {
            return business(HttpStatus.UNPROCESSABLE_CONTENT, "estoque insuficiente",
                    "Insufficient stock for the requested quantity.");
        }
        if (uri.contains("/inventory/") && code == 409) {
            return business(HttpStatus.CONFLICT, "pedido já compensado no inventory",
                    "This order was already cancelled.");
        }
        if (uri.contains("/payments/") && code == 422) {
            return business(HttpStatus.UNPROCESSABLE_CONTENT, "pagamento recusado",
                    "Payment declined. Try another payment method.");
        }
        return new CheckoutFailure(HttpStatus.BAD_GATEWAY, "resposta inesperada HTTP " + code + " em " + path(uri),
                "Checkout failed and was cancelled.", true);
    }


    private static CheckoutFailure business(HttpStatus status, String logReason, String message) {
        return new CheckoutFailure(status, logReason, message, false);
    }

    private static CheckoutFailure unavailable(String logReason) {
        return new CheckoutFailure(HttpStatus.SERVICE_UNAVAILABLE, "serviço indisponível após as tentativas (" + logReason + ")",
                "A required service is temporarily unavailable. The order was cancelled; please try again later.", false);
    }

    private static String path(String uri) {
        int q = uri.indexOf('?');
        return q < 0 ? uri : uri.substring(0, q);
    }

    private static <T extends Throwable> T find(Throwable error, Class<T> type) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (type.isInstance(t)) {
                return type.cast(t);
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return null;
    }
}
