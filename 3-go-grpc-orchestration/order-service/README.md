# Order service — Go e gRPC

Mantém pedidos em memória e implementa as operações gRPC usadas pelo orquestrador.

## Execução

- Porta gRPC: `50051`

```bash
go run .
```

## RPCs

- `CreateOrder`: cria o pedido como `PENDING`.
- `ConfirmOrder`: muda o pedido para `CONFIRMED`.
- `CancelOrder`: compensação que muda o pedido para `CANCELLED`.

A confirmação só é chamada depois da aprovação do risco e do pagamento.

