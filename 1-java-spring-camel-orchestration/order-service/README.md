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
- `SAGA_RETRY_MAX_ATTEMPTS`: tentativas por chamada externa, padrão `3`
- `SAGA_RETRY_INITIAL_DELAY_MS`: espera antes da segunda tentativa, dobrada a cada nova, padrão `200`
- `HTTP_CONNECT_TIMEOUT_MS` e `HTTP_RESPONSE_TIMEOUT_MS`: padrão `2000` e `5000`

## Endpoints

- `POST /orders/checkout`: inicia a saga.
- `GET /orders/{orderId}`: consulta o pedido em memória.
- `POST /orders/risk-webhook`: callback usado pelo serviço de risco.

Um checkout pendente retorna HTTP 202 e status `AWAITING_RISK`. O pagamento só é chamado depois do webhook aprovado.

Respostas de um checkout cancelado (a mensagem nunca expõe detalhes internos):

| HTTP | Causa | Mensagem |
| --- | --- | --- |
| 422 | Estoque insuficiente | `Insufficient stock for the requested quantity.` |
| 422 | Pagamento recusado | `Payment declined. Try another payment method.` |
| 422 | Análise de risco recusada | `The payment could not be completed. Try another payment method.` |
| 409 | Pedido já cancelado | `This order was already cancelled.` |
| 503 | Serviço indisponível após as tentativas | `A required service is temporarily unavailable. ...` |

A recusa de risco não é revelada ao cliente; o motivo real fica só no log. Os retries e o mapeamento das falhas estão descritos no [README do cenário](../README.md#retry-e-idempotência).

## OpenAPI

- Swagger UI: [http://localhost:8081/docs](http://localhost:8081/docs)
- JSON: [http://localhost:8081/openapi](http://localhost:8081/openapi)
- YAML: [http://localhost:8081/openapi.yaml](http://localhost:8081/openapi.yaml)

