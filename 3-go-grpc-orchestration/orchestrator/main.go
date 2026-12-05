package main

import (
	"log"
	"net/http"
	"os"

	"saga-grpc-orchestration/orchestrator/application"
	"saga-grpc-orchestration/orchestrator/infrastructure"
	"saga-grpc-orchestration/proto"

	"google.golang.org/grpc"
	"google.golang.org/grpc/credentials/insecure"
)

func main() {
	orderConn, err := grpc.NewClient("localhost:50051", grpc.WithTransportCredentials(insecure.NewCredentials()))
	if err != nil {
		log.Fatalf("failed to connect to order-service: %v", err)
	}
	defer orderConn.Close()

	invConn, err := grpc.NewClient("localhost:50052", grpc.WithTransportCredentials(insecure.NewCredentials()))
	if err != nil {
		log.Fatalf("failed to connect to inventory-service: %v", err)
	}
	defer invConn.Close()

	payConn, err := grpc.NewClient("localhost:50053", grpc.WithTransportCredentials(insecure.NewCredentials()))
	if err != nil {
		log.Fatalf("failed to connect to payment-service: %v", err)
	}
	defer payConn.Close()

	orchestrator := application.NewSagaOrchestrator(
		proto.NewOrderServiceClient(orderConn),
		proto.NewInventoryServiceClient(invConn),
		proto.NewPaymentServiceClient(payConn),
		infrastructure.NewRiskHTTPClient(envOrDefault("RISK_SERVICE_URL", "http://localhost:8102")),
		envOrDefault("RISK_CALLBACK_URL", "http://localhost:8101/orders/risk-webhook"),
	)

	mux := http.NewServeMux()
	infrastructure.NewHTTPHandler(orchestrator).RegisterRoutes(mux)
	registerOpenAPIRoutes(mux)

	log.Println("orchestrator HTTP listening on :8101")
	if err := http.ListenAndServe(":8101", mux); err != nil {
		log.Fatalf("failed to serve HTTP: %v", err)
	}
}

func envOrDefault(name, fallback string) string {
	if value := os.Getenv(name); value != "" {
		return value
	}
	return fallback
}
