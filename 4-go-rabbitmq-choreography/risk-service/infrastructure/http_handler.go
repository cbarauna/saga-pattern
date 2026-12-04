package infrastructure

import (
	"encoding/json"
	"errors"
	"net/http"

	"saga-go-rabbitmq/risk-service/application"
)

type HTTPHandler struct {
	handler *application.RiskEventHandler
}

func NewHTTPHandler(handler *application.RiskEventHandler) *HTTPHandler {
	return &HTTPHandler{handler: handler}
}

func (h *HTTPHandler) RegisterRoutes(mux *http.ServeMux) {
	mux.HandleFunc("POST /risk/webhook", h.webhook)
}

func (h *HTTPHandler) webhook(w http.ResponseWriter, r *http.Request) {
	var request application.WebhookRequest
	if err := json.NewDecoder(r.Body).Decode(&request); err != nil {
		http.Error(w, "invalid JSON payload", http.StatusBadRequest)
		return
	}

	event, err := h.handler.Complete(request)
	if errors.Is(err, application.ErrPendingRiskNotFound) {
		http.Error(w, err.Error(), http.StatusNotFound)
		return
	}
	if err != nil {
		http.Error(w, err.Error(), http.StatusBadGateway)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	_ = json.NewEncoder(w).Encode(event)
}
