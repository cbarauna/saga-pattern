# Orchestrator — Go e gRPC

Expõe a API HTTP de checkout e coordena os serviços internos por gRPC. A integração com o bureau de risco é HTTP, pois representa uma dependência externa que pode responder por webhook.

## Execução

- Porta HTTP: `8101`
- gRPC: pedidos `50051`, estoque `50052`, pagamentos `50053`
- Risk service: `http://localhost:8102`

```bash
go run .
```

Variáveis opcionais:

- `RISK_SERVICE_URL`
- `RISK_CALLBACK_URL`

## Endpoints

- `POST /orders/checkout`
- `POST /orders/risk-webhook`

Uma resposta de risco pendente é guardada em memória e retorna HTTP 202 com `AWAITING_RISK`. O webhook retoma cobrança e confirmação ou executa estoque/pedido como compensação.

## OpenAPI

- Swagger UI: [http://localhost:8101/docs](http://localhost:8101/docs)
- YAML: [http://localhost:8101/openapi.yaml](http://localhost:8101/openapi.yaml)
- Fonte versionada: [`openapi.yaml`](./openapi.yaml)

