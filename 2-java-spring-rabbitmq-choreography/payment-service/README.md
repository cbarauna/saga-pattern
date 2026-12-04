# Payment service — coreografia Java

Realiza a cobrança somente após o evento `risk.approved`.

## Execução

- Porta HTTP da aplicação: `8093`
- Dependência: RabbitMQ

```bash
mvn spring-boot:run
```

## Eventos

- Consome `risk.approved`.
- Publica `payment.completed` quando a cobrança é aprovada.
- Publica `payment.failed` quando `simulatePaymentFailure` é verdadeiro.

Não consome mais `inventory.reserved` diretamente; a análise de risco é uma etapa obrigatória entre estoque e pagamento.

