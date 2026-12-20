# Changelog — Камеры A10 (`:camda10`, `vad.dashing.camda10`)

Версии APK: `versionName` / `versionCode` в `camda10/build.gradle.kts`.
При публикации поднять **versionCode** на 1 и править **versionName** (semver); сюда — блок с тем же номером сверху.
Имя APK: `camda10-<versionName>-<debug|release>.apk`.
Только головное устройство A10 (AutoChips). Штатный круговой обзор не останавливается.

0.1.0
1. Отдельное приложение для четырёх камер кругового обзора A10. Картинка запрашивается у сервиса AVM (`setRenderSurface`), Camera2 и остановка штатного AVM не используются.
