# Inventory service — coreografia Go

Worker RabbitMQ responsável por reserva e compensação de estoque.

## Execução

- Sem porta HTTP
- Dependência: RabbitMQ

```bash
go run .
```

## Eventos

- Consome `order.created`.
- Publica `inventory.reserved` ou `inventory.failed`.
- Consome `risk.rejected` e `payment.failed` para liberar a reserva.

O estoque em memória começa com cinco unidades de `PS5`.

