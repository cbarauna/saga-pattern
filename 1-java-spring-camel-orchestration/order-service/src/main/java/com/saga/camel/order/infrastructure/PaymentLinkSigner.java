package com.saga.camel.order.infrastructure;

import com.saga.camel.order.domain.Order;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

/**
 * Link de troca de forma de pagamento. O token é {@code tentativa.expiração.assinatura},
 * com HMAC-SHA256 sobre o orderId, a tentativa e a expiração: não pode ser forjado nem
 * reaproveitado em outro pedido, vale só para a tentativa que falhou (depois de usado,
 * a tentativa avança e ele deixa de valer) e expira junto com o prazo do pedido.
 */
@Component
class PaymentLinkSigner {

    private static final Logger log = LoggerFactory.getLogger(PaymentLinkSigner.class);
    private static final String ALGORITHM = "HmacSHA256";
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();

    private final SecretKeySpec key;
    private final String publicUrl;
    private final Clock clock;

    PaymentLinkSigner(PaymentMethodSettings settings, Clock clock) {
        if (PaymentMethodSettings.DEV_SECRET.equals(settings.linkSecret())) {
            log.warn("Usando a chave de desenvolvimento para assinar os links de pagamento; "
                    + "defina PAYMENT_LINK_SECRET fora do ambiente local");
        }
        this.key = new SecretKeySpec(settings.linkSecret().getBytes(StandardCharsets.UTF_8), ALGORITHM);
        this.publicUrl = settings.publicUrl().replaceAll("/+$", "");
        this.clock = clock;
    }

    String url(Order order) {
        String token = token(order.getOrderId(), order.getPaymentAttempts(), order.getPaymentMethodDeadline());
        return publicUrl + "/orders/" + URLEncoder.encode(order.getOrderId(), StandardCharsets.UTF_8)
                + "/payment-method?token=" + token;
    }

    String token(String orderId, int attempt, Instant expiresAt) {
        String payload = attempt + "." + expiresAt.getEpochSecond();
        return payload + "." + B64.encodeToString(sign(orderId + "|" + payload));
    }

    /** Devolve a tentativa do token se a assinatura confere e ele não expirou. */
    Optional<Integer> verify(String orderId, String token) {
        if (token == null) {
            return Optional.empty();
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return Optional.empty();
        }
        try {
            byte[] expected = sign(orderId + "|" + parts[0] + "." + parts[1]);
            byte[] given = Base64.getUrlDecoder().decode(parts[2]);
            if (!MessageDigest.isEqual(expected, given)) {
                return Optional.empty();
            }
            if (Instant.ofEpochSecond(Long.parseLong(parts[1])).isBefore(clock.instant())) {
                return Optional.empty();
            }
            return Optional.of(Integer.parseInt(parts[0]));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    private byte[] sign(String data) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HMAC indisponível", ex);
        }
    }
}
