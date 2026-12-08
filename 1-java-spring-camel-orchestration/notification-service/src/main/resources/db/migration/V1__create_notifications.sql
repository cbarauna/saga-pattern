-- Uma linha por notificação. dedupe_key (pedido + tipo, e a tentativa no caso da
-- troca de pagamento) garante que um evento repetido não gera outro e-mail.
CREATE TABLE notifications (
    dedupe_key VARCHAR(200) PRIMARY KEY,
    event_id   UUID         NOT NULL,
    order_id   VARCHAR(64)  NOT NULL,
    type       VARCHAR(64)  NOT NULL,
    recipient  VARCHAR(254),
    subject    VARCHAR(200),
    status     VARCHAR(16)  NOT NULL CHECK (status IN ('SENDING', 'SENT', 'SKIPPED')),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at    TIMESTAMPTZ
);

CREATE INDEX idx_notifications_order ON notifications (order_id);
