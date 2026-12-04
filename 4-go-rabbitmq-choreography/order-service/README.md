# Order service — coreografia Go

Recebe o checkout por HTTP, persiste o pedido em memória e inicia a saga publicando `order.created`.

## Execução

- Porta HTTP: `8111`
- Dependência: RabbitMQ

```bash
go run .
```

## Endpoints

- `POST /orders/checkout`: retorna HTTP 202.
- `GET /orders/{orderId}`: consulta o estado.

## Eventos consumidos

- `risk.pending` → `AWAITING_RISK`
- `payment.completed` → `CONFIRMED`
- `inventory.failed`, `risk.rejected` ou `payment.failed` → `CANCELLED`

