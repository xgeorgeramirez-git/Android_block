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
Последняя команда на Meizu может написать «Unknown operation» про 10008 — это нормально (10008 — автозапуск Xiaomi).

## Проверка
«Родительский контроль» → Настройки → «Состояние контроля»: «✓ Права с компьютера выданы — контроль включается сам».
После этого «Отладку по USB» можно выключить — права сохраняются.
