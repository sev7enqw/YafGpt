# Компоненты 0.16.0-dev

- Android SDK 35, minSdk 29. Приложение на Java, AGP 8.8.2, Gradle 8.10.2. Условия распространения собственного кода определяет владелец.
- Прямые библиотеки AndroidX Media3 Transformer и Effect 1.5.1, WorkManager 2.10.0. Для полного дерева зависимостей выполнить `./gradlew dependencies --configuration releaseRuntimeClasspath`.
- QuickJS 2025-09-13-2 с bellard.org. Проверка SHA-256 и компиляция NDK в native/build.sh. В сборке два ABI. Тексты лицензий в src/main/assets/licenses и разделе «Доступ».
- Только для тестов на компьютере используются org.json 20250107 с проверкой SHA-256, ffmpeg, Python 3 и ADB. Тестовые данные и Probe не входят в release.
- OkHttp 4.12.0 и Okio 3.6.0 (Square, Apache 2.0) используются для загрузок. Лицензия в src/main/assets/licenses/Apache-2.0.txt. Тест загрузок после разрешения зависимостей Gradle выполняется командой bash tests/transfers.sh.
- jsoup 1.18.3, MIT, лицензия в src/main/assets/licenses/jsoup.txt. Для веб-поиска используется публичная HTML-страница DuckDuckGo, без внешнего SDK и ключа.
