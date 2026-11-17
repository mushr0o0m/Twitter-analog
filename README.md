# Twitter Lab

Лабораторный проект по микросервисам. **User Service** отвечает за аккаунты, роли и выдачу JWT. **Message Service** хранит короткие публикации и подписки, собирает персональную ленту. У каждого приложения своя база PostgreSQL и свои миграции Flyway. Message Service обращается к User Service по HTTP.

Проект использует Java 21, Spring Boot 3.5, WebFlux, Spring Security, R2DBC, PostgreSQL, Flyway, Maven и Docker Compose. Из пары сервисов Arina0212 взяты реактивный стек, JWT и размещение подписок в Message Service. Проекты LysenkoKris и DimaWebexplorer использованы для сверки сценариев пользователей, ролей и ленты. [Messages Service](https://github.com/Arina0212/messages-service) · [Users Service](https://github.com/Arina0212/users-service) · [Twitter](https://github.com/LysenkoKris/twitter) · [UserManagementService](https://github.com/DimaWebexplorer/UserManagementService)

## API

Защищённые маршруты принимают заголовок `Authorization: Bearer <token>`. Регистрация выдаёт роль `guest`. Публикация требует роли `producer`. Роль `admin` даёт право управлять аккаунтами и удалять любые публикации. Роль `subscriber` можно назначить пользователю, подписка доступна любому активному аккаунту.

Регистрация и вход возвращают объект с полями `token`, `tokenType`, `expiresIn` и `user`. Токен действует один час. Email регистронезависимый. Пароль содержит от 8 символов и занимает до 72 байт в UTF-8.

### User Service, порт 19000

| Метод и путь | Доступ | Результат |
| --- | --- | --- |
| `POST /auth/register` | Все | `201`, аккаунт и токен. Поля `firstname`, `lastname`, `email`, `password`, необязательный `phone`. |
| `POST /auth/login` | Все | `200`, аккаунт и токен. Поля `email`, `password`. |
| `GET /users/me` | Вход | `200`, свой профиль. |
| `PATCH /users/me` | Вход | `200`, обновлённый профиль. Поля `firstname`, `lastname`, `phone`, `password`. Пустая строка удаляет телефон. |
| `GET /users/{id}` | Все | `200`, публичный профиль с именем и ролями. |
| `GET /users?ids=1,2` | Вход | `200`, публичные профили по списку из 1–100 ID. Отсутствующие ID пропускаются. |
| `GET /users?role=producer&page=1&limit=20` | Админ | `200`, страница публичных профилей с полями `items`, `page`, `limit` и `hasNext`. Фильтр `role` необязателен. |
| `GET /users/{id}/roles` | Вход | `200`, список ролей пользователя. |
| `GET /roles` | Админ | `200`, справочник ролей. |
| `PUT /users/{id}/roles/{role}` | Админ | `204`, роль назначена. |
| `DELETE /users/{id}/roles/{role}` | Админ | `204`, роль снята. Базовая роль `guest` сохраняется. |
| `DELETE /users/{id}` | Админ | `204`, аккаунт удалён. История его публикаций остаётся доступной. |

### Message Service, порт 19001

| Метод и путь | Доступ | Результат |
| --- | --- | --- |
| `POST /messages` | Автор с ролью `producer` | `201`, опубликованное сообщение. Тело `{"text":"Привет!"}`. |
| `GET /messages/{id}` | Все | `200`, сообщение по ID. |
| `PATCH /messages/{id}` | Автор | `200`, сообщение с обновлённым текстом. |
| `DELETE /messages/{id}` | Автор или админ | `204`, сообщение удалено. |
| `GET /messages` | Все | `200`, общая лента. `author_id` фильтрует сообщения по автору. |
| `GET /messages/feed` | Вход | `200`, сообщения авторов, на которых подписан пользователь. |
| `PUT /subscriptions/{authorId}` | Вход | `204`, подписка на автора с ролью `producer`. |
| `DELETE /subscriptions/{authorId}` | Вход | `204`, подписка удалена. |
| `GET /subscriptions/my` | Вход | `200`, ID авторов, на которых подписан пользователь. |
| `GET /subscribers/my` | Вход | `200`, ID подписчиков пользователя. |

Текст публикации ограничен 5000 символами. Ленты отсортированы от новых публикаций к старым по ID. `limit` по умолчанию равен 20, максимум 100. Ответ содержит `items`, `next` и `limit`. Передайте `next` в параметр `before_id` для следующей страницы. `next: null` означает конец ленты. В персональной ленте Message Service запрашивает публичные профили авторов одним вызовом `GET /users?ids=...`. Если аккаунт автора удалён, публикация сохраняет `authorId`.

API возвращает `400` при неверных данных, `401` при ошибке входа или токена, `403` при недостатке прав, `404` при отсутствии ресурса и `409` при конфликте аккаунта или операции. Message Service проверяет состояние аккаунта и его роли через `GET /users/me`. Если User Service недоступен, защищённые маршруты Message Service возвращают `503`, а общая лента продолжает читаться из своей базы.

## Запуск

Из корня проекта соберите и запустите контейнеры.

```bash
docker compose up --build -d
docker compose ps
```

| Приложение | Базовый URL | Проверка готовности |
| --- | --- | --- |
| User Service | `http://localhost:19000` | `GET /actuator/health/readiness` |
| Message Service | `http://localhost:19001` | `GET /actuator/health/readiness` |

При первом запуске User Service создаёт аккаунт администратора `admin@example.com` / `admin12345`. Это учётная запись для локальной демонстрации. Порты можно переопределить переменными `USER_SERVICE_PORT` и `MESSAGE_SERVICE_PORT`. Docker Compose публикует HTTP-порты на loopback-интерфейсе. Данные хранятся в двух именованных томах и переживают `docker compose down`.

При первом запуске можно задать свои значения `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `USER_DB_PASSWORD` и `MESSAGE_DB_PASSWORD`. Оба сервиса получают один `JWT_SECRET`, минимум 32 байта. Смена секрета делает ранее выданные токены недействительными.

Для сборки JAR-файлов и прогона тестов нужны JDK 21 и запущенный Docker.

```bash
./mvnw clean verify
```

Maven создаст `user-service/target/user-service.jar` и `message-service/target/message-service.jar`.

## Сквозные тесты

С JDK 21 и запущенным Docker выполните из корня проекта.

```bash
./mvnw test
```

JUnit и Testcontainers поднимают две временные базы PostgreSQL. Тесты запускают оба Java-сервиса на свободных локальных портах и проверяют через HTTP регистрацию, JWT, роли, публикации, подписки и пагинацию лент. Testcontainers удаляет временные базы после прогона. Поднимать Docker Compose заранее не требуется.

## Демонстрация

При ручной проверке сначала войдите администратором и зарегистрируйте автора через `POST /auth/register`. Из ответа регистрации возьмите `user.id` и `token`. Назначьте роль запросом `PUT /users/{id}/roles/producer` с токеном администратора, затем опубликуйте сообщение с токеном автора. Зарегистрируйте читателя, подпишите его на автора и откройте `GET /messages/feed` с токеном читателя. Уже выданный токен автора работает сразу после назначения роли.
