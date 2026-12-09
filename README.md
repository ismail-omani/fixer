# Fixer

Веб-платформа для публикации заданий, поиска исполнителей и общения во встроенном чате.

Сайт: **https://fixer.pythonanywhere.com**  
Репозиторий: **https://github.com/ismail-omani/fixer**

## Возможности

- регистрация, профили, контакты и аватары;
- активные и завершённые задания, поиск и файлы;
- отклики, отказ от исполнения и подтверждение выполнения;
- рейтинг лучших исполнителей;
- личные сообщения и вложения;
- автоматически обновляемые уведомления и счётчики;
- русский и английский интерфейс, светлая и тёмная темы;
- адаптивный интерфейс для телефона и компьютера;
- JSON API `/api/v1` для нативных клиентов.

## Linux desktop

Нативное приложение на **Kotlin + Compose Desktop**. Оно не открывает сайт в WebView: собственный интерфейс обращается к Fixer через `/api/v1`.

Поддерживаются:

- Direct, HTTP-прокси и **SOCKS5** с ручным вводом адреса;
- необязательная авторизация прокси;
- проверка соединения до входа в аккаунт;
- задания, чаты, профили, уведомления и файлы;
- список активных сессий с устройством, IP, городом и длительностью;
- уведомления о сообщениях, заданиях и новых входах;
- понятные сообщения при отсутствии сети;
- проверка и установка обновлений из GitHub Releases.

### Установка

```bash
curl -fsSL https://raw.githubusercontent.com/ismail-omani/fixer/main/install.sh | bash
```

Также можно скачать `install.sh` из [последнего релиза](https://github.com/ismail-omani/fixer/releases/latest) и запустить:

```bash
chmod +x install.sh
./install.sh
```

Установщик скачивает AppImage в `~/.local/opt/fixer/fixer.AppImage` и создаёт ярлык в меню приложений. Если существует каталог `~/Desktop`, ярлык создаётся и на рабочем столе.

### Запуск без установки

Скачайте AppImage из релиза:

```bash
chmod +x fixer-1.0.4-x86_64.AppImage
./fixer-1.0.4-x86_64.AppImage
```

Если в системе нет FUSE:

```bash
./fixer-1.0.4-x86_64.AppImage --appimage-extract-and-run
```

Для работы готового AppImage Java не требуется.

### Подключение и приватность

Прокси можно выбрать до входа. Все API-запросы, файлы и обновления используют выбранное подключение. Пароли прокси и Bearer-токены не выводятся в журналы и не входят в дистрибутив.

При недоступности сервера приложение сообщает «Не удалось подключиться» или «Не удалось получить информацию» и позволяет повторить запрос либо изменить прокси.

## Android

В каталоге `android/` находится Android WebView-клиент сайта. Готовый APK собирается командой:

```bash
gradle -p android assembleDebug
```

## API

Базовый адрес:

```text
https://fixer.pythonanywhere.com/api/v1
```

Проверка доступности без авторизации:

```bash
curl https://fixer.pythonanywhere.com/api/v1/health
```

Вход и использование Bearer-токена:

```bash
curl -X POST https://fixer.pythonanywhere.com/api/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"USER","password":"PASSWORD"}'

curl https://fixer.pythonanywhere.com/api/v1/tasks \
  -H 'Authorization: Bearer YOUR_TOKEN'
```

Подробнее: [docs/API.md](docs/API.md).

## Разработка

### Сервер

Требования: Python 3.12.

```bash
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
.venv/bin/python app.py
```

Сервер слушает порт `5000`. Таблицы SQLite и новые таблицы API создаются автоматически при запуске.

Проверки:

```bash
python -m unittest discover -s tests -v
```

### Нативный Linux-клиент

Требования для сборки: JDK 17.

```bash
./linux/gradlew -p linux test
./linux/gradlew -p linux run
./appimage.sh
```

Результат: `dist/fixer-1.0.4-x86_64.AppImage`.

## Обновление сайта на PythonAnywhere

```bash
cd ~/fixer
git pull
```

Если изменился `deploy/pythonanywhere/requirements-pa.txt`:

```bash
pip3.12 install --user -r deploy/pythonanywhere/requirements-pa.txt
```

Затем в панели PythonAnywhere: **Web → Reload**.

Полная инструкция по развёртыванию и резервному копированию: [deploy/pythonanywhere/README.md](deploy/pythonanywhere/README.md).

## Структура

```text
app.py, api.py       Flask-сайт и JSON API
auth.py, db.py       сессии, Bearer-токены и SQLite
tasks.py, chat.py    задания и сообщения
users.py             профили, контакты, аватары, уведомления
static/, templates/  адаптивный веб-интерфейс
linux/               нативный Compose Desktop-клиент
android/             Android-клиент
tests/               end-to-end тесты API
deploy/              развёртывание
```
