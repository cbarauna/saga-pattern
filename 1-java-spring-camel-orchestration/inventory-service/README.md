# Inventory service — orquestração Camel

Mantém o estoque em memória e oferece as operações locais de reserva e compensação. O produto `PS5` começa com cinco unidades.

## Execução

- Porta HTTP: `8082`

```bash
mvn spring-boot:run
```

## Endpoints

- `POST /inventory/reserve`: reserva estoque para um pedido.
- `POST /inventory/release`: devolve o estoque reservado.
- `GET /inventory/{productId}`: consulta a quantidade disponível.

O orquestrador registra `release` como compensação. Rejeição de risco ou falha de pagamento depois da reserva devolve o estoque.

## OpenAPI

- Swagger UI: [http://localhost:8082/docs](http://localhost:8082/docs)
- JSON: [http://localhost:8082/openapi](http://localhost:8082/openapi)
- YAML: [http://localhost:8082/openapi.yaml](http://localhost:8082/openapi.yaml)

