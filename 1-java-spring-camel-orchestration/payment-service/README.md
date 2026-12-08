# Payment service — orquestração Camel

Processa a cobrança depois da aprovação da análise de risco. Os registros de pagamento são mantidos em memória.

## Execução

- Porta HTTP: `8083`

```bash
mvn spring-boot:run
```

## Endpoint

- `POST /payments/charge`: aprova a cobrança ou retorna HTTP 422 quando `simulatePaymentFailure` é verdadeiro.

A cobrança é idempotente por `paymentAttemptId` (ou pelo `orderId`, quando ele não vem): uma chamada repetida (retry do orquestrador) recebe o resultado da primeira, sem cobrar de novo. Quando o cliente troca a forma de pagamento, o orquestrador manda outra tentativa (`<orderId>-2`, `<orderId>-3`), que é cobrada normalmente.

`simulateTransientFailures` (opcional) faz as primeiras N chamadas do pedido responderem 503 antes de processar, para testar o retry.

Este serviço nunca é chamado enquanto o pedido está em `AWAITING_RISK`.

## OpenAPI

- Swagger UI: [http://localhost:8083/docs](http://localhost:8083/docs)
- JSON: [http://localhost:8083/openapi](http://localhost:8083/openapi)
- YAML: [http://localhost:8083/openapi.yaml](http://localhost:8083/openapi.yaml)

