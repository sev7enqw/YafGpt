# Компоненты 0.12.1-dev

- Android SDK 35, minSdk 29. Приложение на Java, AGP 8.8.2, Gradle 8.10.2. Условия распространения собственного кода определяет владелец.
- Прямые библиотеки AndroidX Media3 Transformer и Effect 1.5.1, WorkManager 2.10.0. Для полного дерева зависимостей выполнить `./gradlew dependencies --configuration releaseRuntimeClasspath`.
- QuickJS 2025-09-13-2 с bellard.org. Проверка SHA-256 и компиляция NDK в native/build.sh. В сборке два ABI. Тексты лицензий в src/main/assets/licenses и разделе «Доступ».
- Только для тестов на компьютере используются org.json 20250107 с проверкой SHA-256, ffmpeg, Python 3 и ADB. Тестовые данные и Probe не входят в release.
