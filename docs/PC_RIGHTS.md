# Права с компьютера (R15) — один раз на каждый телефон

Аккаунты не удаляются, сброса нет. Нужен компьютер с Windows и кабель USB.

## Подготовка компьютера
Скачать https://dl.google.com/android/repository/platform-tools-latest-windows.zip, распаковать в `C:\platform-tools`.

## Подготовка телефона
- Включить «Для разработчиков»: Настройки → О телефоне → 7 раз нажать на «Версия ОС» (Xiaomi) / «Номер сборки» (Meizu).
- Включить «Отладка по USB». На Xiaomi ещё «Отладка по USB (Настройки безопасности)» — без неё права не выдаются.
- Подключить кабель, на телефоне разрешить отладку для этого компьютера.
- В «Родительском контроле» на время включить «Снять все ограничения» (иначе Настройки закрыты PIN-ом).

## Команды (Командная строка Windows, по одной)
```
cd /d C:\platform-tools
adb devices
adb shell pm grant ru.atlas404.androidblock android.permission.WRITE_SECURE_SETTINGS
adb shell dumpsys deviceidle whitelist +ru.atlas404.androidblock & adb shell cmd appops set ru.atlas404.androidblock RUN_ANY_IN_BACKGROUND allow & adb shell cmd appops set ru.atlas404.androidblock RUN_IN_BACKGROUND allow & adb shell cmd appops set ru.atlas404.androidblock 10008 allow
```
Учёт времени (M2, «Статистика использования») — если программы нет в списке «Доступ к данным об использовании» (Meizu, FB2-2):
```
adb shell cmd appops set ru.atlas404.androidblock GET_USAGE_STATS allow
```
Ответа нет — значит, выдано; красная плашка «Время сейчас не считается» на экране ребёнка пропадает в течение минуты.

Последняя команда на Meizu пишет «Unknown operation» или «IllegalArgumentException: Bad operation #10008» — это нормально (10008 — автозапуск Xiaomi). Проверено на Meizu Lucky 08 05.12.2026: остальные права выданы.

## Если не получается (проверено на Xiaomi 05.12.2026)
- `SecurityException ... GRANT_RUNTIME_PERMISSIONS` — не включён (или не применился) «Отладка по USB (Настройки безопасности)». Включить, перезагрузить телефон, проверить: `adb shell getprop persist.security.adbinput` должно дать `1`.
- `adb devices` пишет `authorizing` / `unauthorized`, окно «Разрешить отладку» на телефоне не появляется — перезагрузить **компьютер** (помогло), затем снова `adb devices` и «Всегда разрешать». Перед этим можно удалить ключ: `adb kill-server & del "%USERPROFILE%\.android\adbkey" "%USERPROFILE%\.android\adbkey.pub"` и на телефоне «Отозвать авторизацию отладки по USB».
- Запасной путь без кабеля: «Беспроводная отладка» → «Подключить устройство с помощью кода» → `adb pair <адрес:порт> <код>`, затем `adb connect <адрес:порт с главного экрана беспроводной отладки>`.

## Проверка
«Родительский контроль» → Настройки → «Состояние контроля»: «✓ Права с компьютера выданы — контроль включается сам».
После этого «Отладку по USB» можно выключить — права сохраняются.
