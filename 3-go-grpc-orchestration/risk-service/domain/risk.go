package domain

import "sync"

type AnalysisRequest struct {
	OrderID               string  `json:"orderId"`
	Amount                float64 `json:"amount"`
	SimulateRiskPending   bool    `json:"simulateRiskPending"`
	SimulateRiskRejection bool    `json:"simulateRiskRejection"`
	CallbackURL           string  `json:"callbackUrl"`
}

type AnalysisResponse struct {
	OrderID string `json:"orderId"`
	Status  string `json:"status"`
	Reason  string `json:"reason"`
}

type WebhookRequest struct {
	OrderID  string `json:"orderId"`
	Approved bool   `json:"approved"`
	Reason   string `json:"reason"`
}

type PendingAnalysis struct {
	OrderID     string
	CallbackURL string
}

type RiskAnalysisService struct {
	mu      sync.RWMutex
	pending map[string]PendingAnalysis
}

func NewRiskAnalysisService() *RiskAnalysisService {
	return &RiskAnalysisService{pending: make(map[string]PendingAnalysis)}
}

func (s *RiskAnalysisService) Analyze(request AnalysisRequest) AnalysisResponse {
	if request.SimulateRiskPending {
		s.mu.Lock()
		s.pending[request.OrderID] = PendingAnalysis{
			OrderID: request.OrderID, CallbackURL: request.CallbackURL,
		}
		s.mu.Unlock()
		return AnalysisResponse{
			OrderID: request.OrderID, Status: "PENDING", Reason: "Waiting for bureau webhook",
		}
	}

	if request.SimulateRiskRejection {
		return AnalysisResponse{
			OrderID: request.OrderID, Status: "REJECTED", Reason: "Risk policy rejected the order",
		}
	}

	return AnalysisResponse{
		OrderID: request.OrderID, Status: "APPROVED", Reason: "Risk analysis approved",
	}
}

func (s *RiskAnalysisService) FindPending(orderID string) (PendingAnalysis, bool) {
	s.mu.RLock()
	defer s.mu.RUnlock()
	pending, ok := s.pending[orderID]
	return pending, ok
}

func (s *RiskAnalysisService) RemovePending(orderID string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	delete(s.pending, orderID)
}
