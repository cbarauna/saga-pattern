# Payment service — coreografia Go

Worker RabbitMQ que cobra o pedido apenas depois da aprovação de risco.

## Execução

- Sem porta HTTP
- Dependência: RabbitMQ

```bash
go run .
```

## Eventos

- Consome `risk.approved`.
- Publica `payment.completed` ou `payment.failed`.

A flag `simulatePaymentFailure` permite testar a compensação depois de uma aprovação de risco.

