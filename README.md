# wspf

<div align="center">

[![Release](https://img.shields.io/github/v/release/BraniSchweiger/wspf?label=release&color=2E7D32)](https://github.com/BraniSchweiger/wspf/releases/latest) [![Downloads](https://img.shields.io/github/downloads/BraniSchweiger/wspf/total?color=1565C0&logo=android)](https://github.com/BraniSchweiger/wspf/releases) [![Stars](https://img.shields.io/github/stars/BraniSchweiger/wspf?color=F9A825&style=flat&logo=github)](https://github.com/BraniSchweiger/wspf/stargazers) [![Forks](https://img.shields.io/github/forks/BraniSchweiger/wspf?color=9E9E9E&style=flat&logo=github)](https://github.com/BraniSchweiger/wspf/forks) ![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF?logo=kotlin) ![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white)

</div>

Android-приложение, которое пробрасывает **один или несколько** портов с
`127.0.0.1` на Wi-Fi-адрес телефона, чтобы к ним можно было обратиться из
локальной сети. У каждого правила своё название и пара портов; внешний порт
предлагается автоматически (следующий свободный) или задаётся вручную.
Проброс — TCP без idle-таймаута, подходит для долгоживущих WebSocket-соединений.

![Диаграмма использования](docs/usage-diagram.png)

![Проброс активен](docs/screenshot-dark.png)

Ещё скриншоты (светлая/тёмная тема, ландшафт, шторка уведомлений,
плитка Quick Settings) — в [docs/screenshots.md](docs/screenshots.md).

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
