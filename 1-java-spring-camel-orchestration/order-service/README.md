# Order service — orquestrador Camel

Coordena o checkout com Apache Camel Saga. Cria o pedido, reserva estoque, solicita análise de risco, cobra o pagamento e confirma o pedido. Em falhas, executa as compensações em ordem reversa.

## Execução

- Porta HTTP: `8081`
- Dependências: `inventory-service` em `8082`, `payment-service` em `8083` e `risk-service` em `8084`

```bash
docker compose -f ../docker-compose.yml up -d order-db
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
- `ORDER_DB_URL`, `ORDER_DB_USER`, `ORDER_DB_PASSWORD`: padrão `jdbc:postgresql://localhost:5434/orders`, `orders`, `orders`
- `PAYMENT_METHOD_TIMEOUT`: prazo para enviar outra forma de pagamento, padrão `15m`
- `PAYMENT_METHOD_MAX_ATTEMPTS`: tentativas de pagamento por pedido, padrão `3`
- `PAYMENT_METHOD_EXPIRY_CHECK_INTERVAL`: intervalo do job de expiração (forma de pagamento e risco), padrão `30s`
- `RISK_DECISION_TIMEOUT`: prazo para o webhook do bureau chegar; depois dele o pedido é cancelado e o estoque devolvido, padrão `30m`
- `PAYMENT_LINK_SECRET`: chave que assina o link de troca de pagamento (troque fora do ambiente local)
- `ORDER_PUBLIC_URL`: endereço usado no link, padrão `http://localhost:8081`
- `RABBITMQ_HOST` / `RABBITMQ_PORT`: broker dos eventos do pedido, padrão `localhost` / `5673`
- `OUTBOX_RELAY_INTERVAL`: intervalo do relay que publica o outbox, padrão `1s`

## Endpoints

- `POST /orders/checkout`: inicia a saga.
- `GET /orders/{orderId}`: consulta o pedido.
- `POST /orders/{orderId}/payment-method?token=...`: envia outra forma de pagamento para um pedido em `AWAITING_PAYMENT_METHOD`.
- `POST /orders/risk-webhook`: callback interno usado pelo serviço de risco (não passa pelo Ingress).

Um checkout pendente retorna HTTP 202 e status `AWAITING_RISK`. O pagamento só é chamado depois do webhook aprovado. Sem webhook em `RISK_DECISION_TIMEOUT`, o pedido é cancelado; veja [Prazo da análise de risco](../README.md#prazo-da-análise-de-risco).

O checkout aceita `customerEmail` (opcional), destinatário das notificações. Cada mudança relevante do pedido gera um evento (`order.received`, `order.confirmed`, `order.payment-action-required`, `order.cancelled`) gravado no outbox e publicado no RabbitMQ; veja [Notificações](../README.md#notificações).

Pagamento recusado ou risco negado retornam HTTP 202 e status `AWAITING_PAYMENT_METHOD`, com `paymentMethodUrl` e `paymentMethodDeadline`. O fluxo está descrito no [README do cenário](../README.md#troca-da-forma-de-pagamento).

Respostas de um checkout cancelado (a mensagem nunca expõe detalhes internos):

| HTTP | Causa | Mensagem |
| --- | --- | --- |
| 422 | Estoque insuficiente | `Insufficient stock for the requested quantity.` |
| 422 | Tentativas de pagamento esgotadas | `The payment could not be completed and the order was cancelled.` |
| 409 | `orderId` já usado | `An order with this id already exists.` |
| 503 | Serviço indisponível após as tentativas | `A required service is temporarily unavailable. ...` |

A recusa de risco não é revelada ao cliente; o motivo real fica só no log.

Os testes sobem um PostgreSQL com Testcontainers, então `mvn test` precisa do Docker rodando. Os retries e o mapeamento das falhas estão descritos no [README do cenário](../README.md#retry-e-idempotência).

## OpenAPI

- Swagger UI: [http://localhost:8081/docs](http://localhost:8081/docs)
- JSON: [http://localhost:8081/openapi](http://localhost:8081/openapi)
- YAML: [http://localhost:8081/openapi.yaml](http://localhost:8081/openapi.yaml)

