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

## OpenAPI

- Swagger UI: [http://localhost:8111/docs](http://localhost:8111/docs)
- YAML: [http://localhost:8111/openapi.yaml](http://localhost:8111/openapi.yaml)
- Fonte versionada: [`openapi.yaml`](./openapi.yaml)

