# Лабораторна робота: Android Privacy Codelab

Завдання: пройти codelab від Google [Android Privacy Codelab](https://developer.android.com/codelabs/android-privacy-codelab#0) і зробити застосунок PhotoLog більш «приватним», тобто щоб він не просив у користувача зайвих дозволів і не брав зайвих даних.

PhotoLog — це простий фотощоденник: можна створити запис з датою, містом і кількома фото (з галереї або з камери).

## Що було не так на початку

Коли я запустив стартову версію (`PhotoLog_start`), то побачив такі проблеми:

- одразу після запуску застосунок просить купу дозволів: камеру, геолокацію, доступ до фото;
- поки не даси всі дозволи, далі не пустить;
- просить точну геолокацію, хоча потрібне тільки місто;
- для вибору фото використовує свою галерею, тому просить доступ до всіх фото на телефоні;
- ніяк не відстежує, коли звертається до приватних даних.

У codelab наводять опитування Pew Research: 84% американців вважають, що не контролюють свої дані, а 52% відмовлялися від сервісу через питання приватності. Тож це реально впливає на те, чи будуть люди користуватися застосунком.

## Хід роботи

### 1. Підготовка

Склонував репозиторій:

```bash
git clone https://github.com/android/privacy-codelab
```

Відкрив проєкт в Android Studio і запустив `PhotoLog_start` на емуляторі. Одразу вилетів екран з проханням дати всі дозволи, тобто все запустилось правильно і можна починати.

### 2. Дозволи тільки тоді, коли вони потрібні

Ідея в тому, щоб питати дозвіл не при запуску, а тоді, коли людина сама натискає на кнопку, якій цей дозвіл потрібен. Тоді вона розуміє, навіщо це.

**Прибрав екран дозволів.** У `MainActivity.kt` застосунок раніше перевіряв, чи є всі дозволи, і якщо ні, відкривав екран дозволів. Тепер він одразу відкриває головний екран:

```kotlin
val startNavigation = Screens.Home.route
```

Також прибрав маршрут `Permissions` з навігації та видалив файли `PermissionScreen.kt`, `PermissionViewModel.kt` і `PermissionManager.kt`, бо вони більше не потрібні.

**Дозвіл на камеру.** У `AddLogScreen.kt` додав запит дозволу через `rememberLauncherForActivityResult` з контрактом `RequestPermission()`. Якщо дозвіл дали, відкривається камера, якщо ні, внизу показується повідомлення, що камера недоступна.

Коли користувач натискає на кнопку камери, перевіряється три варіанти:

```kotlin
when {
    state.hasCameraAccess -> navController.navigate(Screens.Camera.route)
    ActivityCompat.shouldShowRequestPermissionRationale(
        context.getActivity(), CAMERA
    ) -> showExplanationDialogForCameraPermission = true
    else -> requestCameraPermission.launch(CAMERA)
}
```

Тобто якщо дозвіл вже є, просто відкриваємо камеру. Якщо система каже, що варто пояснити, навіщо він потрібен (`shouldShowRequestPermissionRationale`), спочатку показуємо діалог з поясненням. В інших випадках одразу просимо дозвіл.

Ще додав допоміжну функцію `Context.getActivity()`, бо `shouldShowRequestPermissionRationale` потрібна саме Activity, а в Compose є тільки Context.

**Дозвіл на геолокацію** зробив так само: запит дозволу, діалог з поясненням і перевірка при натисканні на «Get location».

Тепер, якщо відмовитись від камери, все інше в застосунку працює нормально. А при повторному натисканні спочатку з'являється пояснення, і тільки після «Continue» системний запит.

### 3. Тільки приблизна геолокація

З Android 12 можна дати застосунку лише приблизну геолокацію (точність десь 3 км²). Для PhotoLog цього вистачає, бо треба знати тільки місто.

Тому замість двох дозволів тепер запитується лише один:

```kotlin
requestLocationPermissions.launch(ACCESS_COARSE_LOCATION)
```

Що ще змінив:
- у `AddLogViewModel.kt` прибрав обробку `ACCESS_FINE_LOCATION`;
- з `AndroidManifest.xml` видалив рядок з `ACCESS_FINE_LOCATION`.

### 4. Photo Picker замість доступу до всіх фото

В Android 13 з'явився системний Photo Picker. Через нього користувач сам вибирає потрібні фото, і застосунку не треба давати доступ до всієї галереї. На Android 11–12 він теж працює через оновлення Google Play.

Зареєстрував Photo Picker (максимум 3 фото):

```kotlin
val pickImage = rememberLauncherForActivityResult(
    PickMultipleVisualMedia(MAX_LOG_PHOTOS_LIMIT),
    viewModel::onPhotoPickerSelect
)
```

І на кнопці «Add photo» тепер відкривається він:

```kotlin
pickImage.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
```

Після цього стара самописна галерея стала не потрібна, тому я її видалив: `PhotoPicker` і нижню шторку в `AddLogScreen.kt`, методи для неї у `AddLogViewModel.kt` і файл `MediaRepository.kt`. З маніфесту прибрав дозволи `READ_MEDIA_IMAGES` і `READ_EXTERNAL_STORAGE`.

### 5. Data Access Audit API

Це API з Android 11, яке дозволяє дізнатися, коли застосунок (або якась бібліотека всередині нього) звертається до приватних даних. Корисно, щоб знайти звернення, про які ти навіть не знав.

У `MainActivity.kt` створив об'єкт `DataAccessAuditListener`, який наслідується від `AppOpsManager.OnOpNotedCallback`. У ньому три методи:
- `onNoted()` — для синхронних звернень;
- `onAsyncNoted()` — для асинхронних (у нас це камера і геолокація);
- `onSelfNoted()` — рідкісний випадок, коли застосунок передає свій UID.

Усі вони просто пишуть в лог, а для камери і геолокації ще додається емодзі 📸 і 🗺, щоб було видно одразу.

Зареєстрував цей колбек на самому початку `onCreate()`:

```kotlin
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
    val appOpsManager = getSystemService(AppOpsManager::class.java) as AppOpsManager
    appOpsManager.setOnOpNotedCallback(mainExecutor, DataAccessAuditListener)
}
```

## Що в підсумку змінилось

Дозволи в маніфесті:
- було: `READ_MEDIA_IMAGES`, `READ_EXTERNAL_STORAGE`, `CAMERA`, `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION`;
- стало: тільки `CAMERA` і `ACCESS_COARSE_LOCATION`.

Змінені файли: `MainActivity.kt`, `AddLogScreen.kt`, `AddLogViewModel.kt`, `PhotoLogApplication.kt`, `AndroidManifest.xml`.

Видалені файли: `PermissionScreen.kt`, `PermissionViewModel.kt`, `PermissionManager.kt`, `MediaRepository.kt`.

## Перевірка

Запускав на емуляторі. Перед перевіркою видаляв застосунок, щоб скинути дозволи.

1. Застосунок одразу відкривається на головному екрані, нічого не питає.
2. «Add photo» відкриває системний вибір фото, без запиту дозволів.
3. При натисканні на камеру з'являється запит дозволу. Якщо відмовити, внизу пише, що камера вимкнена. Якщо натиснути ще раз, спочатку з'являється вікно з поясненням.
4. «Get location» пропонує тільки приблизну геолокацію, без вибору «Precise». Після дозволу з'являється назва міста.
5. У Logcat за фільтром `DataAccessAuditListener` видно записи на кшталт:
   ```
   D/DataAccessAuditListener: Async Private Data (🗺) Accessed: android:coarse_location
   D/DataAccessAuditListener: Async Private Data (📸) Accessed: android:camera
   ```

## Висновки

У цій роботі я дізнався, як зробити Android-застосунок більш дбайливим до даних користувача:

- дозволи треба просити тоді, коли вони реально потрібні, і пояснювати, навіщо;
- не варто брати більше даних, ніж треба: для міста вистачає приблизної геолокації;
- для вибору фото краще використовувати системний Photo Picker, тоді дозволи взагалі не потрібні;
- Data Access Audit API допомагає побачити, де саме застосунок звертається до приватних даних.

Тепер застосунок просить тільки два дозволи замість п'яти, і ним можна користуватися навіть без них.
