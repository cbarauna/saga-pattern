package infrastructure

import (
	"encoding/json"
	"errors"
	"net/http"

	"saga-grpc-orchestration/orchestrator/application"
)

type HTTPHandler struct {
	orchestrator *application.SagaOrchestrator
}

func NewHTTPHandler(orchestrator *application.SagaOrchestrator) *HTTPHandler {
	return &HTTPHandler{orchestrator: orchestrator}
}

func (h *HTTPHandler) RegisterRoutes(mux *http.ServeMux) {
	mux.HandleFunc("POST /orders/checkout", h.checkout)
	mux.HandleFunc("POST /orders/risk-webhook", h.riskWebhook)
}

func (h *HTTPHandler) checkout(w http.ResponseWriter, r *http.Request) {
	var req application.CheckoutRequest
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		http.Error(w, "invalid JSON payload", http.StatusBadRequest)
		return
	}

	res, ok := h.orchestrator.ExecuteCheckout(r.Context(), req)
	w.Header().Set("Content-Type", "application/json")
	if res.Status == "AWAITING_RISK" {
		w.WriteHeader(http.StatusAccepted)
	} else if !ok {
		w.WriteHeader(http.StatusUnprocessableEntity)
	} else {
		w.WriteHeader(http.StatusOK)
	}
	_ = json.NewEncoder(w).Encode(res)
}

func (h *HTTPHandler) riskWebhook(w http.ResponseWriter, r *http.Request) {
	var req application.RiskCallbackRequest
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		http.Error(w, "invalid JSON payload", http.StatusBadRequest)
		return
	}

	res, ok, err := h.orchestrator.ResumeAfterRisk(r.Context(), req)
	if errors.Is(err, application.ErrPendingRiskNotFound) {
		http.Error(w, err.Error(), http.StatusNotFound)
		return
	}
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	if !ok {
		w.WriteHeader(http.StatusUnprocessableEntity)
	} else {
		w.WriteHeader(http.StatusOK)
	}
	_ = json.NewEncoder(w).Encode(res)
}
