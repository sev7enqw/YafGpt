# Проверки 0.12.1-dev

Выполнены bash tests/check.sh и JSON_JAR=/tmp/json.jar bash tests/loop.sh на JDK 21. Пройдено 34 проверки команд, планов и сессий, 25 проверок Workspace, 9 сценариев ExportStore. Проверены успешная передача, отсутствие тома, исключение провайдера, отказ доступа, неверная копия, ошибка генерации, прерывание, повреждение локального файла и конфликт имён.

LoopChecks подставляет ответы провайдера и вызывает AgentOrchestrator с реальным Workspace. Проверяет повреждённые аргументы, потерю сети после записи, восстановление из JSON, защиту от повторной записи и повторного ID, diff и отказ передать результат. Этот тест не обращается в OpenAI и не проверяет SQLite или самостоятельный выбор инструментов моделью.

Собраны assembleProbe и assembleRelease. Проверена подпись v3. В манифесте release нет Probe, два ABI, изолированный сервис Sandbox. Лог tests/api29.log относится к старой проверке /join в 0.11.

## Проверка на чистом эмуляторе API 34

Только для изолированного эмулятора без личных данных. Probe автоматически подтверждает операции. При обычном запуске на телефоне используйте только release.

```bash
bash tests/fixtures.sh
./gradlew assembleProbe
adb install --no-incremental -r build/outputs/apk/probe/YafGptStudio-probe.apk
adb shell pm grant local.yaf.studio.probe android.permission.READ_MEDIA_IMAGES
adb shell am start -n local.yaf.studio.probe/local.yaf.studio.Probe --es suite storage
adb logcat -s YafTest AndroidRuntime
```

Проверить содержимое ZIP, PNG и PDF, результаты поиска по месяцу. Для проверки частичного разрешения потребуются фото, созданные другим приложением, и системный выбор пользователя. Полный сценарий с QuickJS и монтажом запускает bash tests/probe.sh.

TelegramChecks прогоняет 13 проверок TelegramSession с синтетическими сообщениями. Проверены группа, несовпадение ID, неверный код, успешное сопряжение, запрет перепривязки и чужого ID, запрет #login, команда владельца, интервал, дубликат update_id, работа после погашения кода и срок действия нового кода. Сеть и Telegram Bot API в тесте не используются.
