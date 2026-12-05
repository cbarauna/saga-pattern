package main

import (
	"log"
	"net/http"

	"saga-go-rabbitmq/order-service/application"
	"saga-go-rabbitmq/order-service/domain"
	"saga-go-rabbitmq/order-service/infrastructure"
	"saga-go-rabbitmq/shared"
)

func main() {
	rmq, err := shared.NewRabbitMQClient(shared.DefaultAMQPURL())
	if err != nil {
		log.Fatalf("[order-service] %v", err)
	}
	defer rmq.Close()

	repo := domain.NewInMemoryOrderRepository()
	sagaHandler := application.NewOrderSagaHandler(repo, rmq)

	if err := rmq.ConsumeQueue(
		"go.order.payment.completed.queue",
		[]string{shared.RoutingPaymentCompleted},
		sagaHandler.HandleEvent,
	); err != nil {
		log.Fatalf("[order-service] failed to subscribe payment.completed: %v", err)
	}

	if err := rmq.ConsumeQueue(
		"go.order.saga.failed.queue",
		[]string{shared.RoutingPaymentFailed, shared.RoutingInventoryFailed, shared.RoutingRiskRejected},
		sagaHandler.HandleEvent,
	); err != nil {
		log.Fatalf("[order-service] failed to subscribe failure events: %v", err)
	}

	if err := rmq.ConsumeQueue(
		"go.order.risk.pending.queue",
		[]string{shared.RoutingRiskPending},
		sagaHandler.HandleEvent,
	); err != nil {
		log.Fatalf("[order-service] failed to subscribe risk.pending: %v", err)
	}

	mux := http.NewServeMux()
	infrastructure.NewHTTPHandler(sagaHandler).RegisterRoutes(mux)
	registerOpenAPIRoutes(mux)

	log.Println("order-service HTTP listening on :8111 (RabbitMQ choreography)")
	if err := http.ListenAndServe(":8111", mux); err != nil {
		log.Fatalf("[order-service] failed to serve HTTP: %v", err)
	}
}
