-- Destinatário das notificações do pedido.
ALTER TABLE orders ADD COLUMN customer_email VARCHAR(254);

-- Transactional outbox: o evento é gravado na mesma transação que muda o
-- pedido, e um relay o publica no RabbitMQ depois. Nenhum evento se perde se
-- o broker estiver fora, e nenhum é publicado para uma mudança desfeita.
CREATE TABLE outbox_events (
    event_id     UUID         PRIMARY KEY,
    order_id     VARCHAR(64)  NOT NULL,
    type         VARCHAR(64)  NOT NULL,
    payload      JSONB        NOT NULL,
    -- Contexto W3C do trace em que o evento nasceu, para o consumidor continuar o mesmo trace.
    traceparent  VARCHAR(64),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at TIMESTAMPTZ
);

CREATE INDEX idx_outbox_unpublished ON outbox_events (created_at) WHERE published_at IS NULL;
