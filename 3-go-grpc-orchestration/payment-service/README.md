# Payment service — Go e gRPC

Processa pagamentos em memória depois da aprovação do risco.

## Execução

- Porta gRPC: `50053`

```bash
go run .
```

## RPC

- `ChargePayment`: retorna `APPROVED` ou `FAILED`.

`simulate_payment_failure` permite exercitar a compensação do estoque e do pedido. O orquestrador não chama este RPC enquanto aguarda o webhook de risco.

