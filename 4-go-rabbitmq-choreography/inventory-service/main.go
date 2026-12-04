package main

import (
	"log"
	"os"
	"os/signal"
	"syscall"

	"saga-go-rabbitmq/inventory-service/application"
	"saga-go-rabbitmq/inventory-service/domain"
	"saga-go-rabbitmq/shared"
)

func main() {
	rmq, err := shared.NewRabbitMQClient(shared.DefaultAMQPURL())
	if err != nil {
		log.Fatalf("[inventory-service] %v", err)
	}
	defer rmq.Close()

	svc := domain.NewInventoryStockService()
	handler := application.NewInventoryEventHandler(svc, rmq)

	if err := rmq.ConsumeQueue(
		"go.inventory.saga.queue",
		[]string{shared.RoutingOrderCreated, shared.RoutingPaymentFailed, shared.RoutingRiskRejected},
		handler.HandleEvent,
	); err != nil {
		log.Fatalf("[inventory-service] failed to subscribe events: %v", err)
	}

	log.Println("inventory-service RabbitMQ worker running (PS5 initial stock: 5)")
	sig := make(chan os.Signal, 1)
	signal.Notify(sig, syscall.SIGINT, syscall.SIGTERM)
	<-sig
}
