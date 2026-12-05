package main

import (
	"log"
	"net/http"

	"saga-grpc-orchestration/risk-service/domain"
	"saga-grpc-orchestration/risk-service/infrastructure"
)

func main() {
	service := domain.NewRiskAnalysisService()
	mux := http.NewServeMux()
	infrastructure.NewHTTPHandler(service).RegisterRoutes(mux)
	registerOpenAPIRoutes(mux)

	log.Println("risk-service HTTP listening on :8102")
	if err := http.ListenAndServe(":8102", mux); err != nil {
		log.Fatalf("failed to serve HTTP: %v", err)
	}
}
