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

