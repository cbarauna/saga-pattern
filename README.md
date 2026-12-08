# Saga pattern em Java e Go

Projeto de referência para estudar transações distribuídas com Saga Pattern em um checkout de e-commerce. O mesmo fluxo é implementado com **orquestração** e **coreografia**, em **Java** e **Go**, para permitir uma comparação direta entre as abordagens.

O checkout envolve quatro capacidades independentes:

- `order-service`: cria, confirma e cancela pedidos;
- `inventory-service`: reserva e devolve estoque;
- `risk-service`: integra com um bureau de risco, inclusive por resposta assíncrona via webhook;
- `payment-service`: cobra o pagamento somente depois da aprovação de risco.

## O problema demonstrado

Uma transação de checkout atravessa vários serviços, mas não existe uma transação ACID única envolvendo todos eles. Cada implementação coordena passos locais e executa ações compensatórias quando algo falha.

```text
Criar pedido
      |
Reservar estoque
      |
Analisar risco -------- resposta pendente --------+
      |                                             |
      | aprovado                         webhook aprovado/rejeitado
      |                                             |
Cobrar pagamento <---------------------------------+
      |
Confirmar pedido
```

Se o estoque, a análise de risco ou o pagamento falhar, o pedido é cancelado e o estoque reservado é devolvido. Quando o bureau responde `PENDING`, o pedido fica em `AWAITING_RISK`; pagamento e confirmação não são executados até a chegada do webhook.

## Implementações

| Cenário | Coordenação | Comunicação principal | Entrada | Risco/webhook |
| --- | --- | --- | --- | --- |
| [Java + Camel](./1-java-spring-camel-orchestration/) | Orquestração | HTTP + Apache Camel Saga | `localhost:8081` | `localhost:8084` |
| [Java + RabbitMQ](./2-java-spring-rabbitmq-choreography/) | Coreografia | Eventos RabbitMQ | `localhost:8091` | `localhost:8094` |
| [Go + gRPC](./3-go-grpc-orchestration/) | Orquestração | gRPC interno + HTTP externo | `localhost:8101` | `localhost:8102` |
| [Go + RabbitMQ](./4-go-rabbitmq-choreography/) | Coreografia | Eventos RabbitMQ | `localhost:8111` | `localhost:8112` |

Todos os cenários começam com cinco unidades do produto `PS5`. Os cenários 2, 3 e 4 usam armazenamento em memória thread-safe e não dependem de banco de dados.

O cenário [Java + Camel](./1-java-spring-camel-orchestration/) é o piloto da evolução para produção e já tem tudo que os outros ainda vão receber:

- Dockerfiles, `docker compose` e manifestos do Kubernetes com Kustomize (probes, Ingress, Secrets, réplicas e PodDisruptionBudget);
- telemetria com OpenTelemetry e Grafana LGTM, com o pedido rastreável pelo `orderId`;
- PostgreSQL com Flyway no order, no inventory e no notification;
- retry com backoff só para falhas temporárias, com serviços idempotentes;
- troca da forma de pagamento por link assinado, com prazo, e prazo para a resposta do bureau de risco;
- `notification-service` com transactional outbox, RabbitMQ, deduplicação e DLQ.

Os detalhes estão no [README do cenário](./1-java-spring-camel-orchestration/README.md).

## Documentação OpenAPI

Cada serviço HTTP publica documentação interativa em `/docs`.

| Serviço | Swagger UI | Especificação |
| --- | --- | --- |
| Java + Camel: order | [localhost:8081/docs](http://localhost:8081/docs) | [localhost:8081/openapi.yaml](http://localhost:8081/openapi.yaml) |
| Java + Camel: inventory | [localhost:8082/docs](http://localhost:8082/docs) | [localhost:8082/openapi.yaml](http://localhost:8082/openapi.yaml) |
| Java + Camel: payment | [localhost:8083/docs](http://localhost:8083/docs) | [localhost:8083/openapi.yaml](http://localhost:8083/openapi.yaml) |
| Java + Camel: risk | [localhost:8084/docs](http://localhost:8084/docs) | [localhost:8084/openapi.yaml](http://localhost:8084/openapi.yaml) |
| Java + Camel: notification | [localhost:8085/docs](http://localhost:8085/docs) | [localhost:8085/openapi.yaml](http://localhost:8085/openapi.yaml) |
| Java + RabbitMQ: order | [localhost:8091/docs](http://localhost:8091/docs) | [localhost:8091/openapi.yaml](http://localhost:8091/openapi.yaml) |
| Java + RabbitMQ: inventory | [localhost:8092/docs](http://localhost:8092/docs) | [localhost:8092/openapi.yaml](http://localhost:8092/openapi.yaml) |
| Java + RabbitMQ: risk | [localhost:8094/docs](http://localhost:8094/docs) | [localhost:8094/openapi.yaml](http://localhost:8094/openapi.yaml) |
| Go + gRPC: orchestrator | [localhost:8101/docs](http://localhost:8101/docs) | [localhost:8101/openapi.yaml](http://localhost:8101/openapi.yaml) |
| Go + gRPC: risk | [localhost:8102/docs](http://localhost:8102/docs) | [localhost:8102/openapi.yaml](http://localhost:8102/openapi.yaml) |
| Go + RabbitMQ: order | [localhost:8111/docs](http://localhost:8111/docs) | [localhost:8111/openapi.yaml](http://localhost:8111/openapi.yaml) |
| Go + RabbitMQ: risk | [localhost:8112/docs](http://localhost:8112/docs) | [localhost:8112/openapi.yaml](http://localhost:8112/openapi.yaml) |

Nos serviços Java, o documento também está disponível em JSON em `/openapi`. Os contratos gRPC continuam definidos em [`saga.proto`](./3-go-grpc-orchestration/proto/saga.proto), enquanto os workers sem endpoints HTTP são documentados pelos eventos consumidos e publicados.

## Modos da análise de risco

O payload do checkout possui dois controles para demonstrar o comportamento do bureau:

| Campo | Comportamento |
| --- | --- |
| `simulateRiskPending: false` e `simulateRiskRejection: false` | Aprovação imediata; o pagamento continua normalmente. |
| `simulateRiskPending: false` e `simulateRiskRejection: true` | Rejeição imediata; estoque e pedido são compensados. |
| `simulateRiskPending: true` | Resposta `AWAITING_RISK`; o resultado final deve chegar em `/risk/webhook`. |

`simulatePaymentFailure` continua disponível para demonstrar a compensação depois de uma análise de risco aprovada.

## Exemplo de checkout

Troque a porta pelo cenário desejado (`8081`, `8091`, `8101` ou `8111`):

```bash
curl -s -X POST http://localhost:8081/orders/checkout \
  -H 'Content-Type: application/json' \
  -d '{
    "orderId": "ord-risk-001",
    "productId": "PS5",
    "quantity": 1,
    "amount": 3500.00,
    "simulatePaymentFailure": false,
    "simulateRiskPending": true,
    "simulateRiskRejection": false
  }' | jq .
```

Resposta enquanto o bureau ainda não decidiu:

```json
{
  "orderId": "ord-risk-001",
  "status": "AWAITING_RISK",
  "message": "Checkout waiting for risk analysis webhook"
}
```

## Simulando o webhook do bureau

Envie o resultado ao `risk-service` do cenário (`8084`, `8094`, `8102` ou `8112`). Nos cenários orquestrados, o serviço encaminha o callback ao orquestrador; nos cenários coreografados, ele publica `risk.approved` ou `risk.rejected`.

Aprovação tardia:

```bash
curl -s -X POST http://localhost:8084/risk/webhook \
  -H 'Content-Type: application/json' \
  -d '{
    "orderId": "ord-risk-001",
    "approved": true,
    "reason": "Approved by bureau"
  }' | jq .
```

Rejeição tardia:

```bash
curl -s -X POST http://localhost:8084/risk/webhook \
  -H 'Content-Type: application/json' \
  -d '{
    "orderId": "ord-risk-001",
    "approved": false,
    "reason": "Risk score above threshold"
  }' | jq .
```

## RabbitMQ

Os cenários de coreografia precisam do RabbitMQ:

```bash
docker compose up -d
docker compose ps
```

- AMQP: `localhost:5672`
- Management UI: [http://localhost:15672](http://localhost:15672)
- usuário e senha locais: `guest` / `guest`

Principais eventos do fluxo:

```text
order.created
inventory.reserved | inventory.failed
risk.pending | risk.approved | risk.rejected
payment.completed | payment.failed
```

## Como executar

Cada diretório de serviço possui seu próprio README com responsabilidade, contratos, porta, dependências e comando de inicialização.

### Java

Requisitos: Java 25 e Maven 3.9+.

```bash
cd <cenario>/<servico>
mvn spring-boot:run
```

### Go

Requisito: Go 1.23+.

```bash
cd <cenario>/<servico>
go run .
```

No cenário gRPC, inicie `order-service`, `inventory-service`, `payment-service`, `risk-service` e, por último, `orchestrator`. Nos cenários RabbitMQ, inicie a infraestrutura antes dos serviços.

## Testes

Execute os testes Java em cada módulo:

```bash
mvn test
```

Execute todos os testes de um cenário Go a partir da raiz do módulo:

```bash
go test ./...
```

Os testes cobrem regras de domínio, compensação, handlers de eventos, aprovação/rejeição de risco e retomada do checkout por webhook.

## Estrutura

```text
.
├── 1-java-spring-camel-orchestration/
│   ├── order-service/
│   ├── inventory-service/
│   ├── risk-service/
│   ├── payment-service/
│   ├── notification-service/
│   └── k8s/
├── 2-java-spring-rabbitmq-choreography/
│   ├── order-service/
│   ├── inventory-service/
│   ├── risk-service/
│   └── payment-service/
├── 3-go-grpc-orchestration/
│   ├── orchestrator/
│   ├── order-service/
│   ├── inventory-service/
│   ├── risk-service/
│   ├── payment-service/
│   └── proto/
├── 4-go-rabbitmq-choreography/
│   ├── order-service/
│   ├── inventory-service/
│   ├── risk-service/
│   ├── payment-service/
│   └── shared/
└── docker-compose.yml
```

## Escopo do projeto

Este repositório prioriza clareza didática. Nos cenários 2, 3 e 4, ainda faltam para produção persistência, idempotência distribuída, transactional outbox, retries com backoff, dead-letter queues, observabilidade, timeouts de negócio e recuperação de sagas após reinício. O piloto Java + Camel já resolve esses pontos e vai servir de referência para os outros.

Em todos os cenários, inclusive no piloto, ainda falta a autenticação do webhook do bureau de risco.
