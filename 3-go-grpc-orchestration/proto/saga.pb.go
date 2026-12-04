// Code generated from saga.proto. DO NOT EDIT.
// Includes a self-contained JSON-over-gRPC codec registration so `go run .` works
// immediately without requiring local `protoc` code generation.

package proto

import (
	"encoding/json"
	"fmt"

	"google.golang.org/grpc/encoding"
	_ "google.golang.org/protobuf/proto"
)

type jsonProtoCodec struct{}

func (jsonProtoCodec) Marshal(v any) ([]byte, error) {
	return json.Marshal(v)
}

func (jsonProtoCodec) Unmarshal(data []byte, v any) error {
	return json.Unmarshal(data, v)
}

func (jsonProtoCodec) Name() string {
	return "proto"
}

func init() {
	encoding.RegisterCodec(jsonProtoCodec{})
}

type CreateOrderRequest struct {
	OrderId   string  `json:"order_id,omitempty"`
	ProductId string  `json:"product_id,omitempty"`
	Quantity  int32   `json:"quantity,omitempty"`
	Amount    float64 `json:"amount,omitempty"`
}

func (x *CreateOrderRequest) Reset()         { *x = CreateOrderRequest{} }
func (x *CreateOrderRequest) String() string { return fmt.Sprintf("%+v", *x) }
func (*CreateOrderRequest) ProtoMessage()    {}

type OrderIdRequest struct {
	OrderId string `json:"order_id,omitempty"`
}

func (x *OrderIdRequest) Reset()         { *x = OrderIdRequest{} }
func (x *OrderIdRequest) String() string { return fmt.Sprintf("%+v", *x) }
func (*OrderIdRequest) ProtoMessage()    {}

type OrderResponse struct {
	OrderId string `json:"order_id,omitempty"`
	Status  string `json:"status,omitempty"`
	Message string `json:"message,omitempty"`
}

func (x *OrderResponse) Reset()         { *x = OrderResponse{} }
func (x *OrderResponse) String() string { return fmt.Sprintf("%+v", *x) }
func (*OrderResponse) ProtoMessage()    {}

type InventoryRequest struct {
	OrderId   string `json:"order_id,omitempty"`
	ProductId string `json:"product_id,omitempty"`
	Quantity  int32  `json:"quantity,omitempty"`
}

func (x *InventoryRequest) Reset()         { *x = InventoryRequest{} }
func (x *InventoryRequest) String() string { return fmt.Sprintf("%+v", *x) }
func (*InventoryRequest) ProtoMessage()    {}

type InventoryResponse struct {
	Success        bool   `json:"success,omitempty"`
	AvailableStock int32  `json:"available_stock,omitempty"`
	Message        string `json:"message,omitempty"`
}

func (x *InventoryResponse) Reset()         { *x = InventoryResponse{} }
func (x *InventoryResponse) String() string { return fmt.Sprintf("%+v", *x) }
func (*InventoryResponse) ProtoMessage()    {}

type ChargePaymentRequest struct {
	OrderId                string  `json:"order_id,omitempty"`
	Amount                 float64 `json:"amount,omitempty"`
	SimulatePaymentFailure bool    `json:"simulate_payment_failure,omitempty"`
}

func (x *ChargePaymentRequest) Reset()         { *x = ChargePaymentRequest{} }
func (x *ChargePaymentRequest) String() string { return fmt.Sprintf("%+v", *x) }
func (*ChargePaymentRequest) ProtoMessage()    {}

type PaymentResponse struct {
	Success bool   `json:"success,omitempty"`
	Status  string `json:"status,omitempty"`
	Message string `json:"message,omitempty"`
}

func (x *PaymentResponse) Reset()         { *x = PaymentResponse{} }
func (x *PaymentResponse) String() string { return fmt.Sprintf("%+v", *x) }
func (*PaymentResponse) ProtoMessage()    {}
