# Risk service — Go e HTTP

Adapta a comunicação com o bureau de risco. A chamada inicial é síncrona, mas a decisão pode permanecer pendente e ser entregue depois por webhook.

## Execução

- Porta HTTP: `8102`

```bash
go run .
```

## Endpoints

- `POST /risk/analyze`: retorna `APPROVED`, `REJECTED` ou `PENDING`.
- `POST /risk/webhook`: conclui uma análise pendente e encaminha o resultado à callback do orquestrador.

O callback padrão do cenário é `http://localhost:8101/orders/risk-webhook`. Correlações pendentes ficam em memória.

## OpenAPI

- Swagger UI: [http://localhost:8102/docs](http://localhost:8102/docs)
- YAML: [http://localhost:8102/openapi.yaml](http://localhost:8102/openapi.yaml)
- Fonte versionada: [`openapi.yaml`](./openapi.yaml)

