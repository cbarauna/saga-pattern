# Java + Spring + Camel — orquestração

Cenário piloto da evolução do projeto: as melhorias (contêineres, telemetria, banco de dados, retry e notificações) são feitas aqui primeiro e depois replicadas nos outros cenários.

| Serviço | Porta | Papel |
| --- | --- | --- |
| [order-service](./order-service/) | `8081` | Orquestrador da saga (Apache Camel) |
| [inventory-service](./inventory-service/) | `8082` | Reserva e devolução de estoque |
| [payment-service](./payment-service/) | `8083` | Cobrança |
| [risk-service](./risk-service/) | `8084` | Análise de risco e webhook do bureau |
| [notification-service](./notification-service/) | `8085` | E-mails ao cliente a partir dos eventos do pedido |

Infraestrutura no compose: PostgreSQL por serviço, RabbitMQ (eventos), Mailpit (SMTP de testes) e Grafana LGTM (telemetria).

## Execução com Docker

Cada serviço tem um `Dockerfile` multi-stage (build com Maven, imagem final só com o JRE, usuário sem root com UID fixo 10001 e jar em camadas). Para subir o cenário completo:

```bash
docker compose up --build
```

Os serviços se encontram pelo nome (`http://inventory-service:8082`), da mesma forma que vão se encontrar pelo DNS dos `Service` no Kubernetes. Por isso não há registro de serviços (Eureka): os endereços chegam por variáveis de ambiente.

Se alguma porta padrão já estiver ocupada na máquina, troque só a porta publicada no host:

```bash
INVENTORY_HOST_PORT=18082 docker compose up --build
```

As variáveis disponíveis são `ORDER_HOST_PORT`, `INVENTORY_HOST_PORT`, `PAYMENT_HOST_PORT`, `RISK_HOST_PORT`, `GRAFANA_HOST_PORT`, `OTLP_GRPC_HOST_PORT`, `OTLP_HTTP_HOST_PORT`, `INVENTORY_DB_HOST_PORT`, `ORDER_DB_HOST_PORT`, `NOTIFICATION_HOST_PORT`, `NOTIFICATION_DB_HOST_PORT`, `RABBITMQ_HOST_PORT`, `RABBITMQ_UI_HOST_PORT`, `MAILPIT_UI_HOST_PORT` e `MAILPIT_SMTP_HOST_PORT`.

## Execução no Kubernetes

Os manifestos ficam em [`k8s/`](./k8s/), organizados com Kustomize (embutido no `kubectl`):

| Pasta | Conteúdo |
| --- | --- |
| `k8s/base/` | Deployment, Service e PodDisruptionBudget de cada serviço, e o ConfigMap `saga-camel-config` com os endereços e a telemetria |
| `k8s/overlays/local/` | Namespace `saga-camel`, Ingress, infraestrutura de desenvolvimento (PostgreSQL, RabbitMQ, Mailpit e Grafana LGTM) e os Secrets de teste |

Num cluster local (Docker Desktop com Kubernetes, kind ou minikube), gere as imagens e aplique o overlay:

```bash
docker compose build
```

```bash
kubectl apply -k k8s/overlays/local
```

```bash
kubectl -n saga-camel get pods -w
```

As imagens são `saga-camel/<serviço>:local` com `imagePullPolicy: IfNotPresent`. O Docker Desktop enxerga as imagens locais direto; no kind, carregue-as antes com `kind load docker-image saga-camel/order-service:local` (uma por serviço).

Para acessar de fora do cluster, há dois caminhos.

**Pelo Ingress.** O overlay cria o Ingress `saga-camel` no host `saga-camel.localhost`, que resolve para `127.0.0.1` sem mexer no `/etc/hosts`. Ele precisa de um Ingress controller no cluster (o Docker Desktop não traz um) e usa a classe padrão dele. Só o que é público passa:

| Caminho | Serviço | Uso |
| --- | --- | --- |
| `/orders/...` | order-service | Checkout, consulta do pedido e troca da forma de pagamento |
| `/risk/webhook` | risk-service | Resposta assíncrona do bureau de risco |

O Actuator, o OpenAPI e o callback interno `/orders/risk-webhook` ficam de fora. O Ingress não tem regra de bloqueio, então o callback ganha uma regra `Exact`, que vence o prefixo `/orders`, e vai para um backend sem essa rota (404). Com o Ingress em uso, troque `ORDER_PUBLIC_URL` no overlay para `http://saga-camel.localhost`, para o link do e-mail apontar para ele.

```bash
curl -X POST http://saga-camel.localhost/orders/checkout -H 'Content-Type: application/json' -d '{"orderId":"k8s-1","productId":"PS5","quantity":1,"amount":100,"simulatePaymentFailure":false,"simulateRiskPending":false,"simulateRiskRejection":false}'
```

**Por port-forward**, sem controller:

```bash
kubectl -n saga-camel port-forward svc/order-service 8081:8081
```

```bash
kubectl -n saga-camel port-forward svc/mailpit 8025:8025
```

```bash
kubectl -n saga-camel port-forward svc/lgtm 3000:3000
```

O que os manifestos já trazem:

- **Entrada única.** O Ingress expõe só os caminhos públicos; o resto fica dentro do cluster.
- **Descoberta pelo DNS dos Services.** `http://inventory-service:8082` resolve para os pods do inventory; não há Eureka.
- **Probes.** A `startupProbe` dá tempo à subida da JVM. A `livenessProbe` usa `/actuator/health/liveness` e a `readinessProbe` usa `/actuator/health/readiness`, que inclui o banco nos serviços com estado (e o RabbitMQ no notification).
- **Desligamento gracioso.** `preStop` espera 5 s para o pod sair dos endpoints antes de receber o SIGTERM, e o Spring tem até 20 s para terminar as requisições (`terminationGracePeriodSeconds: 40`). A ação `sleep` no `preStop` exige Kubernetes 1.30 ou mais novo.
- **Réplicas.** order, inventory e notification têm 2 réplicas, espalhadas entre nós e protegidas por PodDisruptionBudget. O estado deles fica no PostgreSQL; o outbox usa `FOR UPDATE SKIP LOCKED`, então as duas réplicas publicam sem duplicar. payment e risk ficam com 1 réplica porque guardam estado em memória (pagamentos já feitos e análises pendentes); para escalar, esse estado precisa ir para um banco.
- **Segurança.** Usuário sem root (UID 10001, também nos Dockerfiles), sistema de arquivos somente leitura com só `/tmp` gravável, nenhuma capability e `seccompProfile: RuntimeDefault`. O compose aplica as mesmas restrições.
- **Configuração.** Endereços e telemetria vêm do ConfigMap; senhas e a chave do link de pagamento vêm de Secrets (`order-db-credentials`, `inventory-db-credentials`, `notification-db-credentials`, `rabbitmq-credentials`, `payment-link-secret`).

O overlay `local` é só para desenvolvimento: os Secrets estão escritos no `kustomization.yaml` e a infraestrutura roda em pods simples com volumes de 1 GiB. Num ambiente real, crie um overlay próprio que:

- traga os Secrets de um cofre (External Secrets, Sealed Secrets) em vez do `secretGenerator`;
- use PostgreSQL e RabbitMQ gerenciados (ou operadores) e um coletor OpenTelemetry de verdade, ajustando `OTEL_EXPORTER_OTLP_ENDPOINT`;
- defina o host público e o TLS do Ingress (ou migre para a Gateway API), aponte `ORDER_PUBLIC_URL` para esse endereço e publique as imagens num registry, com tag por versão.

## Bancos de dados

Cada serviço com estado tem o seu PostgreSQL (um banco por serviço), com o schema criado pelo Flyway na subida:

| Serviço | Contêiner | Porta no host | O que guarda |
| --- | --- | --- | --- |
| inventory-service | `inventory-db` | `5433` | Saldo por produto e reservas por pedido |
| order-service | `order-db` | `5434` | Pedidos, tentativas de pagamento, checkouts aguardando o webhook de risco e o outbox de eventos |
| notification-service | `notification-db` | `5435` | Notificações enviadas, para não repetir e-mails |

As portas fogem da `5432` para não disputar com outro Postgres local (variáveis `*_DB_HOST_PORT`). Os volumes mantêm os dados entre reinícios; `docker compose down -v` apaga tudo.

### Inventory

O estoque fica num PostgreSQL próprio do inventory-service (`inventory-db` no compose), com o schema criado pelo Flyway na subida. O volume `inventory-db-data` mantém o saldo entre reinícios; `docker compose down -v` apaga tudo e volta à carga inicial (`PS5` com 5 unidades).

No host o banco fica em `localhost:5433`, para não disputar a `5432` com outro Postgres. Para rodar o serviço pelo Maven, suba só o banco:

```bash
docker compose up -d inventory-db
```

Reserva e devolução são idempotentes por `orderId`, o que torna o retry seguro. Os detalhes estão no [README do inventory-service](./inventory-service/README.md).

## Troca da forma de pagamento

Pagamento recusado ou análise de risco negada não cancelam mais o pedido. Ele vai para `AWAITING_PAYMENT_METHOD`, o estoque continua reservado e o checkout responde 202:

```json
{
  "orderId": "g2",
  "status": "AWAITING_PAYMENT_METHOD",
  "message": "The payment could not be completed. Try another payment method.",
  "paymentMethodUrl": "http://localhost:8081/orders/g2/payment-method?token=1.1796689469.7aCh...",
  "paymentMethodDeadline": "2026-12-08T00:24:29Z"
}
```

A mensagem é a mesma nos dois casos, então o cliente não fica sabendo (nem consegue deduzir) que a recusa foi da análise de risco. Para tentar de novo, envie a nova forma de pagamento ao link:

```bash
curl -X POST "<paymentMethodUrl>" -H 'Content-Type: application/json' -d '{"paymentMethod":"PIX"}'
```

- A nova forma passa por uma nova análise de risco e uma nova cobrança (`paymentAttemptId` = `<orderId>-<tentativa>`).
- O link é assinado (HMAC-SHA256 com `PAYMENT_LINK_SECRET`), vale só para aquele pedido e aquela tentativa, e expira junto com o prazo. Usado uma vez, deixa de valer (409). Adulterado ou expirado, é recusado (403); depois do prazo, 410.
- O prazo é `PAYMENT_METHOD_TIMEOUT` (padrão 15 min). Um job a cada `PAYMENT_METHOD_EXPIRY_CHECK_INTERVAL` (padrão 30 s) cancela os pedidos vencidos e devolve o estoque; se a devolução falhar, ele tenta de novo na próxima rodada.
- São até `PAYMENT_METHOD_MAX_ATTEMPTS` tentativas de pagamento (padrão 3, contando a primeira). Falhando todas, o pedido é cancelado e o estoque devolvido (422).
- `ORDER_PUBLIC_URL` é o endereço usado para montar o link. Na fase de notificação o link vai por e-mail; numa loja real ele apontaria para a página de pagamento do front-end, que chamaria este endpoint.

Para ver a expiração sem esperar 15 minutos:

```bash
PAYMENT_METHOD_TIMEOUT=20s PAYMENT_METHOD_EXPIRY_CHECK_INTERVAL=5s docker compose up --build
```

## Prazo da análise de risco

Quando o bureau responde `PENDING`, o pedido fica em `AWAITING_RISK` com o estoque reservado, esperando o webhook. Se o webhook não chegar em `RISK_DECISION_TIMEOUT` (padrão 30 min), o pedido é cancelado, o estoque é devolvido e o cliente recebe o e-mail de pedido cancelado.

- O prazo conta a partir de cada análise pendente: uma nova forma de pagamento que caia de novo em `PENDING` ganha um prazo novo.
- O mesmo job da troca de pagamento faz a checagem, no intervalo `PAYMENT_METHOD_EXPIRY_CHECK_INTERVAL`. Se a devolução do estoque falhar, ele tenta de novo na próxima rodada.
- Cancelar e descartar o checkout pendente é um único comando no banco, que disputa a mesma linha com o webhook. Só um dos dois fica com o pedido, mesmo com duas réplicas.
- Um webhook que chegue depois do prazo não retoma a saga: o order-service responde com o estado atual (`CANCELLED`) e não cobra nada.

Para ver o cancelamento sem esperar 30 minutos:

```bash
RISK_DECISION_TIMEOUT=20s PAYMENT_METHOD_EXPIRY_CHECK_INTERVAL=5s docker compose up --build
```

Faça um checkout com `"simulateRiskPending": true` e não envie o webhook: em cerca de 25 segundos o pedido fica `CANCELLED`.

## Notificações

O order-service publica eventos do pedido no RabbitMQ (exchange `order.events`, routing key = tipo do evento) e o notification-service envia um e-mail para cada um:

| Evento | Quando | E-mail ao cliente |
| --- | --- | --- |
| `order.received` | Checkout aceito | Pedido recebido |
| `order.confirmed` | Pagamento aprovado e pedido confirmado | Pedido processado com sucesso |
| `order.payment-action-required` | Pagamento recusado ou risco negado | Link para escolher outra forma de pagamento, com o prazo |
| `order.cancelled` | Sem estoque, prazo vencido (forma de pagamento ou bureau de risco), tentativas esgotadas ou serviço indisponível | Pedido cancelado |

O destinatário é o `customerEmail` do checkout (opcional; sem ele a notificação é registrada como `SKIPPED`):

```bash
curl -X POST localhost:8081/orders/checkout -H 'Content-Type: application/json' -d '{
  "orderId":"n-1","productId":"PS5","quantity":1,"amount":100,"customerEmail":"ana@clientes.example",
  "simulatePaymentFailure":true,"simulateRiskPending":false,"simulateRiskRejection":false}'
```

Os e-mails ficam no Mailpit: [http://localhost:8025](http://localhost:8025). O link do e-mail de troca de pagamento é o mesmo `paymentMethodUrl` da resposta do checkout.

**O motivo da recusa nunca sai do order-service.** O evento `order.payment-action-required` não tem campo de motivo, e o e-mail é o mesmo para pagamento recusado e risco negado.

**Nenhum evento se perde (transactional outbox).** O evento é gravado na tabela `outbox_events` na mesma transação que muda o pedido, e um relay o publica a cada segundo, marcando-o só depois da confirmação do broker. Com o RabbitMQ fora, o checkout continua funcionando e os eventos esperam no outbox.

**Nenhum e-mail sai duas vezes.** A entrega é "pelo menos uma vez", então um evento pode chegar repetido. O notification-service registra cada notificação por `dedupeKey` (pedido + tipo, e a tentativa no caso da troca de pagamento) antes de enviar e ignora a repetição. Se o SMTP falhar, a mensagem é tentada até 3 vezes e depois vai para a DLQ `notification.order-events.dlq`.

O trace do pedido continua no notification-service: o evento leva o `traceparent` de onde nasceu e o `orderId` como baggage.

## Retry e idempotência

Toda chamada externa tem até 3 tentativas no total, com espera crescente entre elas (200 ms e 400 ms por padrão):

- do orquestrador para inventory, risk e payment, inclusive nas compensações (Camel `onException` com redelivery);
- do risk-service para o callback do orquestrador (`RetryTemplate` do Spring).

Só falhas temporárias são repetidas: erro de rede, timeout ou resposta 5xx. Uma resposta 4xx (estoque insuficiente, pagamento recusado) e a recusa de risco são decisões de negócio e encerram a saga na hora. Esgotadas as tentativas, a saga compensa o pedido e o checkout responde 503.

Repetir uma chamada é seguro porque os serviços são idempotentes por `orderId`:

| Serviço | Chamada repetida |
| --- | --- |
| inventory | Não reserva nem devolve estoque de novo |
| payment | Devolve o resultado da primeira cobrança da mesma tentativa (`paymentAttemptId`), sem cobrar outra vez |
| risk | Mantém o callback registrado na primeira análise |
| order (webhook de risco) | Responde com o estado atual do pedido, sem reprocessar |
| notification | Não envia de novo o e-mail de um evento já notificado |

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
