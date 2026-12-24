# Продуктовый магазин · Лабораторная работа № 2

REST API на Java 21, Spring Boot 3.5.7 и Spring Data JPA. Каталог, остатки, корзины, заказы и история списаний хранятся в PostgreSQL 16. Клиент передаёт идентификатор покупателя при создании корзины.

## Запуск

Нужны JDK 21, Docker с Compose v2 и доступ к сети при первой загрузке зависимостей и образов. Maven Wrapper входит в проект. Выполните в каталоге с `pom.xml` следующие команды.

```bash
docker compose up -d --wait
./mvnw spring-boot:run
```

В Windows PowerShell используйте `.\mvnw.cmd` вместо `./mvnw`. Если при распаковке в Linux потерялось право запуска, выполните `chmod +x mvnw`.

- [Swagger UI](http://localhost:8080/swagger-ui/index.html)
- [OpenAPI JSON](http://localhost:8080/v3/api-docs)
- Для остановки приложения нажмите Ctrl+C. Команда `docker compose down` остановит БД и сохранит именованный том `grocery_data`. При следующем запуске данные будут доступны. Флаг `-v` удаляет том вместе с данными.

### Подключение

| Переменная | По умолчанию | Назначение |
|---|---|---|
| DB_HOST | localhost | Адрес сервера для приложения |
| DB_PORT | 5432 | Порт на машине разработчика |
| DB_NAME | grocery | База данных |
| DB_USER | grocery | Пользователь |
| DB_PASSWORD | grocery | Пароль для локальной разработки |

Чтобы изменить значения, экспортируйте переменные в терминале до запуска Compose и приложения. Например, при занятом порте выполните `export DB_PORT=55432`. Пользователь, пароль и база создаются при первом запуске PostgreSQL с пустым томом. Изменение переменных не обновляет существующий пароль в базе.

При старте Flyway применяет SQL из `src/main/resources/db/migration`. V1 создаёт таблицы и ограничения, V2 добавляет индексы. Hibernate проверяет схему через `ddl-auto=validate`. Изменения схемы вносят новой версией миграции. Сессия JPA завершается в сервисном слое, Open Session in View отключён.

## Схема базы данных

```mermaid
erDiagram
    grocery_products ||--o{ inventory_items : "хранится на складах"
    grocery_products ||--o{ cart_items : "входит в позиции"
    shopping_carts ||--o{ cart_items : "содержит"
    shopping_carts ||--o| grocery_orders : "оформляется"
    grocery_orders ||--|{ order_stock_allocations : "списывает"
    inventory_items ||--o{ order_stock_allocations : "источник"
    grocery_products {
        bigint id PK
        varchar name
        varchar description
        varchar category
        varchar unit
        numeric price
        boolean deleted
    }
    inventory_items {
        bigint id PK
        bigint product_id FK
        varchar warehouse
        numeric quantity
        timestamp updated_at
    }
    shopping_carts {
        bigint id PK
        bigint customer_id
        timestamp created_at
        varchar status
    }
    cart_items {
        bigint id PK
        bigint cart_id FK
        bigint product_id FK
        numeric quantity
        numeric unit_price
    }
    grocery_orders {
        bigint id PK
        bigint cart_id FK, UK
        numeric total_price
        varchar status
        timestamp created_at
    }
    order_stock_allocations {
        bigint id PK
        bigint order_id FK
        bigint inventory_id FK
        numeric quantity
    }
```

- У товара может быть несколько складских записей. Уникальный индекс по `product_id, lower(warehouse)` объединяет разные варианты регистра названия. Остаток не может быть отрицательным.
- У корзины есть коллекция позиций (`@OneToMany`). Каждая позиция ссылается на корзину и товар (`@ManyToOne`). Пара `cart_id, product_id` уникальна. Повторное добавление увеличивает количество.
- На одну корзину приходится не более одного заказа (`@OneToOne` и `UNIQUE`). Покупатель определяется через корзину. Индекс по `customer_id, id` помогает найти его корзины.
- Каждое списание ссылается на заказ и конкретную строку остатка. Пара `order_id, inventory_id` уникальна. Сведения о списаниях остаются после отмены.
- Для денежных расчётов используется `BigDecimal`. Цена товара и её снимок имеют тип `NUMERIC(12,2)`. Количества и итог заказа используют `NUMERIC` без заданного масштаба. Например, 1,1254 кг по 2,50 дают 2,8135.
- Активная корзина показывает текущие цены. Удаление ставит товару `deleted=true`. Он исчезает из каталога, а в активной корзине его цена и стоимость позиции становятся `null`. Удалите такую позицию перед оформлением. В закрытой корзине сохраняется `unit_price`, в заказе — `total_price`. Удаление запрещено при положительном остатке или наличии заказа со статусом `CREATED`.

## Транзакции и конкуренция

Сервисы помечены `@Transactional`. Методы чтения используют `readOnly=true`, а чтение корзины — ещё и `REPEATABLE_READ` для согласованного снимка нескольких запросов. Вызов из контроллера проходит через прокси Spring. Вложенные вызовы других сервисов с распространением `REQUIRED` участвуют в текущей транзакции. При вызове метода внутри того же объекта транзакцию задаёт внешний метод.

1. При редактировании или оформлении блокируется строка корзины. Изменять можно только корзину `ACTIVE`.
2. В `OrderService.checkout` блокируются товары по возрастанию ID, затем остатки по ID товара и ID складской записи. Запросы с `PESSIMISTIC_WRITE` удерживают блокировки до завершения транзакции. Один порядок уменьшает риск взаимных блокировок, даже когда товары добавляли в разном порядке.
3. Сервис проверяет наличие всех товаров и формирует план списания по названиям складов. После успешной проверки списывает количества, фиксирует цены, сохраняет заказ и распределение по складам, переводит корзину в `CHECKED_OUT`.
4. При отмене блокируется заказ, проверяется статус, затем блокируются исходные остатки в том же порядке. Количества возвращаются по записям списаний. Заказ становится `CANCELLED`, корзина остаётся закрытой. Повторный запрос после ожидания видит новый статус и получает HTTP 409.
5. Поставка, ручное списание и удаление блокируют товар до работы с остатками. Это защищает и первую поставку, когда складской записи ещё нет.

Если возникает необработанное исключение времени выполнения, Spring откатывает транзакцию целиком. В частности, ошибка сохранения списания отменяет и создание заказа, и изменения остатков. При нехватке товара операция останавливается ещё до списания.

## Тесты и сборка

При работающем Docker выполните одну из команд. Тесты запускают отдельный PostgreSQL 16 через Testcontainers и `@ServiceConnection`. Запускать Compose для них не нужно.

```bash
./mvnw test
./mvnw clean verify
```

Вторая команда также создаёт исполняемый JAR. С запущенной базой из Compose его можно запустить командой `java -jar target/grocery-store-0.0.1-SNAPSHOT.jar`.

`ProductInventoryApiTest` проверяет CRUD, категории, валидацию и остатки. `CartOrderApiTest` проверяет связи, цены, недостаток товара, оформление, отмену и параллельные запросы. В тесте отката `TransactionTemplate` открывает транзакцию, `flush()` отправляет изменения в БД, а JDBC проверяет списание и связи. Затем тест намеренно выбрасывает исключение. После rollback отдельные запросы подтверждают восстановление количества, отсутствие заказа и снимка цены, активный статус корзины.

## Демонстрация через HTTP

Выполните в Bash с установленными curl и jq. Значения ID берутся из ответов API, поэтому пример можно повторить на непустой базе.

```bash
api=http://localhost:8080/api
post_json() { curl -fsS -H 'Content-Type: application/json' -d "$2" "$api/$1"; }

p=$(post_json products '{"name":"Груши","category":"Фрукты","unit":"кг","price":2.50}' | jq -r .id)
post_json "products/$p/inventory/add" '{"warehouse":"Central","quantity":2}'
post_json "products/$p/inventory/add" '{"warehouse":"North","quantity":3}'
c=$(post_json carts '{"customerId":101}' | jq -r .id)
post_json "carts/$c/items" "{\"productId\":$p,\"quantity\":3.25}"
o=$(curl -fsS -X POST "$api/carts/$c/checkout" | jq -r .id)
curl -sS "$api/orders/$o"
curl -sS "$api/products/$p/inventory"
curl -i -X POST "$api/carts/$c/checkout"
```

Ожидаются сумма 8,125, остатки 0 и 1,75, затем HTTP 409 при повторном оформлении. Измените цену и проверьте историю.

```bash
curl -fsS -X PUT -H 'Content-Type: application/json' \
  -d '{"name":"Груши","category":"Фрукты","unit":"кг","price":10}' "$api/products/$p"
curl -sS "$api/carts/$c"
curl -sS "$api/orders?customerId=101"
```

Цена в позиции останется 2,50. Для демонстрации сохранности данных перезапустите приложение в другом терминале и выполните в исходном терминале следующие команды.

```bash
curl -i -X PATCH "$api/orders/$o/cancel"
curl -sS "$api/products/$p/inventory"
curl -i -X PATCH "$api/orders/$o/cancel"
docker compose exec postgres psql -U "${DB_USER:-grocery}" -d "${DB_NAME:-grocery}" -c \
  "SELECT o.id, o.status, i.warehouse, a.quantity FROM grocery_orders o
   JOIN order_stock_allocations a ON a.order_id=o.id
   JOIN inventory_items i ON i.id=a.inventory_id WHERE o.id=$o ORDER BY i.warehouse"
```

Остатки вернутся к 2 и 3. Вторая отмена даст HTTP 409. В SQL останется история списаний 2 и 1,25 со статусом заказа `CANCELLED`.

## Маршруты

| Метод | Путь | Действие |
|---|---|---|
| GET, POST | `/api/products` | Список с необязательным фильтром category или создание |
| GET, PUT, DELETE | `/api/products/{id}` | Чтение, замена полей или удаление |
| GET | `/api/products/{id}/inventory` | Остатки по складам |
| POST | `/api/products/{id}/inventory/add`, `/api/products/{id}/inventory/remove` | Поставка или списание |
| POST | `/api/carts` | Создание корзины |
| GET | `/api/carts/{id}` | Позиции и сумма |
| POST | `/api/carts/{id}/items` | Добавление позиции |
| PUT, DELETE | `/api/carts/{id}/items/{itemId}` | Изменение количества или удаление позиции |
| POST | `/api/carts/{id}/checkout` | Оформление заказа |
| GET | `/api/orders/{id}`, `/api/orders?customerId=101` | Заказ или история покупателя |
| PATCH | `/api/orders/{id}/cancel` | Отмена заказа |

Ошибки валидации возвращают HTTP 400, отсутствующие ресурсы — 404, конфликты бизнес-правил — 409.
