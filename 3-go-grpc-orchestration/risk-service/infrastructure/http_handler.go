package infrastructure

import (
	"bytes"
	"encoding/json"
	"fmt"
	"net/http"

	"saga-grpc-orchestration/risk-service/domain"
)

type HTTPHandler struct {
	service *domain.RiskAnalysisService
	client  *http.Client
}

func NewHTTPHandler(service *domain.RiskAnalysisService) *HTTPHandler {
	return &HTTPHandler{service: service, client: &http.Client{}}
}

func (h *HTTPHandler) RegisterRoutes(mux *http.ServeMux) {
	mux.HandleFunc("POST /risk/analyze", h.analyze)
	mux.HandleFunc("POST /risk/webhook", h.webhook)
}

func (h *HTTPHandler) analyze(w http.ResponseWriter, r *http.Request) {
	var request domain.AnalysisRequest
	if err := json.NewDecoder(r.Body).Decode(&request); err != nil {
		http.Error(w, "invalid JSON payload", http.StatusBadRequest)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	_ = json.NewEncoder(w).Encode(h.service.Analyze(request))
}

func (h *HTTPHandler) webhook(w http.ResponseWriter, r *http.Request) {
	var request domain.WebhookRequest
	if err := json.NewDecoder(r.Body).Decode(&request); err != nil {
		http.Error(w, "invalid JSON payload", http.StatusBadRequest)
		return
	}

	pending, ok := h.service.FindPending(request.OrderID)
	if !ok {
		http.Error(w, "pending risk analysis not found", http.StatusNotFound)
		return
	}

	body, err := json.Marshal(request)
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}
	callbackRequest, err := http.NewRequestWithContext(r.Context(), http.MethodPost, pending.CallbackURL, bytes.NewReader(body))
	if err != nil {
		http.Error(w, err.Error(), http.StatusInternalServerError)
		return
	}
	callbackRequest.Header.Set("Content-Type", "application/json")

	callbackResponse, err := h.client.Do(callbackRequest)
	if err != nil {
		http.Error(w, fmt.Sprintf("failed to deliver callback: %v", err), http.StatusBadGateway)
		return
	}
	defer callbackResponse.Body.Close()
	if callbackResponse.StatusCode != http.StatusOK && callbackResponse.StatusCode != http.StatusUnprocessableEntity {
		http.Error(w, fmt.Sprintf("callback returned status %d", callbackResponse.StatusCode), http.StatusBadGateway)
		return
	}

	h.service.RemovePending(request.OrderID)
	w.Header().Set("Content-Type", "application/json")
	_ = json.NewEncoder(w).Encode(domain.AnalysisResponse{
		OrderID: request.OrderID,
		Status:  map[bool]string{true: "APPROVED", false: "REJECTED"}[request.Approved],
		Reason:  request.Reason,
	})
}
