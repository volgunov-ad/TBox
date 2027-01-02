# Changelog — Проба камер A10 (`:a10camprobe`, `vad.dashing.a10camprobe`)

Версии APK: `versionName` / `versionCode` в `a10camprobe/build.gradle.kts`.
При публикации поднять **versionCode** на 1 и править **versionName** (semver); сюда — блок с тем же номером сверху.
Имя APK: `a10camprobe-<versionName>-<debug|release>.apk`.
Только головное устройство A10. Одна кнопка снимает отчёт и кадры в `Download`.

0.1.0
1. Пользователь открывает приложение, нажимает «Снять отчёт» и забирает файл из `Download`. Проба смотрит узлы `/dev/video*`, при необходимости закрывает штатный AVM, сохраняет кадры и снова открывает AVM.
