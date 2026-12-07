# Inventory service — orquestração Camel

Guarda o estoque no PostgreSQL e oferece as operações locais de reserva e compensação. A migração inicial (Flyway) cria o produto `PS5` com cinco unidades.

## Execução

- Porta HTTP: `8082`
- Banco: `jdbc:postgresql://localhost:5433/inventory` (usuário e senha `inventory`)

```bash
docker compose -f ../docker-compose.yml up -d inventory-db
mvn spring-boot:run
```

| Variável | Padrão | Uso |
| --- | --- | --- |
| `INVENTORY_DB_URL` | `jdbc:postgresql://localhost:5433/inventory` | URL JDBC |
| `INVENTORY_DB_USER` | `inventory` | Usuário |
| `INVENTORY_DB_PASSWORD` | `inventory` | Senha |
| `INVENTORY_DB_POOL_SIZE` | `10` | Conexões no pool (Hikari) |

## Modelo

- `products`: saldo disponível por produto. A baixa é um `UPDATE` condicional (`available_stock >= quantidade`), então duas reservas concorrentes nunca vendem além do saldo.
- `reservations`: uma linha por pedido (`order_id` é a chave), com status `RESERVED` ou `RELEASED`.

## Endpoints

| Endpoint | Resultado (`status` no corpo) | HTTP |
| --- | --- | --- |
| `POST /inventory/reserve` | `RESERVED`: estoque baixado agora | 200 |
| | `ALREADY_RESERVED`: o pedido já tinha reserva, nada muda | 200 |
| | `INSUFFICIENT_STOCK`: saldo insuficiente ou produto inexistente | 422 |
| | `ALREADY_RELEASED`: o pedido já foi compensado | 409 |
| `POST /inventory/release` | `RELEASED`: devolve a quantidade que foi reservada | 200 |
| | `ALREADY_RELEASED`: devolução repetida, nada muda | 200 |
| | `NOTHING_TO_RELEASE`: não havia reserva, nada é devolvido | 200 |
| `GET /inventory/{productId}` | Quantidade disponível (0 para produto inexistente) | 200 |

As duas operações são idempotentes por `orderId`, então o orquestrador pode repeti-las com segurança. O orquestrador registra `release` como compensação, e o Camel a chama mesmo quando a própria reserva falhou. Nesse caso o pedido fica marcado como `RELEASED` sem devolver nada, e uma reserva que chegue atrasada com o mesmo `orderId` é recusada com 409.

## Testes

Os testes sobem um PostgreSQL com Testcontainers, então precisam do Docker rodando:

```bash
mvn test
```

## OpenAPI

- Swagger UI: [http://localhost:8082/docs](http://localhost:8082/docs)
- JSON: [http://localhost:8082/openapi](http://localhost:8082/openapi)
- YAML: [http://localhost:8082/openapi.yaml](http://localhost:8082/openapi.yaml)
