# Inventory service — coreografia Java

Reserva estoque quando recebe `order.created` e publica o resultado para o restante da saga.

## Execução

- Porta HTTP: `8092`
- Dependência: RabbitMQ

```bash
mvn spring-boot:run
```

## Eventos

- Consome `order.created`.
- Publica `inventory.reserved` ou `inventory.failed`.
- Consome `risk.rejected` e `payment.failed` para devolver o estoque.

O produto `PS5` começa com cinco unidades. `GET /inventory/{productId}` mostra o saldo atual.

## OpenAPI

- Swagger UI: [http://localhost:8092/docs](http://localhost:8092/docs)
- JSON: [http://localhost:8092/openapi](http://localhost:8092/openapi)
- YAML: [http://localhost:8092/openapi.yaml](http://localhost:8092/openapi.yaml)

