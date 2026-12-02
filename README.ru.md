# Lumi

[English](README.md) · **Русский**

Браузер для Android с нижней адресной строкой, группами и приватными вкладками на Material 3 и GeckoView.

## Установка

На устройстве arm64 с Android 8.0 или новее скачайте последний DEV APK со
[страницы релизов GitHub](https://github.com/rstrlnkv/Lumi/releases). Чтобы
проверить загрузку, сравните результат `shasum -a 256 <путь-к-apk>` с SHA-256
в описании релиза. Откройте APK на устройстве и следуйте подсказкам Android.

Lumi сохраняет загрузки в системную папку «Загрузки» и становится браузером
по умолчанию только после вашего подтверждения. Аккаунт Lumi не нужен.

## Сборка из исходников

Нужны полный клон Git с веткой `origin/dev` и доступ в интернет. Номер сборки
берётся из истории Git; перед компиляцией сборка обновляет данные из `origin`.

Установите JDK 21, Node.js (в `PATH`) и Android SDK Platform 37.2. В корне
репозитория создайте `local.properties` со строкой `sdk.dir=<путь-к-android-sdk>`.
Gradle запускается через встроенную обёртку.

```bash
./gradlew test lint
./gradlew assembleDebug
```

Отладочный APK находится в `app/build/outputs/apk/debug/`.
Для установки на подключённое устройство или эмулятор запустите `./gradlew installDebug`.

## Лицензия

Mozilla Public License 2.0: [LICENSE](LICENSE). Сведения о сторонних материалах
см. в [NOTICE.md](NOTICE.md).
