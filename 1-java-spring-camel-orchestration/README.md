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

As variáveis disponíveis são `ORDER_HOST_PORT`, `INVENTORY_HOST_PORT`, `PAYMENT_HOST_PORT`, `RISK_HOST_PORT`, `GRAFANA_HOST_PORT`, `OTLP_GRPC_HOST_PORT`, `OTLP_HTTP_HOST_PORT` e `INVENTORY_DB_HOST_PORT`.

## Banco de dados do inventory

O estoque fica num PostgreSQL próprio do inventory-service (`inventory-db` no compose), com o schema criado pelo Flyway na subida. O volume `inventory-db-data` mantém o saldo entre reinícios; `docker compose down -v` apaga tudo e volta à carga inicial (`PS5` com 5 unidades).

No host o banco fica em `localhost:5433`, para não disputar a `5432` com outro Postgres. Para rodar o serviço pelo Maven, suba só o banco:

```bash
docker compose up -d inventory-db
```

Reserva e devolução são idempotentes por `orderId`, o que prepara o retry da próxima fase. Os detalhes estão no [README do inventory-service](./inventory-service/README.md).

## Retry e idempotência

Toda chamada externa tem até 3 tentativas no total, com espera crescente entre elas (200 ms e 400 ms por padrão):

- do orquestrador para inventory, risk e payment, inclusive nas compensações (Camel `onException` com redelivery);
- do risk-service para o callback do orquestrador (`RetryTemplate` do Spring).

Só falhas temporárias são repetidas: erro de rede, timeout ou resposta 5xx. Uma resposta 4xx (estoque insuficiente, pagamento recusado) e a recusa de risco são decisões de negócio e encerram a saga na hora. Esgotadas as tentativas, a saga compensa o pedido e o checkout responde 503.

Repetir uma chamada é seguro porque os serviços são idempotentes por `orderId`:

| Serviço | Chamada repetida |
| --- | --- |
| inventory | Não reserva nem devolve estoque de novo |
| payment | Devolve o resultado da primeira cobrança, sem cobrar outra vez |
| risk | Mantém o callback registrado na primeira análise |
| order (webhook de risco) | Responde com o estado atual do pedido, sem reprocessar |

Para ver o retry em ação, `simulatePaymentTransientFailures` faz o payment responder 503 nas primeiras chamadas do pedido:

```bash
curl -X POST localhost:8081/orders/checkout -H 'Content-Type: application/json' -d '{
  "orderId":"retry-1","productId":"PS5","quantity":1,"amount":100,
  "simulatePaymentFailure":false,"simulateRiskPending":false,"simulateRiskRejection":false,
  "simulatePaymentTransientFailures":2}'
```

Com `2` o pedido é confirmado na terceira tentativa; com `3` ou mais ele é cancelado com 503. As tentativas aparecem no log do order-service como `Falha temporária (...); tentativa N de 3`.

## Telemetria e rastreio do pedido

Os quatro serviços usam OpenTelemetry (starter do Spring Boot e `camel-observation` no orquestrador). Traces, logs e métricas vão por OTLP para o [Grafana LGTM](https://github.com/grafana/docker-otel-lgtm), que sobe junto no compose:

- Grafana: [localhost:3000](http://localhost:3000)
- Receptor OTLP: `4317` (gRPC) e `4318` (HTTP)

O `orderId` entra como *baggage* no checkout e no webhook do bureau. Ele viaja nos headers W3C para os outros serviços, vira atributo dos spans e aparece em todos os logs. Por isso o pedido pode ser encontrado no Grafana (menu **Explore**):

| Fonte | Consulta |
| --- | --- |
| Tempo (traces) | `{ span.orderId = "ord-1001" }` |
| Loki (logs) | `{service_name=~"camel-.+"} \| orderId="ord-1001"` |

Um pedido com risco pendente aparece em dois traces: o do checkout e o do webhook do bureau, que chega depois por fora do fluxo original.

No compose, os logs saem em JSON (formato ECS) com `traceId`, `spanId` e `orderId`. Rodando com `mvn spring-boot:run`, saem em texto, com o traceId entre colchetes.

| Variável | Padrão | Efeito |
| --- | --- | --- |
| `OTEL_EXPORTER_OTLP_ENDPOINT` | — | Endereço do coletor OTLP. Sem ela, traces e logs não são exportados. |
| `OTLP_METRICS_EXPORT_ENABLED` | `false` | Liga a exportação de métricas (o compose liga). |
| `TRACING_SAMPLING_PROBABILITY` | `1.0` | Fração de requisições rastreadas. |
| `LOGGING_STRUCTURED_FORMAT_CONSOLE` | — | `ecs` para logs em JSON no console. |

## Saúde dos serviços

Todos os serviços expõem os endpoints do Actuator usados pelas probes do Kubernetes:

- `GET /actuator/health/liveness`
- `GET /actuator/health/readiness` (no inventory, inclui o banco: sem conexão ele sai do balanceamento)

O desligamento é gracioso: requisições em andamento têm até 20 segundos para terminar.
