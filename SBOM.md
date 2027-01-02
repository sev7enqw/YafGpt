# Компоненты 0.16.0-dev

- Android SDK 35, minSdk 29. Приложение на Java, AGP 8.8.2, Gradle 8.10.2. Условия распространения собственного кода определяет владелец.
- Прямые библиотеки AndroidX Media3 Transformer и Effect 1.5.1, WorkManager 2.10.0. Для полного дерева зависимостей выполнить `./gradlew dependencies --configuration releaseRuntimeClasspath`.
- QuickJS 2025-09-13-2 с bellard.org. Проверка SHA-256 и компиляция NDK в native/build.sh. В сборке два ABI. Тексты лицензий в src/main/assets/licenses и разделе «Доступ».
- Только для тестов на компьютере используются org.json 20250107 с проверкой SHA-256, ffmpeg, Python 3 и ADB. Тестовые данные и Probe не входят в release.
- OkHttp 4.12.0 и Okio 3.6.0 (Square, Apache 2.0) используются для загрузок. Лицензия в src/main/assets/licenses/Apache-2.0.txt. Тест загрузок после разрешения зависимостей Gradle выполняется командой bash tests/transfers.sh.
- jsoup 1.18.3, MIT, лицензия в src/main/assets/licenses/jsoup.txt. Для веб-поиска используется публичная HTML-страница DuckDuckGo, без внешнего SDK и ключа.

## 0.19.0-dev

MicroPython v1.30.0, MIT. https://github.com/micropython/micropython/tree/v1.30.0/ports/embed
Archive https://codeload.github.com/micropython/micropython/tar.gz/refs/tags/v1.30.0
SHA-256 486ffc62d446bea359a531936497f16d0c860798e645f287a412834702d4148c
See native/python/build.sh, mpconfigport.h, bridge.c and LICENSE. The embedded build packages libpythonstudio.so for arm64-v8a and x86_64. License in assets/licenses/MicroPython.txt.

## 0.19.6-dev

WAMR 2.4.4 (Bytecode Alliance). Apache-2.0 WITH LLVM-exception. See src/main/assets/licenses/WAMR.txt.
Source https://codeload.github.com/bytecodealliance/wasm-micro-runtime/tar.gz/refs/tags/WAMR-2.4.4
SHA-256 03ad51037f06235577b765ee042a462326d8919300107af4546719c35525b298
Build: native/wasm/build.sh, CMakeLists.txt, bridge.c. Interpreter only. No WASI, JIT or AOT. Output libyafwasm.so for arm64-v8a and x86_64.

## 0.25.0-dev

com.android.tools.build:apksig:8.8.2 from Google Maven. Apache-2.0. See src/main/assets/licenses/apksig.txt. Used in ApkSeal for APK v2 signing and verification. The local signing key is created by Android Keystore for one build and deleted in a finally block. No private key is written to the project.

## 0.33.0-dev


* io.github.reandroid:ARSCLib:1.4.0, Apache-2.0. Maven Central SHA-256 0cc95b160ba4c731a5cadb455f32b79f4e64b4160bc5ec3e5183ea3676b385ce. https://github.com/REAndroid/ARSCLib. Only resource operations are invoked. Packaged framework APKs excluded.
* com.android.tools.build:apksig:8.8.2, Apache-2.0. Google Maven SHA-256 c070ed1394629d74641aa0906f60b2ffa1ee77e6366a1f93437f59717b1aeb89. https://android.googlesource.com/platform/tools/apksig/. Android signing constraints https://developer.android.com/studio/publish/app-signing.
* Both licenses are included in assets/licenses. Test fixture fonts from the host are not part of Studio. The example archive carries the DejaVu license separately.
