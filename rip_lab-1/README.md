# Grocery store REST API

Spring Boot 3 application for a product catalog, warehouse inventory, shopping
carts, and orders. Data is kept in memory and cleared when the application
restarts. Java 21 is required. The Maven Wrapper downloads Maven on first use.

## Run

```shell
./mvnw spring-boot:run
```

On Windows, use `mvnw.cmd spring-boot:run`. Run the test suite with
`./mvnw verify`. Swagger UI is available at `/swagger-ui/index.html`, and the
OpenAPI document is available at `/v3/api-docs`.

## API

| Method | Endpoint | Description |
| --- | --- | --- |
| POST | `/api/products` | Create a product |
| GET | `/api/products` | List products; optional `?category=...` filter |
| GET | `/api/products/{id}` | Get a product |
| PUT | `/api/products/{id}` | Replace product details |
| DELETE | `/api/products/{id}` | Delete a product with no remaining stock |
| GET | `/api/products/{id}/inventory` | List inventory across warehouses |
| POST | `/api/products/{id}/inventory/add` | Add stock |
| POST | `/api/products/{id}/inventory/remove` | Remove available stock |

Product request example:

```json
{
  "name": "Apples",
  "description": "Fresh apples",
  "category": "Fruit",
  "unit": "kg",
  "price": 2.50
}
```

Stock request example:

```json
{
  "warehouse": "Central",
  "quantity": 10.500
}
```

Insufficient stock and attempts to delete a product with stock return HTTP 409.
Invalid request bodies return HTTP 400, and missing resources return HTTP 404.

## Carts and orders

| Method | Endpoint | Request or result |
| --- | --- | --- |
| POST | `/api/carts` | Create a cart with `{"customerId": 1}`. Returns HTTP 201. |
| GET | `/api/carts/{id}` | Return the cart, its items, and `totalPrice`. |
| POST | `/api/carts/{id}/items` | Add `{"productId": 1, "quantity": 1.5}`. Adding the same product increases the existing quantity. |
| PUT | `/api/carts/{id}/items/{itemId}` | Set the quantity with `{"quantity": 2}`. |
| DELETE | `/api/carts/{id}/items/{itemId}` | Remove the item. Returns HTTP 204. |
| POST | `/api/carts/{id}/checkout` | Create an order. Returns HTTP 201 and a `Location` header for the order. |
| GET | `/api/orders/{id}` | Return the order and its status. |
| PATCH | `/api/orders/{id}/cancel` | Cancel the order and return quantities to the original warehouses. |
| GET | `/api/orders?customerId=1` | Return the customer's order history, including cancelled orders. |

Cart prices reflect the current catalog until checkout, when prices and totals
are fixed. If a product was deleted from the catalog, its active cart item has
null prices and contributes nothing to the total. Remove the item before
checking out.

Checkout verifies all quantities before deducting stock and locks the cart
against edits. Empty carts, insufficient stock, repeated checkout, edits to a
checked-out cart, and repeated cancellation return HTTP 409. A product in an
order that can still be cancelled cannot be deleted, even if its stock is zero.
The customer ID is supplied by the caller.
