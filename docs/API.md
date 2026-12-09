# Fixer JSON API v1

Базовый URL: `https://fixer.pythonanywhere.com/api/v1`.

API использует JSON для обычных запросов и `multipart/form-data` для загрузки файлов. Ответы об ошибках:

```json
{
  "error": {
    "code": "invalid_credentials",
    "message": "Неверный логин или пароль"
  }
}
```

## Авторизация

Веб-cookies и API-токены независимы. После входа передавайте:

```text
Authorization: Bearer YOUR_TOKEN
X-Device-Name: Fixer Linux
```

| Метод | Адрес | Назначение |
|---|---|---|
| GET | `/health` | Проверка связи без аккаунта |
| POST | `/auth/register` | Регистрация и выдача токена |
| POST | `/auth/login` | Вход и выдача токена |
| GET | `/auth/me` | Текущий пользователь |
| POST | `/auth/logout` | Отзыв текущего токена |

Регистрация принимает `username`, `password`, `password2`, `contacts` (массив объектов `service`, `contact`). На сервере хранится только SHA-256-хэш токена.

## Задания

| Метод | Адрес | Назначение |
|---|---|---|
| GET | `/tasks?mode=active&q=` | Активные задания и поиск |
| GET | `/tasks?mode=completed&q=` | Завершённые задания |
| POST | `/tasks` | Создать задание (`title`, `text`, `files`) |
| GET | `/tasks/{id}` | Детали и доступные действия |
| PUT/PATCH | `/tasks/{id}` | Изменить (`title`, `text`, `files`, `delete_files`) |
| DELETE | `/tasks/{id}` | Удалить активное задание автора |
| GET | `/tasks/{id}/files/{filename}` | Скачать файл |
| POST | `/tasks/{id}/respond` | Откликнуться |
| POST | `/tasks/{id}/refuse` | Отказаться от исполнения (`reason`) |
| POST | `/tasks/{id}/refuse-executor` | Автор отклоняет исполнителя (`reason`) |
| POST | `/tasks/{id}/complete-request` | Запросить завершение |
| POST | `/tasks/{id}/complete-respond` | `action=accept` или `reject` |
| GET | `/top` | Рейтинг исполнителей |

## Пользователи и уведомления

| Метод | Адрес | Назначение |
|---|---|---|
| GET | `/users/search?q=` | Поиск пользователей |
| GET | `/users/{username}?tab=` | Профиль и задания (`inprogress`, `completed`, `posted`) |
| GET | `/users/{username}/avatar` | Аватар |
| PUT | `/users/me/contacts` | Заменить список контактов |
| POST | `/users/me/avatar` | Загрузить `avatar` |
| DELETE | `/users/me/avatar` | Удалить аватар |
| GET | `/sessions` | Активные сессии: устройство, IP, город, длительность, текущая |
| GET | `/notifications` | Уведомления и счётчики |
| POST | `/notifications/{id}/read` | Прочитать одно |
| POST | `/notifications/read-all` | Прочитать все |
| DELETE | `/notifications/{id}` | Удалить |

## Чаты

| Метод | Адрес | Назначение |
|---|---|---|
| GET | `/chats` | Диалоги и непрочитанные |
| GET | `/chats/{username}/messages` | История |
| GET | `/chats/{username}/messages?after=ID` | Только новые сообщения |
| POST | `/chats/{username}/messages` | Отправить `body` и/или `attachment` |
| POST | `/chats/{username}/read` | Отметить прочитанным |
| GET | `/chats/{username}/attachments/{name}` | Скачать вложение |

Ограничения совпадают с сайтом: файл задания/чата — до 25 МБ, аватар — до 2 МБ.
