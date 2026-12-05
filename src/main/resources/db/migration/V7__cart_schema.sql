-- Server cart (spec 005, data-model.md §4). One cart per ts_session; a line keeps only the SKU, the
-- quantity and when it was first added: prices and names come from catalog.api on read. The sku is
-- a copy of the catalog id without foreign key (constitution IV). cart_cart is the per-session lock
-- row of concurrent adds (research R2).

CREATE TABLE cart_cart (
    session_id  UUID  PRIMARY KEY
);

CREATE TABLE cart_line (
    session_id  UUID                      NOT NULL REFERENCES cart_cart (session_id),
    sku         VARCHAR(20)               NOT NULL,
    quantity    INTEGER                   NOT NULL CHECK (quantity BETWEEN 1 AND 99),
    added_at    TIMESTAMP WITH TIME ZONE  NOT NULL,
    PRIMARY KEY (session_id, sku)
);
