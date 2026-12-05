package main

import (
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

func TestOpenAPIRoutes(t *testing.T) {
	mux := http.NewServeMux()
	registerOpenAPIRoutes(mux)

	specRequest := httptest.NewRequest(http.MethodGet, "/openapi.yaml", nil)
	specResponse := httptest.NewRecorder()
	mux.ServeHTTP(specResponse, specRequest)
	if specResponse.Code != http.StatusOK || !strings.Contains(specResponse.Body.String(), "openapi: 3.1.0") {
		t.Fatalf("expected embedded OpenAPI specification, code=%d", specResponse.Code)
	}

	docsRequest := httptest.NewRequest(http.MethodGet, "/docs", nil)
	docsResponse := httptest.NewRecorder()
	mux.ServeHTTP(docsResponse, docsRequest)
	if docsResponse.Code != http.StatusOK || !strings.Contains(docsResponse.Body.String(), "SwaggerUIBundle") {
		t.Fatalf("expected Swagger UI page, code=%d", docsResponse.Code)
	}
}
