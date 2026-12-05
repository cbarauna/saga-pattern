# Risk service — orquestração Camel

Simula a integração HTTP com um bureau de risco. Pode aprovar ou rejeitar imediatamente, ou guardar uma análise pendente até a chegada do webhook.

## Execução

- Porta HTTP: `8084`

```bash
mvn spring-boot:run
```

## Endpoints

- `POST /risk/analyze`: recebe a solicitação do orquestrador.
- `POST /risk/webhook`: recebe o resultado tardio do bureau e o encaminha para a `callbackUrl` registrada.

Exemplo de webhook:

```json
{"orderId":"ord-1","approved":true,"reason":"Approved by bureau"}
```

A correlação pendente permanece em memória até o callback ser entregue com sucesso.

## OpenAPI

- Swagger UI: [http://localhost:8084/docs](http://localhost:8084/docs)
- JSON: [http://localhost:8084/openapi](http://localhost:8084/openapi)
- YAML: [http://localhost:8084/openapi.yaml](http://localhost:8084/openapi.yaml)

