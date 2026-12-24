CREATE INDEX idx_product_category ON grocery_products(lower(category), id) WHERE NOT deleted;
CREATE INDEX idx_customer_carts ON shopping_carts(customer_id, id);
CREATE INDEX idx_cart_positions ON cart_items(cart_id, id);
CREATE INDEX idx_allocations_inventory ON order_stock_allocations(inventory_id);
