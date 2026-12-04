package infrastructure

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"net/http"
	"strings"

	"saga-grpc-orchestration/orchestrator/application"
)

type RiskHTTPClient struct {
	baseURL string
	client  *http.Client
}

func NewRiskHTTPClient(baseURL string) *RiskHTTPClient {
	return &RiskHTTPClient{
		baseURL: strings.TrimRight(baseURL, "/"),
		client:  &http.Client{},
	}
}

func (c *RiskHTTPClient) Analyze(ctx context.Context, request application.RiskAnalysisRequest) (application.RiskAnalysisResponse, error) {
	body, err := json.Marshal(request)
	if err != nil {
		return application.RiskAnalysisResponse{}, fmt.Errorf("failed to encode risk request: %w", err)
	}

	httpRequest, err := http.NewRequestWithContext(ctx, http.MethodPost, c.baseURL+"/risk/analyze", bytes.NewReader(body))
	if err != nil {
		return application.RiskAnalysisResponse{}, fmt.Errorf("failed to create risk request: %w", err)
	}
	httpRequest.Header.Set("Content-Type", "application/json")

	response, err := c.client.Do(httpRequest)
	if err != nil {
		return application.RiskAnalysisResponse{}, fmt.Errorf("risk service request failed: %w", err)
	}
	defer response.Body.Close()
	if response.StatusCode >= http.StatusBadRequest {
		return application.RiskAnalysisResponse{}, fmt.Errorf("risk service returned status %d", response.StatusCode)
	}

	var result application.RiskAnalysisResponse
	if err := json.NewDecoder(response.Body).Decode(&result); err != nil {
		return application.RiskAnalysisResponse{}, fmt.Errorf("failed to decode risk response: %w", err)
	}
	return result, nil
}
