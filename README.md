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

Os cenários usam armazenamento em memória thread-safe e começam com cinco unidades do produto `PS5`. Não há dependência de banco de dados.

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
│   └── payment-service/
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

Este repositório prioriza clareza didática. Para produção, ainda seriam necessários persistência, idempotência distribuída, transactional outbox, retries com backoff, dead-letter queues, autenticação de webhook, observabilidade, timeouts de negócio e recuperação de sagas após reinício.
