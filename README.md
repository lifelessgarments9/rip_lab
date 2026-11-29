# Grocery store REST API

Spring Boot 3 application. Data is
kept in memory and is cleared when the application restarts. Java 21 and Maven
are required.

## Run

```shell
mvn spring-boot:run
```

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
