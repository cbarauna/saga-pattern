# Order service — coreografia Java

Expõe o checkout, cria o pedido em memória e publica `order.created`. O estado muda a partir dos eventos dos demais participantes, sem orquestrador central.

## Execução

- Porta HTTP: `8091`
- Dependência: RabbitMQ em `localhost:5672`

```bash
mvn spring-boot:run
```

## Endpoints

- `POST /orders/checkout`: cria o pedido e retorna HTTP 202.
- `GET /orders/{orderId}`: consulta o estado assíncrono.

## Eventos consumidos

- `risk.pending` → `AWAITING_RISK`
- `payment.completed` → `CONFIRMED`
- `inventory.failed`, `risk.rejected` ou `payment.failed` → `CANCELLED`

## OpenAPI

- Swagger UI: [http://localhost:8091/docs](http://localhost:8091/docs)
- JSON: [http://localhost:8091/openapi](http://localhost:8091/openapi)
- YAML: [http://localhost:8091/openapi.yaml](http://localhost:8091/openapi.yaml)

