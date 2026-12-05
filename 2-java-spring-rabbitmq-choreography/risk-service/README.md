# Risk service — coreografia Java

Consome reservas de estoque e transforma a decisão do bureau em eventos de domínio.

## Execução

- Porta HTTP: `8094`
- Dependência: RabbitMQ

```bash
mvn spring-boot:run
```

## Fluxo

- Consome `inventory.reserved`.
- Publica `risk.approved`, `risk.rejected` ou `risk.pending`.
- `POST /risk/webhook` conclui uma análise pendente e publica o evento final.

```json
{"orderId":"ord-1","approved":false,"reason":"Risk score above threshold"}
```

Pedidos pendentes ficam correlacionados em memória pelo `orderId`.

## OpenAPI

- Swagger UI: [http://localhost:8094/docs](http://localhost:8094/docs)
- JSON: [http://localhost:8094/openapi](http://localhost:8094/openapi)
- YAML: [http://localhost:8094/openapi.yaml](http://localhost:8094/openapi.yaml)

