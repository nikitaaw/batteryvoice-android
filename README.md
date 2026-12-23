# BatteryVoice

Android-приложение `com.example.batteryvoice`, которое голосом сообщает о состоянии аккумулятора.

**APK:** [`dist/batteryvoice.apk`](dist/batteryvoice.apk) · версия 1.0 · minSdk 26 · targetSdk 34

<img src="dist/icon.png" width="120" alt="иконка BatteryVoice">

## Что говорит

| Событие | Фраза |
|---|---|
| Разряд до **20%** | «Заряди меня, пожалуйста» |
| Разряд до **10%** | «Заряд 10%» |
| Подключение зарядки | «Заряжаюсь» |
| Зарядка до **35%** | «Заряд 35%» |
| Зарядка до **95%** | «Я почти зарядился» |

Пороги срабатывают один раз при пересечении: повторно на 19% или 94% приложение не говорит.
После подъёма выше порога (или падения ниже порога при зарядке) порог снова взводится.
Во время зарядки предупреждения о разряде не звучат.

## Как работает

- `BatteryMonitorService` — foreground-служба (`specialUse`): слушает `ACTION_BATTERY_CHANGED`,
  `ACTION_POWER_CONNECTED` и `ACTION_POWER_DISCONNECTED` через динамический `BroadcastReceiver`.
  Manifest-receiver для `ACTION_BATTERY_CHANGED` не используется, потому что Android не доставляет
  липкие broadcast'ы батареи в manifest-компоненты.
- `BootReceiver` запускает службу после перезагрузки / обновления приложения, если озвучивание включено.
- `BatteryThresholdManager` — чистая логика порогов без зависимостей от Android; состояние сохраняется
  в `SharedPreferences`, чтобы перезапуск процесса не вызывал повторные фразы.
- `SpeechEngine` — общий `TextToSpeech` с русской локалью (`ru-RU`), очередью фраз и запасным
  системным языком, если русский голос не установлен.
- `MainActivity` — экран с текущим зарядом, переключателем озвучивания, последней фразой,
  правилами и кнопками проверки всех пяти фраз.

## Установка

1. Скопировать `dist/batteryvoice.apk` на телефон (например, в `Download`).
2. Открыть файл в проводнике и разрешить установку из этого источника.
3. При первом запуске разрешить уведомления (Android 13+), чтобы видеть постоянное уведомление службы.
4. На экране приложения проверить кнопками «Проверить голос», что русский синтезатор речи звучит.

## Сборка

Gradle и `aapt2` не используются: сборка вручную через `javac` → `d8` → собственные
`tools/axml.py` и `tools/arsc.py` → `apksigner`.

```sh
sh build.sh          # -> build/batteryvoice.apk, dist/batteryvoice.apk
sh test.sh           # проверки логики порогов
```

Нужно: JDK 17 и Android SDK в `/root/android-sdk` (platform 35, build-tools 34).

## Структура

| Путь | Назначение |
|---|---|
| `src/com/example/batteryvoice/model/SpeechAction.java` | действия и русские фразы |
| `src/com/example/batteryvoice/model/BatteryThresholdManager.java` | конечный автомат порогов 10/20/35/95% |
| `src/com/example/batteryvoice/BatteryMonitorService.java` | foreground-служба, приём событий батареи, уведомление |
| `src/com/example/batteryvoice/BootReceiver.java` | автозапуск после перезагрузки |
| `src/com/example/batteryvoice/speech/SpeechEngine.java` | TextToSpeech с очередью |
| `src/com/example/batteryvoice/MainActivity.java` | экран управления и проверки голоса |
| `tests/BatteryThresholdManagerTest.java` | запускаемые проверки логики |
| `tests/BatteryThresholdManagerTest.kt` | исходный JUnit-тест из задания |
| `tools/` | сборка манифеста, ресурсов и иконки |

## Ограничения

- Для фраз используется системный русский TTS-движок (Google Синтез речи / RHVoice / другой
  установленный). Если русского голоса нет, приложение покажет это на экране и попробует системный.
- Иконка legacy PNG; adaptive-icon не делалась.
- APK подписан отладочным ключом (`build/debug.keystore`, пароль `android`).
- На Android 14+ служба объявлена как `specialUse`; для установки вручную это допустимо,
  для Google Play потребовалось бы обоснование типа службы.
