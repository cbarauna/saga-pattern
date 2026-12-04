package application

import (
	"context"
	"errors"
	"fmt"
	"log"
	"sync"

	"saga-grpc-orchestration/proto"
)

type CheckoutRequest struct {
	OrderID                string  `json:"orderId"`
	ProductID              string  `json:"productId"`
	Quantity               int32   `json:"quantity"`
	Amount                 float64 `json:"amount"`
	SimulatePaymentFailure bool    `json:"simulatePaymentFailure"`
	SimulateRiskPending    bool    `json:"simulateRiskPending"`
	SimulateRiskRejection  bool    `json:"simulateRiskRejection"`
}

type CheckoutResponse struct {
	OrderID string `json:"orderId"`
	Status  string `json:"status"`
	Message string `json:"message"`
}

type SagaOrchestrator struct {
	orderClient     proto.OrderServiceClient
	inventoryClient proto.InventoryServiceClient
	paymentClient   proto.PaymentServiceClient
	riskClient      RiskClient
	riskCallbackURL string
	pendingMu       sync.Mutex
	pendingRisk     map[string]CheckoutRequest
}

type RiskAnalysisRequest struct {
	OrderID               string  `json:"orderId"`
	Amount                float64 `json:"amount"`
	SimulateRiskPending   bool    `json:"simulateRiskPending"`
	SimulateRiskRejection bool    `json:"simulateRiskRejection"`
	CallbackURL           string  `json:"callbackUrl"`
}

type RiskAnalysisResponse struct {
	OrderID string `json:"orderId"`
	Status  string `json:"status"`
	Reason  string `json:"reason"`
}

type RiskCallbackRequest struct {
	OrderID  string `json:"orderId"`
	Approved bool   `json:"approved"`
	Reason   string `json:"reason"`
}

type RiskClient interface {
	Analyze(ctx context.Context, request RiskAnalysisRequest) (RiskAnalysisResponse, error)
}

var ErrPendingRiskNotFound = errors.New("pending risk analysis not found")

func NewSagaOrchestrator(
	orderClient proto.OrderServiceClient,
	inventoryClient proto.InventoryServiceClient,
	paymentClient proto.PaymentServiceClient,
	riskClient RiskClient,
	riskCallbackURL string,
) *SagaOrchestrator {
	return &SagaOrchestrator{
		orderClient:     orderClient,
		inventoryClient: inventoryClient,
		paymentClient:   paymentClient,
		riskClient:      riskClient,
		riskCallbackURL: riskCallbackURL,
		pendingRisk:     make(map[string]CheckoutRequest),
	}
}

func (s *SagaOrchestrator) ExecuteCheckout(ctx context.Context, req CheckoutRequest) (CheckoutResponse, bool) {
	// 1. Create order in PENDING state
	_, err := s.orderClient.CreateOrder(ctx, &proto.CreateOrderRequest{
		OrderId:   req.OrderID,
		ProductId: req.ProductID,
		Quantity:  req.Quantity,
		Amount:    req.Amount,
	})
	if err != nil {
		return CheckoutResponse{
			OrderID: req.OrderID,
			Status:  "CANCELLED",
			Message: fmt.Sprintf("Failed to create order: %v", err),
		}, false
	}

	// 2. Reserve inventory
	invRes, err := s.inventoryClient.ReserveStock(ctx, &proto.InventoryRequest{
		OrderId:   req.OrderID,
		ProductId: req.ProductID,
		Quantity:  req.Quantity,
	})
	if err != nil || !invRes.Success {
		reason := "inventory reservation failed"
		if err != nil {
			reason = err.Error()
		} else if invRes.Message != "" {
			reason = invRes.Message
		}
		log.Printf("[orchestrator] Step 2 failed for orderId=%s (%s). Compensating order...", req.OrderID, reason)
		_, _ = s.orderClient.CancelOrder(ctx, &proto.OrderIdRequest{OrderId: req.OrderID})
		return CheckoutResponse{
			OrderID: req.OrderID,
			Status:  "CANCELLED",
			Message: "Checkout failed and compensated: " + reason,
		}, false
	}

	// 3. Analyze risk. A pending result pauses the saga until the webhook arrives.
	riskRes, err := s.riskClient.Analyze(ctx, RiskAnalysisRequest{
		OrderID:               req.OrderID,
		Amount:                req.Amount,
		SimulateRiskPending:   req.SimulateRiskPending,
		SimulateRiskRejection: req.SimulateRiskRejection,
		CallbackURL:           s.riskCallbackURL,
	})
	if err != nil || riskRes.Status == "REJECTED" {
		reason := riskRes.Reason
		if err != nil {
			reason = err.Error()
		}
		if reason == "" {
			reason = "risk analysis rejected"
		}
		log.Printf("[orchestrator] Step 3 failed for orderId=%s (%s). Executing reverse compensation...", req.OrderID, reason)
		s.compensate(ctx, req)
		return CheckoutResponse{
			OrderID: req.OrderID,
			Status:  "CANCELLED",
			Message: "Checkout failed and compensated: " + reason,
		}, false
	}

	if riskRes.Status == "PENDING" {
		s.pendingMu.Lock()
		s.pendingRisk[req.OrderID] = req
		s.pendingMu.Unlock()
		return CheckoutResponse{
			OrderID: req.OrderID,
			Status:  "AWAITING_RISK",
			Message: "Checkout waiting for risk analysis webhook",
		}, true
	}

	return s.chargeAndConfirm(ctx, req)
}

func (s *SagaOrchestrator) ResumeAfterRisk(ctx context.Context, callback RiskCallbackRequest) (CheckoutResponse, bool, error) {
	s.pendingMu.Lock()
	req, ok := s.pendingRisk[callback.OrderID]
	if ok {
		delete(s.pendingRisk, callback.OrderID)
	}
	s.pendingMu.Unlock()
	if !ok {
		return CheckoutResponse{}, false, ErrPendingRiskNotFound
	}

	if !callback.Approved {
		reason := callback.Reason
		if reason == "" {
			reason = "risk analysis rejected"
		}
		s.compensate(ctx, req)
		return CheckoutResponse{
			OrderID: req.OrderID,
			Status:  "CANCELLED",
			Message: "Checkout failed and compensated: " + reason,
		}, false, nil
	}

	response, success := s.chargeAndConfirm(ctx, req)
	return response, success, nil
}

func (s *SagaOrchestrator) chargeAndConfirm(ctx context.Context, req CheckoutRequest) (CheckoutResponse, bool) {
	// 4. Charge payment
	payRes, err := s.paymentClient.ChargePayment(ctx, &proto.ChargePaymentRequest{
		OrderId:                req.OrderID,
		Amount:                 req.Amount,
		SimulatePaymentFailure: req.SimulatePaymentFailure,
	})
	if err != nil || !payRes.Success {
		reason := "payment failed"
		if err != nil {
			reason = err.Error()
		} else if payRes.Message != "" {
			reason = payRes.Message
		}
		log.Printf("[orchestrator] Step 4 failed for orderId=%s (%s). Executing reverse compensation...", req.OrderID, reason)
		s.compensate(ctx, req)
		return CheckoutResponse{
			OrderID: req.OrderID,
			Status:  "CANCELLED",
			Message: "Checkout failed and compensated: " + reason,
		}, false
	}

	// 5. Confirm order
	confirmRes, err := s.orderClient.ConfirmOrder(ctx, &proto.OrderIdRequest{OrderId: req.OrderID})
	if err != nil {
		log.Printf("[orchestrator] Step 5 failed for orderId=%s (%v). Executing reverse compensation...", req.OrderID, err)
		s.compensate(ctx, req)
		return CheckoutResponse{
			OrderID: req.OrderID,
			Status:  "CANCELLED",
			Message: fmt.Sprintf("Failed to confirm order: %v", err),
		}, false
	}

	return CheckoutResponse{
		OrderID: confirmRes.OrderId,
		Status:  confirmRes.Status,
		Message: "Checkout completed successfully",
	}, true
}

func (s *SagaOrchestrator) compensate(ctx context.Context, req CheckoutRequest) {
	_, _ = s.inventoryClient.ReleaseStock(ctx, &proto.InventoryRequest{
		OrderId:   req.OrderID,
		ProductId: req.ProductID,
		Quantity:  req.Quantity,
	})
	_, _ = s.orderClient.CancelOrder(ctx, &proto.OrderIdRequest{OrderId: req.OrderID})
}
