package infrastructure

import (
	"encoding/json"
	"net/http"

	"saga-go-rabbitmq/order-service/application"
)

type HTTPHandler struct {
	sagaHandler *application.OrderSagaHandler
}

func NewHTTPHandler(sagaHandler *application.OrderSagaHandler) *HTTPHandler {
	return &HTTPHandler{sagaHandler: sagaHandler}
}

func (h *HTTPHandler) RegisterRoutes(mux *http.ServeMux) {
	mux.HandleFunc("POST /orders/checkout", h.checkout)
	mux.HandleFunc("GET /orders/{orderId}", h.getOrder)
}

func (h *HTTPHandler) checkout(w http.ResponseWriter, r *http.Request) {
	var req application.CheckoutRequest
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		http.Error(w, "invalid JSON payload", http.StatusBadRequest)
		return
	}

	order, err := h.sagaHandler.StartCheckout(req)
	if err != nil {
		http.Error(w, err.Error(), http.StatusBadRequest)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(http.StatusAccepted)
	_ = json.NewEncoder(w).Encode(order)
}

func (h *HTTPHandler) getOrder(w http.ResponseWriter, r *http.Request) {
	orderID := r.PathValue("orderId")
	order, err := h.sagaHandler.GetOrder(orderID)
	if err != nil {
		http.Error(w, "order not found", http.StatusNotFound)
		return
	}

	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(http.StatusOK)
	_ = json.NewEncoder(w).Encode(order)
}
