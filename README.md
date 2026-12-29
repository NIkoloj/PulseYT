# PulseYT — Ultra-Fast Content-First YouTube Client for Android TV

Лёгкий, минималистичный YouTube-клиент для Android TV (API 26+) в content-first эстетике **PulseTV v1.5 / Apple TV+** — **строго без Shorts**, без комментариев и визуального мусора.

## Возможности
- **Content-first интерфейс (как PulseTV v1.5):**
  - Единый аппаратный `StagePlayer` (`SurfaceView`) позади полок: выбранное видео автоматически воспроизводится на фоне без звука (до 720p) и бесшовно разворачивается по `OK` со звуком и полным качеством (до **4K60 AV1/VP9**).
  - Однополочная навигация `ShelfStack` с памятью фокуса и плавным скольжением карточек.
- **Только «Главная» (с предложкой) и «Поиск» — 0% Shorts:**
  - Полная фильтрация `reelShelfRenderer`, `shortsLockupViewModel`, `/shorts/` и коротких клипов во всех выдачах.
  - Вход в свой аккаунт Google / YouTube в Настройках подгружает вашу персональную «Главную с предложкой» (`FEwhat_to_watch`), а также запоминает позицию просмотра для «Продолжить просмотр».
- **Плеер без лишнего:**
  - Мгновенная перемотка `−10с / +10с` стрелками `Влево / Вправо`, выбор качества до 4K60, скорость (`0.75x–2x`), полка похожих видео по кнопке `Вниз`.
- **Обновления «по воздуху» (OTA)** через GitHub Releases (`NIkoloj/PulseYT`).

## Сборка

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat :app:testDebugUnitTest :app:assembleRelease
```
