# DropLoad

Свой установщик APK для Android, который ставит приложения **от имени shell (uid 2000) через Shizuku** —
тем же путём, что `adb install`. Без root, без ПК, без системных диалогов «неизвестное приложение»
и без 24-часового ожидания «advanced flow».

<p align="center">
  <b>APK / APKS / XAPK / ZIP → один тап → установлено</b>
</p>

[![Build](https://github.com/ehekufa/DropLoad/actions/workflows/build.yml/badge.svg)](https://github.com/ehekufa/DropLoad/actions/workflows/build.yml)

## Скачать готовый APK

Каждый пуш собирается на GitHub Actions, готовый файл выкладывается в релиз:

**→ [app-debug.apk](https://github.com/ehekufa/DropLoad/releases/download/ci-latest/app-debug.apk)** (11 МБ, debug-подпись)

Ставится на телефон как обычное приложение. Это debug-сборка: обновлять её можно только такой же
debug-сборкой (или переустановкой), для публикации в магазине сделайте свой keystore и `assembleRelease`.

---

## Зачем

С 30 сентября 2026 Google включил проверку разработчиков (developer verification): на сертифицированных
устройствах в Бразилии, Индонезии, Сингапуре и Таиланде приложения из участвующих магазинов должны быть
зарегистрированы верифицированным разработчиком. Глобальное расширение — январь 2027.
Незарегистрированное приложение обычным путём (через интерфейс Android) либо не ставится, либо требует
«advanced flow»: включить параметры разработчика, подтвердить, что вас не подталкивают, перезагрузиться,
подождать **24 часа**, подтвердить личность биометрией и выбрать срок (7 дней / бессрочно).

Google при этом прямо оставил исключение: **установки через ADB не проходят проверку и не ждут 24 часа**
(«there are no changes to how ADB works»). Shizuku — это локальный ADB: он поднимает shell-процесс через
«Отладку по Wi-Fi», и приложение может выполнять вызовы от имени uid 2000. Именно этим пользуются
альтернативные установщики (InstallerX, InstallWithOptions, Any APK и т.п.).

**DropLoad делает то же самое, но с человеческим интерфейсом и предпросмотром пакета.**

> Важно: это не «взлом» и не обход защиты от вредоносного ПО. Play Protect и антивирус всё равно могут
> ругаться на конкретный файл. Инструмент рассчитан на установку приложений на **своё** устройство.

---

## Что умеет

| Возможность | Детали |
|---|---|
| `.apk` | обычная установка / обновление поверх (`INSTALL_REPLACE_EXISTING`) |
| `.apks` (bundletool) | ставит базовый APK + только совместимые сплиты (ABI / плотность / язык) |
| `.xapk` | то же самое, сплиты берутся из архива |
| `.zip` с APK | как `.apks` |
| `.apkm` | **не** поддерживается: файлы APKMirror зашифрованы |
| Открытие «Снаружи» | регистрируется как обработчик `application/vnd.android.package-archive`, `application/zip`, `application/octet-stream`; ловит `VIEW`, `SEND`, `SEND_MULTIPLE` |
| Предпросмотр | иконка, название, пакет, версия, min/targetSdk, размер, список APK внутри, разрешения |
| Журнал | пошаговый лог прямо в приложении (что распаковано, что записано, код результата) |
| Fallback | кнопка «Через систему» — обычный `PackageInstaller` (там проверка Google может сработать) |

---

## Как это работает внутри

```
┌──────────────────────────── DropLoad (обычный app, без root) ────────────────────────────┐
│                                                                                          │
│  BundlePreparer            ApkEntry[]                ShellInstaller                      │
│  ───────────────           ─────────                ──────────────                       │
│  content:// или файл  →    base.apk + сплиты    →    IPackageInstaller (binder)           │
│  распаковка xapk/apks      (фильтр SplitRules)       ↑ ShizukuBinderWrapper              │
│  парсинг манифеста                                   │                                  │
└──────────────────────────────────────────────────────┼──────────────────────────────────┘
                                                       │ binder
                                          ┌────────────▼────────────┐
                                          │  Shizuku server (shell) │  uid 2000
                                          └────────────┬────────────┘
                                                       │
                                     ┌─────────────────▼──────────────────┐
                                     │ PackageInstallerService (system)   │
                                     │ createSession → openWrite → commit │
                                     └────────────────────────────────────┘
```

Ключевые моменты:

1. **Binder-обёртка.** `ShizukuBinderWrapper` превращает любой binder-вызов в вызов от имени
   shell-процесса Shizuku. Обёрнутыми оказываются и `IPackageManager` (`"package"` сервис), и
   `IPackageInstaller`, и сама сессия `IPackageInstallerSession` — иначе запись в сессию снова шла бы
   от нашего uid и система отказала бы.
2. **Скрытые API.** `IPackageInstaller*` нет в публичном SDK, поэтому в проекте есть модуль
   `:hidden-api-stub` (`compileOnly`, в APK не попадает) — только типы. На устройстве используются
   настоящие классы прошивки; доступ к ним открывает `hiddenapibypass` (`LSPass`) в `DropLoadApp`.
3. **Публичный `PackageInstaller`.** Сам объект `PackageInstaller` и `Session` конструируются через
   рефлексию поверх скрытых интерфейсов, а дальше используется обычный публичный API:
   `createSession(params)` → `session.openWrite(name, 0, size)` → `session.fsync()` → `session.commit(IntentSender)`.
4. **Результат установки** приходит broadcast'ом на наш `PendingIntent` (`InstallResultReceiver`),
   поэтому UI показывает статус (`STATUS_SUCCESS`, `STATUS_FAILURE_CONFLICT` и т.д.), а не молчит.
5. **Никаких временных файлов в /data/local/tmp** и никакого `pm install` через `Runtime.exec` —
   APK-байты стримятся в сессию установщика напрямую.

---

## Требования

* Android 8.0+ (API 26+), target/compile SDK 36.
* Установленный **Shizuku** и его запущенный сервис.

  **Что именно качать:** из [релизов Shizuku](https://github.com/RikkaApps/Shizuku/releases) нужен файл
  `shizuku-vX.Y.Z....-release.apk` (сейчас `shizuku-v13.6.0.r1086.2650830c-release.apk`, ~2.4 МБ).
  Не `Source code (zip/tar.gz)` — это исходники, и не `-debug.apk`. Проще всего — из Google Play.

  Запуск — через «Параметры разработчика → Отладка по Wi-Fi → Сопряжение», ПК не нужен.
  Параметры разработчика нужны только самому Shizuku, DropLoad — нет.
* Выданное DropLoad разрешение в Shizuku (приложение попросит само).

Root не нужен. Если Shizuku недоступен — остаётся кнопка системного установщика (там проверка Google
может вмешаться, это ожидаемо).

---

## Сборка

```bash
# нужен JDK 17+ и Android SDK Platform 37 (android-37.0 / 37.1 / 37.2 — AGP выберет сам)
./gradlew :app:assembleDebug
# результат: app/build/outputs/apk/debug/app-debug.apk
```

Или откройте папку проекта в Android Studio и нажмите Run. Либо ничего не собирайте локально:
CI сделает это за вас (см. ниже).

Стек: Kotlin, Jetpack Compose (Material 3), AGP 9.2, Gradle 9.5, Compose BOM 2026.05,
`dev.rikka.shizuku:api/provider:13.1.5`, `org.lsposed.hiddenapibypass:6.2`.

> `minifyEnabled` в release специально выключен: код активно работает через рефлексию и скрытые классы.
> Включать R8 можно, но сначала проверьте `proguard-rules.pro` и протестируйте установку.

---

## CI (GitHub Actions)

`.github/workflows/build.yml`:

* JDK 21 + Android SDK (платформа API 37 ставится через `sdkmanager`, если её нет в образе);
* `./gradlew :app:assembleDebug --stacktrace`;
* APK уходит в артефакты запуска (30 дней) **и** в релиз-«катящийся» тег `ci-latest`;
* при падении ошибки компилятора и хвост лога Gradle публикуются как аннотация к check-run —
  их видно в UI и через API, не открывая полный лог.

Триггеры: любой push, pull request, ручной запуск (`workflow_dispatch`).

---

## Как пользоваться

1. Запустите Shizuku (Отладка по Wi-Fi → «Запустить» → «Сопряжение»).
2. Откройте DropLoad → в карточке Shizuku нажмите «Разрешить».
3. Выберите файл кнопкой или откройте APK из браузера/Telegram через **«Открыть с помощью → DropLoad»**.
4. Проверьте карточку пакета (что именно ставится) → **«Установить через Shizuku»**.

Установка проходит без системных окон: ни «Неизвестное приложение», ни проверки разработчика,
ни таймера.

---

## Диагностика

| Симптом | Причина / что делать |
|---|---|
| «Shizuku не запущен» | сервис Shizuku остановлен после перезагрузки — запустите его заново |
| «Shizuku отклонил вызов: …» | разрешение выдано другому приложению или отозвано — перевыдайте в Shizuku |
| `SecurityException: … does not have permission … INSTALL_PACKAGES` | вызов ушёл не через обёртку (не пересобран `ShellApi`) либо Shizuku без shell-прав (запущен через root-режим с другим uid) |
| `STATUS_FAILURE_CONFLICT` | подпись APK не совпадает с установленной версией — сначала удалите приложение |
| `STATUS_FAILURE_INCOMPATIBLE` | APK требует другого ABI/версии Android |
| «Не найдено APK в архиве» | это `.apkm` (зашифрован) или архив без `*.apk` |
| «Выбрано несколько разных APK» | выберите один файл либо `.xapk`/`.apks` |

Лог внизу экрана показывает, на каком шаге всё остановилось — с ним проще понять, дело в Shizuku,
в файле или в системе.

---

## Структура проекта

```
app/src/main/java/dev/ehekufa/dropload/
├── DropLoadApp.kt                 # hidden API bypass
├── shizuku/ShizukuGateway.kt      # состояние Shizuku + разрешение (StateFlow)
├── install/
│   ├── ShellApi.kt                # binder-обёртки, конструкторы PackageInstaller/Session, флаги
│   ├── ShellInstaller.kt          # установка от имени shell
│   ├── SystemInstaller.kt         # fallback: системный PackageInstaller
│   ├── SessionWriter.kt           # стриминг APK в сессию + прогресс
│   ├── InstallResult.kt           # PendingIntent/receiver, разбор кодов результата
│   └── Errors.kt                  # человекочитаемые ошибки
├── packageinfo/
│   ├── BundlePreparer.kt          # content:// → файл, распаковка, метаданные
│   ├── SplitRules.kt              # какие сплиты совместимы с устройством
│   └── Models.kt                  # ApkEntry / PreparedPackage
└── ui/                            # Compose-экран + контроллер состояния
hidden-api-stub/                   # compileOnly-заглушки скрытых AIDL-интерфейсов
```

---

## Ограничения и честные оговорки

* **Проверка Google обходится только для установок через shell/ADB.** Если Google когда-нибудь
  распространит верификацию и на ADB-установки (сейчас в FAQ прямо сказано, что изменений нет),
  этот способ перестанет работать — код придётся пересматривать.
* **`INSTALL_REPLACE_EXISTING` не отключает проверку подписи.** Обновление поверх приложения с другой
  подписью система отклонит (это защита Android, а не Google-верификация).
* **Один пакет за сессию.** Несколько разных APK сразу не поддерживаются (кроме base + сплиты).
* **Фильтрация сплитов эвристическая** (по именам файлов: `config.arm64_v8a`, `base-xxhdpi`, `base-ru`).
  Экзотические схемы именования могут потребовать правки `SplitRules`.
* **`.apkm` (APKMirror) зашифрован** — не поддерживается.
* **Интерфейс не является установщиком по умолчанию** (это требует системных привилегий). Он появляется
  в списке «Открыть с помощью» и в меню «Поделиться».
* **Фильтры `application/zip` и `application/octet-stream`** нужны, чтобы ловить `.xapk`/`.apks`
  (браузеры часто отдают их как zip/octet-stream). Из-за этого DropLoad появляется в «Открыть с помощью»
  и для обычных zip-файлов — уберите соответствующие `<intent-filter>` в `AndroidManifest.xml`, если мешает.
* **Shizuku должен быть запущен** после каждой перезагрузки телефона (это ограничение самого Shizuku).

---

## Лицензия

Код можно использовать как угодно в своих проектах. Shizuku API — MIT (Rikka), Compose — Apache 2.0.
