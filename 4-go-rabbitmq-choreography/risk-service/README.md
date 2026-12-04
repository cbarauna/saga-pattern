# Risk service — coreografia Go

Worker RabbitMQ e endpoint HTTP para integração assíncrona com o bureau.

## Execução

- Porta HTTP: `8112`
- Dependência: RabbitMQ

```bash
go run .
```

## Fluxo

- Consome `inventory.reserved`.
- Publica `risk.approved`, `risk.rejected` ou `risk.pending`.
- `POST /risk/webhook` conclui a análise pendente e publica o resultado final.

```json
{"orderId":"ord-1","approved":true,"reason":"Approved by bureau"}
```

A correlação é mantida em memória pelo `orderId`.

