-- Saldo disponível por produto. O CHECK impede estoque negativo mesmo
-- sob concorrência: a reserva é um UPDATE condicional e atômico.
CREATE TABLE products (
    product_id      VARCHAR(64) PRIMARY KEY,
    available_stock INTEGER     NOT NULL CHECK (available_stock >= 0),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Uma reserva por pedido. order_id como chave torna reserve e release
-- idempotentes: repetir a chamada (retry) não altera o estoque de novo.
CREATE TABLE reservations (
    order_id   VARCHAR(64) PRIMARY KEY,
    product_id VARCHAR(64) NOT NULL REFERENCES products (product_id),
    quantity   INTEGER     NOT NULL CHECK (quantity > 0),
    status     VARCHAR(16) NOT NULL CHECK (status IN ('RESERVED', 'RELEASED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_reservations_product ON reservations (product_id);

-- Carga inicial, a mesma do estoque em memória anterior.
INSERT INTO products (product_id, available_stock) VALUES ('PS5', 5);
