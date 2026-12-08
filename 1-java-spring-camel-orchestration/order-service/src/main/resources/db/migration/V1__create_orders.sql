-- Estado de cada pedido da saga. Os campos de pagamento sustentam o fluxo
-- AWAITING_PAYMENT_METHOD: tentativa atual, prazo para trocar a forma de
-- pagamento e se o estoque ainda precisa ser devolvido após a expiração.
CREATE TABLE orders (
    order_id                VARCHAR(64)    PRIMARY KEY,
    product_id              VARCHAR(64)    NOT NULL,
    quantity                INTEGER        NOT NULL CHECK (quantity > 0),
    amount                  NUMERIC(12, 2) NOT NULL,
    status                  VARCHAR(32)    NOT NULL,
    payment_attempts        INTEGER        NOT NULL DEFAULT 1,
    payment_method          VARCHAR(64),
    payment_method_deadline TIMESTAMPTZ,
    stock_release_pending   BOOLEAN        NOT NULL DEFAULT FALSE,
    created_at              TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ    NOT NULL DEFAULT now()
);

-- Busca do job de expiração.
CREATE INDEX idx_orders_awaiting_payment_method
    ON orders (payment_method_deadline)
    WHERE status = 'AWAITING_PAYMENT_METHOD';

-- Checkout aguardando o webhook do bureau de risco, para continuar a saga
-- depois (inclusive após um restart do order-service).
CREATE TABLE pending_risk_checkouts (
    order_id         VARCHAR(64) PRIMARY KEY REFERENCES orders (order_id),
    checkout_request JSONB       NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);
