package main

import (
	"log"
	"net/http"

	"saga-go-rabbitmq/risk-service/application"
	"saga-go-rabbitmq/risk-service/infrastructure"
	"saga-go-rabbitmq/shared"
)

func main() {
	rmq, err := shared.NewRabbitMQClient(shared.DefaultAMQPURL())
	if err != nil {
		log.Fatalf("[risk-service] %v", err)
	}
	defer rmq.Close()

	handler := application.NewRiskEventHandler(rmq)
	if err := rmq.ConsumeQueue(
		"go.risk.inventory.reserved.queue",
		[]string{shared.RoutingInventoryReserved},
		handler.HandleEvent,
	); err != nil {
		log.Fatalf("[risk-service] failed to subscribe inventory.reserved: %v", err)
	}

	mux := http.NewServeMux()
	infrastructure.NewHTTPHandler(handler).RegisterRoutes(mux)
	registerOpenAPIRoutes(mux)
	log.Println("risk-service RabbitMQ worker and webhook HTTP listening on :8112")
	if err := http.ListenAndServe(":8112", mux); err != nil {
		log.Fatalf("[risk-service] failed to serve HTTP: %v", err)
	}
}
