# Совместимость YafOS

Аудит перед расширением 20c9ceb. Источники с номерами перечислены в конце. Изучены документы и публичные репозитории. Оценки нагрузки ниже качественные. Замеров скорости и памяти чужих движков на Tecno пока нет. В APK нет перечисленных ниже гостевых систем и сторонних трансляторов.

## Выбор исполнения

| Вариант | Совместимость, лицензирование и стоимость | Решение |
|---|---|---|
| Android, Java, NDK, JNI, QuickJS | В проекте уже есть JNI для arm64-v8a и x86_64, CPU и память ограничены в native/runner.c. QuickJS MIT. Низкая стоимость поддержки текущей сборки. | Реально собирается. Нативный JNI проверяется на хосте. Android 10+ запрещает прямой запуск файлов app home для приложений с target 29+. Утилиты читаются как данные интерпретатора. Ссылки 24, 61. |
| CPython | Официальная модель Android — встраивание интерпретатора. PSF, зависимости и расширения требуют отдельных лицензий и сборок на каждую ABI. Выше расход памяти, чем у минимального JS. | Отдельный изолированный сервис с посредником файлов. Проверить доступность стандартной библиотеки без небезопасной динамической загрузки, затем Pillow. Ссылка 25. |
| WebAssembly, Wasmtime | Apache 2.0 с исключением LLVM. Android менее протестирован. Для Rust/JNI нужны сборка NDK, лимит памяти, прерывание, аудит JIT и исключение неразрешённых WASI imports. | Сравнить с интерпретатором WASM на реальном arm64. Не считать поддержку CPU гарантией поддержки ОС. 12, 57. |
| PRoot, rootfs, Termux | PRoot использует трассировку, GPLv2, зависит от доступных системных вызовов. Termux app GPLv3 с оговорками. Пользовательское дерево glibc и bionic не взаимозаменяемы. rootfs содержит набор разных лицензий. | Высокая стоимость упаковки и тестов. PRoot не создаёт независимую границу доверия. Не ставить Termux зависимостью. 8, 9, 24, 53, 58. |
| BusyBox, Toybox, LLVM/Clang, Rust, Kotlin | BusyBox GPLv2, Toybox 0BSD, LLVM Apache 2 с исключениями. Проверять каждый компонент. Компилятор требует значительных объёмов RAM и sysroot. Kotlin и Rust могут применяться при сборке APK, сами по себе не предоставляют shell. | Предпочтительны встроенные операции над разрешёнными данными. Не полагаться на одинаковый набор системных CLI на разных прошивках. 61–64. |
| QEMU user, Box64, Wine | QEMU GPLv2 с компонентами под другими лицензиями, Box64 MIT, Wine LGPL. Требуются гостевые библиотеки, соответствующая ABI и поддержка трансляции. Wine сам по себе не переводит x86 в ARM. | Высокая стоимость и нагрузка. Запускать только после отдельного испытания с контрольным бинарником. ELF/PE заголовок не доказывает совместимость. 5, 10, 11, 52, 56. |
| QEMU system, Limbo | Полная эмуляция включает виртуальные устройства, RAM, образ диска и ОС. Limbo демонстрирует подход на Android. Лицензии обёртки, конкретной версии QEMU и образа проверять отдельно. | Максимальная нагрузка. В текущем облачном окружении нет /dev/kvm. Предыдущий программный Android AVD неоднократно терял system_server. Это не измерение на телефоне. 6, 7, 56. |
| AOSP, Android-x86, Cuttlefish | Cuttlefish рассчитан на Linux-хосты x86/ARM64. Лицензирование по компонентам, ядро Linux GPLv2, проприетарные компоненты и Google Play отдельно. | Отдельная исследовательская ветка. Образ, загрузка, ввод, перенос файлов и снимки потребуют собственной реализации. 4, 35, 40. |
| AVF, Microdroid | Доступность зависит от прошивки, функций устройства и полномочий. Microdroid минимален, не полноценный графический Android для произвольных APK. | Не заявлять доступ к гипервизору по версии SDK. Ссылки 2, 3. |
| VirtualDeviceManager, ComputerControl, AppFunctions | В документации ComputerControl указаны роль ассистента, поддержка OEM, права, списки разрешённых участников и пользовательское согласие для конкретного приложения. AppFunctions с Android 16, вызов ограничен авторизованными системными ассистентами. | Не заявлять эти возможности по наличию класса. Сейчас доступны только проверяемые intent-обработчики и собственные операции Studio. 0, 1, 31. |
| Виртуальный экран, Xvfb, VNC, VirtFS/9P | Xvfb требует гостевой графической среды, framebuffer — дополнительной памяти. Сокет только внутри гостя, без сетевого VNC. Общий каталог требует проверки имён, конфликтов и разграничения прав. | Сначала воспроизводимый запуск гостя. Затем обмен через ограниченные копии с SHA-256 и явным возвратом результата. Android Display и MediaProjection не дают скрытого управления другими приложениями. 6, 66, 67. |
| SAF, DocumentsProvider, SQLite | Android API без внешнего пакета. Индекс SQLite в приватной области мал по сравнению с копированием файлов. Наличие FTS5 зависит от сборки устройства. | Реализованы ленивый SAF, чтение через системный выбор документов и индекс метаданных рабочего проекта. Не обещать индекс всей галереи. Для крупных файлов исследовать proxy FD. 16–18, 32, 33, 38. |
| ARSCLib, APKEditor, Apktool, JADX, AAPT2, apksigner | Первые четыре проекта под Apache 2.0, зависимости проверяются отдельно. Android SDK распространяется по собственным условиям. Декомпиляция и сборка требуют памяти и инструментов конкретной ABI. | Сейчас есть только инспекция контейнера APK. Для разрешённого изменения нужен исходный проект или проверенная цепочка сборки. Compose, Unity, Flutter и React Native не гарантируют XML-макеты. Смена подписи не обновляет оригинал. 13, 14, 26, 36, 37, 50, 51, 55, 68. |
| Media3, FFmpeg, OpenCV, сегментация, ASR | Media3 Apache 2, использует ресурсы устройства. FFmpeg LGPL или GPL по конфигурации, возможны патентные ограничения. OpenCV 4.5+ Apache 2. Лицензии весов и бюджет RAM проверять отдельно. | Сохранён имеющийся Media3. Нет новых моделей, GPU-фильтров или подтверждения сборки видео в этой версии. 15, 28, 29. |
| OpenAI, Codex app-server, MCP | Публичный Responses API, HTTP SSE, локальная история и namespace tools совпадают по направлению с действующей схемой. Сверены адреса, PKCE, scope, проверка клиента, хранение в Keystore и обновление. Проверка не доказывает доступ конкретного аккаунта. | Оставлен существующий Java harness. Hosted Computer Use, Code Interpreter и генерация изображений не заявлены. MCP потребует отдельного разрешённого транспорта. 19–23, 34. |

## Прочитанные источники

[0] https://developer.android.com/ai/appfunctions
[1] https://developer.android.com/reference/android/companion/virtual/VirtualDeviceManager
[2] https://source.android.com/docs/core/virtualization
[3] https://source.android.com/docs/core/virtualization/microdroid
[4] https://source.android.com/docs/devices/cuttlefish
[5] https://www.qemu.org/docs/master/user/main.html
[6] https://www.qemu.org/docs/master/system/target-arm.html
[7] https://raw.githubusercontent.com/limboemu/limbo/master/README.md
[8] https://proot-me.github.io/
[9] https://raw.githubusercontent.com/termux/termux-app/master/README.md
[10] https://raw.githubusercontent.com/ptitSeb/box64/main/README.md
[11] https://raw.githubusercontent.com/wine-mirror/wine/master/README.md
[12] https://docs.wasmtime.dev/stability-platform-support.html
[13] https://raw.githubusercontent.com/REAndroid/ARSCLib/main/README.md
[14] https://raw.githubusercontent.com/REAndroid/APKEditor/master/README.md
[15] https://developer.android.com/media/media3/transformer/getting-started
[16] https://developer.android.com/training/data-storage/shared/documents-files
[17] https://developer.android.com/guide/topics/providers/create-document-provider
[18] https://developer.android.com/reference/android/provider/DocumentsProvider
[19] https://developers.openai.com/api/reference/resources/responses/methods/create
[20] https://developers.openai.com/siwc/token-sharing-open-source/sign-in
[21] https://developers.openai.com/siwc/token-sharing-open-source/models-and-inference
[22] https://developers.openai.com/siwc/token-sharing-open-source/preview-limitations
[23] https://raw.githubusercontent.com/openai/codex/main/codex-rs/app-server/README.md
[24] https://developer.android.com/about/versions/10/behavior-changes-10
[25] https://docs.python.org/3/using/android.html
[26] https://raw.githubusercontent.com/skylot/jadx/master/README.md
[28] https://ffmpeg.org/legal.html
[29] https://opencv.org/license/
[31] https://developer.android.com/reference/android/app/appfunctions/AppFunctionManager
[32] https://developer.android.com/reference/android/provider/DocumentsContract
[33] https://www.sqlite.org/fts5.html
[34] https://modelcontextprotocol.io/specification/latest
[35] https://github.com/google/android-emulator-container-scripts
[36] https://developer.android.com/tools/apksigner
[37] https://developer.android.com/tools/aapt2
[38] https://developer.android.com/reference/android/os/storage/StorageManager
[39] https://developer.android.com/reference/android/app/ActivityManager.MemoryInfo
[40] https://www.android-x86.org/
[50] https://raw.githubusercontent.com/REAndroid/ARSCLib/main/LICENSE
[51] https://raw.githubusercontent.com/REAndroid/APKEditor/master/LICENSE
[52] https://raw.githubusercontent.com/ptitSeb/box64/main/LICENSE
[53] https://raw.githubusercontent.com/proot-me/proot/master/COPYING
[55] https://raw.githubusercontent.com/iBotPeaches/Apktool/master/LICENSE.md
[56] https://raw.githubusercontent.com/qemu/qemu/master/COPYING
[57] https://raw.githubusercontent.com/bytecodealliance/wasmtime/main/LICENSE
[58] https://raw.githubusercontent.com/termux/termux-app/master/LICENSE.md
[59] https://raw.githubusercontent.com/quickjs-ng/quickjs/master/LICENSE
[61] https://developer.android.com/ndk/guides/abis
[62] https://llvm.org/docs/DeveloperPolicy.html
[63] https://www.busybox.net/license.html
[64] https://landley.net/toybox/about.html
[66] https://developer.android.com/reference/android/view/Display
[67] https://developer.android.com/reference/android/media/projection/MediaProjection
[68] https://raw.githubusercontent.com/iBotPeaches/Apktool/main/README.md
