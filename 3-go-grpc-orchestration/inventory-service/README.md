# Inventory service — Go e gRPC

Controla estoque e reservas em memória com proteção por `sync.RWMutex`.

## Execução

- Porta gRPC: `50052`

```bash
go run .
```

## RPCs

- `ReserveStock`: reserva unidades para o pedido.
- `ReleaseStock`: remove a reserva e devolve as unidades.

O `PS5` começa com cinco unidades. Rejeição de risco e falha de pagamento acionam `ReleaseStock`.

