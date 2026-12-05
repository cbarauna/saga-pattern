# Order service — orquestrador Camel

Coordena o checkout com Apache Camel Saga. Cria o pedido, reserva estoque, solicita análise de risco, cobra o pagamento e confirma o pedido. Em falhas, executa as compensações em ordem reversa.

## Execução

- Porta HTTP: `8081`
- Dependências: `inventory-service` em `8082`, `payment-service` em `8083` e `risk-service` em `8084`

```bash
mvn spring-boot:run
```

Variáveis opcionais:

- `INVENTORY_SERVICE_URL`: padrão `http://localhost:8082`
- `PAYMENT_SERVICE_URL`: padrão `http://localhost:8083`
- `RISK_SERVICE_URL`: padrão `http://localhost:8084`
- `RISK_CALLBACK_URL`: padrão `http://localhost:8081/orders/risk-webhook`

## Endpoints

- `POST /orders/checkout`: inicia a saga.
- `GET /orders/{orderId}`: consulta o pedido em memória.
- `POST /orders/risk-webhook`: callback usado pelo serviço de risco.

Um checkout pendente retorna HTTP 202 e status `AWAITING_RISK`. O pagamento só é chamado depois do webhook aprovado.

## OpenAPI

- Swagger UI: [http://localhost:8081/docs](http://localhost:8081/docs)
- JSON: [http://localhost:8081/openapi](http://localhost:8081/openapi)
- YAML: [http://localhost:8081/openapi.yaml](http://localhost:8081/openapi.yaml)

