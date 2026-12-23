# Продуктовый магазин · Лабораторная работа № 3

Java 21, Spring Boot 3.5.7, Spring Data JPA, Flyway, PostgreSQL 16, Spring Cache и Redis 7. Все постоянные данные хранятся в PostgreSQL. Несколько экземпляров приложения могут использовать один Redis и общий префикс ключей.

## Запуск

В каталоге `lab3` с установленными JDK 21 и Docker Compose v2 выполните команды ниже. Системный Maven не нужен.

```bash
docker compose up -d --wait
docker compose ps
docker compose exec redis redis-cli ping
./mvnw spring-boot:run
```

Ответ Redis — `PONG`. Приложение по умолчанию слушает порт 8080. Откройте [Swagger UI](http://localhost:8080/swagger-ui/index.html) или [OpenAPI](http://localhost:8080/v3/api-docs). В Windows PowerShell используйте `.\mvnw.cmd`.

| Переменная | По умолчанию | Назначение |
|---|---|---|
| DB_HOST | localhost | Хост PostgreSQL |
| DB_PORT | 5433 | Порт PostgreSQL на машине разработчика |
| DB_NAME | grocery_lab3 | База третьей работы |
| DB_USER, DB_PASSWORD | grocery, grocery | Локальные учётные данные PostgreSQL |
| REDIS_HOST | localhost | Хост Redis |
| REDIS_PORT | 6379 | Порт Redis на машине разработчика |
| CACHE_PREFIX | `grocery:lab3:` | Пространство ключей, включая завершающее двоеточие |

При необходимости экспортируйте значения до старта Compose и приложения, например `export REDIS_PORT=6380`. У второй работы отдельные база, порт и том. В lab3 PostgreSQL использует именованный том `grocery_lab3_data`. При старте Flyway применяет исходные миграции V1 и V2, Hibernate проверяет схему. Redis доступен через loopback, снимки RDB и журнал AOF отключены. После перезапуска Redis кэш заполняется заново.

Остановка приложения — Ctrl+C, остановка сервисов — `docker compose down`. Флаг `-v` удаляет том с данными PostgreSQL.

## Два сценария Cache-aside

| GET | Ключ при стандартном префиксе | Значение | TTL |
|---|---|---|---|
| `/api/products/1` | `grocery:lab3:product::1` | ProductResponse | 600 с |
| `/api/products` | `grocery:lab3:products::all` | List&lt;ProductResponse&gt; | 120 с |
| `/api/products?category=Fruit` | `grocery:lab3:products::category:fruit` | List&lt;ProductResponse&gt; | 120 с |

1. **Карточка.** При чтении одной позиции каталога Spring проверяет ключ по ID. При попадании возвращает готовый DTO. При промахе вызывает метод `getProductById`, читает активный товар из PostgreSQL и помещает результат в Redis. Исключения, HTTP 404 и null не записываются. Отдельная карточка меняется относительно редко, поэтому хранится до десяти минут.
2. **Список.** Метод `getAllProducts` загружает весь каталог или товары одной категории. Название фильтра обрабатывается через `trim()` и `toLowerCase(Locale.ROOT)`. Без фильтра и при пустой строке используется `all`. Категория с именем all получает отдельный ключ `category:all`. Изменение любого из нескольких товаров может повлиять на результат, поэтому список хранится до двух минут.

Каждое значение имеет тип Redis String. Клиенту нужен весь готовый ответ, и приложение читает его одной командой GET. Jackson получает конкретный тип DTO или списка с типом элемента. Это сохраняет BigDecimal и исключает попадание JPA-сущностей и прокси Hibernate в кэш. Сроки задают свойства `grocery.cache.product-ttl` и `grocery.cache.products-ttl`. Чтение не продлевает TTL.

## Инвалидация и границы транзакций

| Операция | Что удаляется после commit |
|---|---|
| Создание товара | Все списки в `products` |
| Изменение товара | Карточка этого ID в `product` и все списки |
| Логическое удаление | Карточка этого ID и все списки. Следующий GET карточки вернёт 404 |

При смене категории меняются старый и новый списки. Поэтому `@CacheEvict(allEntries = true)` очищает только пространство `products` текущего префикса. RedisCacheWriter обходит его через SCAN. Карточки других товаров остаются на месте.

У кэширующего аспекта приоритет `LOWEST_PRECEDENCE - 1`, у транзакционного — `LOWEST_PRECEDENCE`. На входе первым работает CacheInterceptor, поэтому при попадании не открывается транзакция JPA. При обычной записи TransactionInterceptor завершает транзакцию до возврата в кэширующий аспект. Если сервис участвует во внешней транзакции, `transactionAware()` переносит операции записи и очистки на её успешный commit. При rollback они отменяются. Тесты проверяют и порядок аспектов в прокси, и наличие ключей на границах реальной транзакции.

PostgreSQL и Redis не участвуют в общей атомарной транзакции. При сбое Redis после commit или совпадении по времени старого чтения и записи устаревшее значение может сохраниться до истечения TTL. Кэш используется только для просмотра каталога.

Склад, корзина, оформление и отмена всегда работают с PostgreSQL. `requireActiveProduct` проверяет существование активной записи через репозиторий. При оформлении цены читаются из заблокированных товаров. Количества меняются под блокировками, а отмена использует фактические списания. Просроченная карточка не должна влиять на сумму заказа и возможность продажи.

## Демонстрация Redis

Запустите приложение, затем откройте второй терминал в lab3. Нужны Bash, curl и jq. Пример рассчитан на стандартные настройки. Для проверки попадания можно запустить приложение с выводом SQL через `SPRING_JPA_SHOW_SQL=true ./mvnw spring-boot:run`. Тогда у первого GET в журнале будет SELECT товара, у повторного GET — только обращение к кэшу без нового SELECT.

```bash
api=http://localhost:8080/api/products
p=$(curl -fsS -H 'Content-Type: application/json' \
  -d '{"name":"Apple","category":"Fruit","unit":"kg","price":2.50}' "$api" | jq -r .id)
key="grocery:lab3:product::$p"
docker compose exec -T redis redis-cli EXISTS "$key"           # 0
curl -fsS "$api/$p" | jq
docker compose exec -T redis redis-cli GET "$key"              # JSON, цена 2.50
docker compose exec -T redis redis-cli TTL "$key"              # около 600
curl -fsS "$api/$p" | jq                                     # попадание

curl -fsS "$api" | jq
curl -fsS "$api?category=Fruit" | jq
curl -fsS "$api?category=FRUIT" | jq
docker compose exec -T redis redis-cli TTL grocery:lab3:products::all
docker compose exec -T redis redis-cli TTL grocery:lab3:products::category:fruit
docker compose exec -T redis redis-cli SCAN 0 MATCH 'grocery:lab3:*' COUNT 100

curl -fsS -X PUT -H 'Content-Type: application/json' \
  -d '{"name":"Apple","category":"Fruit","unit":"kg","price":4.75}' "$api/$p" | jq
docker compose exec -T redis redis-cli EXISTS "$key"           # 0
docker compose exec -T redis redis-cli EXISTS grocery:lab3:products::all grocery:lab3:products::category:fruit
curl -fsS "$api/$p" | jq                                     # обновлённая цена
docker compose exec -T redis redis-cli GET "$key"              # JSON, цена 4.75
docker compose exec -T redis redis-cli TTL "$key"
```

Оба списка имеют TTL около 120 секунд. При ненулевом курсоре SCAN повторяйте команду с полученным курсором до нуля. Для полного обхода также подходит `docker compose exec redis redis-cli --scan --pattern 'grocery:lab3:*'`. TTL, равный -2, означает отсутствие ключа.

## Тесты и сборка

При работающем Docker выполните в lab3 следующие команды по необходимости. Compose для тестов не требуется. Testcontainers поднимает изолированные PostgreSQL 16 и Redis 7 с динамическими портами, Spring Boot получает подключения через `@ServiceConnection`.

```bash
./mvnw test
./mvnw -Dtest=ProductCacheTest,ProductCacheExpiryTest test
./mvnw clean verify
```

Последняя команда также создаёт JAR. Для его запуска после старта Compose выполните `java -jar target/grocery-store-0.0.1-SNAPSHOT.jar`.

- `ProductCacheTest` проверяет Redis String, JSON, точность цены, TTL, фильтры, инвалидацию, rollback, HTTP 404 и порядок аспектов. MockitoSpyBean на настоящем репозитории подтверждает, что два чтения карточки вызывают один запрос. Отдельный тест подставляет в Redis неверную цену и проверяет оформление по цене из PostgreSQL.
- `ProductCacheExpiryTest` использует тестовый профиль `short-ttl` со сроком две секунды. После исчезновения ключей тест проверяет повторные вызовы репозитория и заполнение Redis.
- `ProductInventoryApiTest` и `CartOrderApiTest` сохраняют проверки второй работы, включая параллельное оформление и отмену заказа, возврат на исходные склады и откат после flush.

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
