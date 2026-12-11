# ECLIPSE

Премиальная Android-среда для Luau: Script Hub, редактор с подсветкой, консоль и встроенный изолированный рантайм Luau 0.700.

- **Kotlin, Jetpack Compose, Material 3, MVVM, Room, DataStore, Coroutines**, Android 8.0+.
- **Luau Runtime** (C++/JNI, `app/src/main/cpp`): песочница (`luaL_sandbox`), лимит времени (прерывания VM), лимит памяти (свой аллокатор), разрешения (os / debug / wait), остановка пользователем, лимит вывода.
- Скрипты выполняются **только локально внутри приложения**: без внедрения в Roblox или другие процессы, без сети.
- Без key system, рекламы и регистрации.

Сборка: GitHub Actions (`.github/workflows/eclipse-build.yml`) → релиз `eclipse-build-N` с `Eclipse.apk`.

Сторонние компоненты: Luau © Roblox Corporation (MIT), Lua 5.1 © Lua.org, PUC-Rio (MIT) — см. `app/src/main/cpp/luau/LICENSE.txt`.
