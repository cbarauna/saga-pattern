package main

import (
	"log"
	"os"
	"os/signal"
	"syscall"

	"saga-go-rabbitmq/payment-service/application"
	"saga-go-rabbitmq/payment-service/domain"
	"saga-go-rabbitmq/shared"
)

func main() {
	rmq, err := shared.NewRabbitMQClient(shared.DefaultAMQPURL())
	if err != nil {
		log.Fatalf("[payment-service] %v", err)
	}
	defer rmq.Close()

	processor := domain.NewPaymentProcessor()
	handler := application.NewPaymentEventHandler(processor, rmq)

	if err := rmq.ConsumeQueue(
		"go.payment.risk.approved.queue",
		[]string{shared.RoutingRiskApproved},
		handler.HandleEvent,
	); err != nil {
		log.Fatalf("[payment-service] failed to subscribe events: %v", err)
	}

	log.Println("payment-service RabbitMQ worker running")
	sig := make(chan os.Signal, 1)
	signal.Notify(sig, syscall.SIGINT, syscall.SIGTERM)
	<-sig
}
