# Java + Spring + Camel — orquestração

Cenário piloto da evolução do projeto: as melhorias (contêineres, telemetria, banco de dados, retry e notificações) são feitas aqui primeiro e depois replicadas nos outros cenários.

| Serviço | Porta | Papel |
| --- | --- | --- |
| [order-service](./order-service/) | `8081` | Orquestrador da saga (Apache Camel) |
| [inventory-service](./inventory-service/) | `8082` | Reserva e devolução de estoque |
| [payment-service](./payment-service/) | `8083` | Cobrança |
| [risk-service](./risk-service/) | `8084` | Análise de risco e webhook do bureau |

## Execução com Docker

Cada serviço tem um `Dockerfile` multi-stage (build com Maven, imagem final só com o JRE, usuário sem root e jar em camadas). Para subir o cenário completo:

```bash
docker compose up --build
```

Os serviços se encontram pelo nome (`http://inventory-service:8082`), da mesma forma que vão se encontrar pelo DNS dos `Service` no Kubernetes. Por isso não há registro de serviços (Eureka): os endereços chegam por variáveis de ambiente.

Se alguma porta padrão já estiver ocupada na máquina, troque só a porta publicada no host:

```bash
INVENTORY_HOST_PORT=18082 docker compose up --build
```

As variáveis disponíveis são `ORDER_HOST_PORT`, `INVENTORY_HOST_PORT`, `PAYMENT_HOST_PORT` e `RISK_HOST_PORT`.

## Saúde dos serviços

Todos os serviços expõem os endpoints do Actuator usados pelas probes do Kubernetes:

- `GET /actuator/health/liveness`
- `GET /actuator/health/readiness`

O desligamento é gracioso: requisições em andamento têm até 20 segundos para terminar.
