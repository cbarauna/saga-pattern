# Notification service — orquestração Camel

Consome os eventos do pedido publicados pelo order-service no RabbitMQ e envia um e-mail ao cliente para cada um, uma única vez.

## Execução

- Porta HTTP: `8085`
- Dependências: PostgreSQL (`notification-db`), RabbitMQ e um servidor SMTP (Mailpit no compose)

```bash
docker compose -f ../docker-compose.yml up -d notification-db rabbitmq mailpit
mvn spring-boot:run
```

| Variável | Padrão | Uso |
| --- | --- | --- |
| `NOTIFICATION_DB_URL` | `jdbc:postgresql://localhost:5435/notifications` | URL JDBC |
| `RABBITMQ_HOST` / `RABBITMQ_PORT` | `localhost` / `5673` | Broker |
| `SMTP_HOST` / `SMTP_PORT` | `localhost` / `1025` | Servidor de e-mail |
| `NOTIFICATION_FROM` | `Saga Shop <pedidos@saga-shop.example>` | Remetente |
| `NOTIFICATION_TIME_ZONE` | `America/Sao_Paulo` | Fuso dos prazos no e-mail |
| `NOTIFICATION_MAX_ATTEMPTS` | `3` | Tentativas por mensagem antes da DLQ |

## Mensageria

- Fila `notification.order-events`, ligada ao exchange `order.events` com `order.#`.
- Falha no envio: a mensagem é tentada até 3 vezes (espera de 1 s e 2 s) e depois vai para `notification.order-events.dlq`. Mensagens inválidas vão direto para a DLQ.

## E-mails

| Evento | Assunto |
| --- | --- |
| `order.received` | Recebemos seu pedido `<id>` |
| `order.confirmed` | Pedido `<id>` confirmado |
| `order.payment-action-required` | Pedido `<id>`: escolha outra forma de pagamento |
| `order.cancelled` | Pedido `<id>` cancelado |

O e-mail de troca de pagamento traz o link e o prazo e nunca diz por que o pagamento não foi concluído: o evento não tem esse dado.

## Sem e-mail repetido

Cada notificação é registrada pela `dedupeKey` do evento antes do envio. Um evento repetido encontra o registro e é ignorado; um envio que falha desfaz o registro para o retry tentar de novo. Se o serviço cair entre o envio e o registro de "enviado", a notificação fica em `SENDING` e não é reenviada.

## Endpoint

- `GET /notifications/{orderId}`: notificações do pedido, com status `SENT`, `SKIPPED` (pedido sem e-mail) ou `SENDING`.

## Testes

Sobem PostgreSQL e RabbitMQ com Testcontainers, então precisam do Docker rodando:

```bash
mvn test
```

## OpenAPI

- Swagger UI: [http://localhost:8085/docs](http://localhost:8085/docs)
- JSON: [http://localhost:8085/openapi](http://localhost:8085/openapi)
