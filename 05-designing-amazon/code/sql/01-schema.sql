-- Northside Market (fictional). The invariant: stock_available never goes below zero.
CREATE TABLE product (
    id              bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name            text   NOT NULL,
    price_cents     bigint NOT NULL CHECK (price_cents >= 0),
    -- Last line of defence. The application must never rely on it alone (it turns a bug into an error).
    stock_available integer NOT NULL CHECK (stock_available >= 0)
);

CREATE TABLE customer_order (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    status     text        NOT NULL DEFAULT 'CREATED'
               CHECK (status IN ('CREATED','PENDING_PAYMENT','PAID','PREPARED','SHIPPED','CANCELLED')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

-- A reservation holds units for a limited time. ACTIVE -> CONFIRMED (paid) or RELEASED (expired / cancelled).
CREATE TABLE reservation (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    product_id bigint      NOT NULL REFERENCES product (id),
    order_id   bigint      NOT NULL REFERENCES customer_order (id),
    quantity   integer     NOT NULL CHECK (quantity > 0),
    status     text        NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE','CONFIRMED','RELEASED')),
    expires_at timestamptz NOT NULL
);
-- The sweeper looks for active reservations that have expired.
CREATE INDEX reservation_active_expiry_idx ON reservation (expires_at) WHERE status = 'ACTIVE';
-- Reconciliation looks for old pending orders.
CREATE INDEX order_pending_idx ON customer_order (updated_at) WHERE status = 'PENDING_PAYMENT';

INSERT INTO product (name, price_cents, stock_available) VALUES ('Last item', 1999, 1);
