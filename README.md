# wspf

Android-приложение, которое пробрасывает локальный WebSocket-порт с
`127.0.0.1` на Wi-Fi-адрес телефона, чтобы к нему можно было обратиться
из локальной сети.

![Диаграмма использования](docs/usage-diagram.png)

![Проброс активен](docs/screenshot.png)

## Установка

Готовый APK скачивай со [страницы релизов](https://github.com/branischweiger/wspf/releases)
и установи на телефон (Android 8.0+).

Или собери сам — см. раздел ниже.

## Сборка

Портативный тулчейн в `tools/` (ничего в систему не ставится):

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File setup-tools.ps1   # один раз
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\build.ps1
```

Готовые APK лежат в `app/build/outputs/apk/release/`:

- `wspf-universal-release.apk` — все архитектуры в одном;
- `wspf-arm64-v8a-release.apk`, `wspf-armeabi-v7a-release.apk`,
  `wspf-x86_64-release.apk` — под конкретную архитектуру.
