CREATE TABLE order_outbox (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    order_id bigint NOT NULL REFERENCES grocery_orders(id),
    status text NOT NULL CHECK (status IN ('CREATED','CANCELLED')),
    sent_at timestamptz,
    UNIQUE(order_id,status)
);
CREATE INDEX pending_orders ON order_outbox(id) WHERE sent_at IS NULL;

CREATE TABLE warehouse_events (
    event_id bigint PRIMARY KEY,
    order_id bigint NOT NULL,
    action text NOT NULL CHECK (action IN ('PICK','CANCEL')),
    UNIQUE(order_id,action)
);
