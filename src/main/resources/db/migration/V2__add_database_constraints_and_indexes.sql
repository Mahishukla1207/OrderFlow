ALTER TABLE products
    MODIFY COLUMN name VARCHAR(255) NOT NULL,
    MODIFY COLUMN price DECIMAL(38, 2) NOT NULL,
    MODIFY COLUMN stock_quantity INT NOT NULL,
    MODIFY COLUMN active BIT(1) NOT NULL DEFAULT b'1',
    ADD CONSTRAINT chk_products_price_positive CHECK (price > 0),
    ADD CONSTRAINT chk_products_stock_non_negative CHECK (stock_quantity >= 0);

ALTER TABLE orders
    MODIFY COLUMN total_amount DECIMAL(38, 2) NOT NULL,
    MODIFY COLUMN status ENUM('CANCELLED', 'COMPLETED', 'CONFIRMED', 'PENDING') NOT NULL,
    MODIFY COLUMN created_at DATETIME(6) NOT NULL,
    ADD CONSTRAINT chk_orders_total_non_negative CHECK (total_amount >= 0);

ALTER TABLE order_items
    MODIFY COLUMN quantity INT NOT NULL,
    MODIFY COLUMN unit_price DECIMAL(38, 2) NOT NULL,
    MODIFY COLUMN subtotal DECIMAL(38, 2) NOT NULL,
    ADD CONSTRAINT chk_order_items_quantity_positive CHECK (quantity >= 1),
    ADD CONSTRAINT chk_order_items_unit_price_positive CHECK (unit_price > 0),
    ADD CONSTRAINT chk_order_items_subtotal_positive CHECK (subtotal > 0);

CREATE INDEX idx_orders_status_created_at ON orders (status, created_at);
CREATE INDEX idx_orders_created_at ON orders (created_at);
