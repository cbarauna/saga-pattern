# Payment service — orquestração Camel

Processa a cobrança depois da aprovação da análise de risco. Os registros de pagamento são mantidos em memória.

## Execução

- Porta HTTP: `8083`

```bash
mvn spring-boot:run
```

## Endpoint

- `POST /payments/charge`: aprova a cobrança ou retorna HTTP 422 quando `simulatePaymentFailure` é verdadeiro.

Este serviço nunca é chamado enquanto o pedido está em `AWAITING_RISK`.

