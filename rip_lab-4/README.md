# ЛР №4 — сервис заказа продуктов

Самостоятельная версия на основе ЛР №3. Требуются JDK 21, Docker Desktop с Linux-контейнерами и свободный порт 8080. Команды выполняются из этой папки в PowerShell.

```powershell
docker compose up -d
.\mvnw.cmd spring-boot:run
```

После запуска откройте http://localhost:8080/swagger-ui/index.html или выполните во втором терминале из этой же папки следующий сценарий.

```powershell
.\demo.ps1
```

Сценарий создаёт продукт, заводит на склад 20 кг, заказывает 3 кг за 450 и ждёт задания PICK. Enter отменяет заказ. После CANCEL количество снова равно 20. Сценарий создаёт реальные записи в учебной БД. При ручном тестировании используйте GET /api/warehouse/orders/{orderId}/events. Сразу после checkout история может быть пустой. Последнее событие определяет актуальное действие.

## Работа модулей

1. OrderService в одной транзакции изменяет остатки и заказ и записывает CREATED или CANCELLED в order_outbox. Откат отменяет все три изменения.
2. OrderPublisher каждые 300 мс выбирает до 20 ожидающих записей по порядку и публикует JSON в grocery.orders.v1 с ключом orderId. Только после подтверждения брокера выставляется sent_at. При сбое возможен повтор с прежним eventId.
3. Warehouse получает события через Kafka и сохраняет задания на сборку PICK или отмену CANCEL. Ограничения уникальности в V3__warehouse.sql и ON CONFLICT DO NOTHING исключают повторный эффект. Склад не списывает товар повторно.
4. Для проверки отказа выполните docker compose stop kafka перед оформлением через Swagger. Проверьте ожидающие сообщения командой ниже. После docker compose start kafka дождитесь появления PICK. Учебная конфигурация рассчитана на один брокер и один экземпляр приложения.

```powershell
docker compose exec postgres psql -U grocery -d grocery_lab4 -c "select * from order_outbox order by id;"
docker compose exec postgres psql -U grocery -d grocery_lab4 -c "select * from warehouse_events order by event_id;"
```

## Проверки

Запустите .\mvnw.cmd verify с работающим Docker. Testcontainers создаёт отдельные PostgreSQL, Redis и Kafka. В CartOrderApiTest проверяются доставка двух событий и повторная обработка первого после отмены. Для остановки сервера нажмите Ctrl+C, затем docker compose down. Данные PostgreSQL сохраняются в томе. Переходя между версиями, сначала освободите порт 8080.

