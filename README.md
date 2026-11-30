# Лабораторна робота: Android Privacy Codelab (PhotoLog)

**Тема:** Підвищення приватності Android-застосунку: найкращі практики роботи з дозволами, геолокацією, медіафайлами та аудитом доступу до даних.

**Джерело завдання:** [Android Privacy Codelab](https://developer.android.com/codelabs/android-privacy-codelab#0)

**Мета роботи:** на прикладі застосунку PhotoLog (фотощоденник) навчитися:

- запитувати runtime-дозволи в контексті (in-context) і пояснювати користувачу, навіщо вони потрібні;
- зменшувати доступ застосунку до геолокації (лише приблизна локація);
- використовувати системний Android Photo Picker замість дозволів на доступ до сховища;
- відстежувати доступ до приватних даних за допомогою Data Access Audit API.

---

## Зміст

1. [Вихідний стан застосунку](#1-вихідний-стан-застосунку)
2. [Налаштування середовища](#2-налаштування-середовища)
3. [Запит дозволів у контексті](#3-запит-дозволів-у-контексті)
4. [Зменшення доступу до геолокації](#4-зменшення-доступу-до-геолокації)
5. [Мінімізація дозволів на сховище: Photo Picker](#5-мінімізація-дозволів-на-сховище-photo-picker)
6. [Data Access Audit API](#6-data-access-audit-api)
7. [Перелік змінених файлів](#7-перелік-змінених-файлів)
8. [Перевірка результату](#8-перевірка-результату)
9. [Висновки](#9-висновки)

---

## 1. Вихідний стан застосунку

Стартовий застосунок `PhotoLog_start` складався з таких екранів:

| Екран | Призначення |
|---|---|
| Permission Screen | Вимагає надати **всі** дозволи ще до входу в застосунок |
| Home Screen | Список збережених фотозаписів |
| Add Log Screen | Створення запису: дата, місто, фото з галереї або камери |
| Camera Screen | Зйомка фото камерою |

Проблеми приватності у вихідній версії:

1. Одразу після запуску користувач отримує кілька системних запитів дозволів поспіль (камера, точна і приблизна геолокація, доступ до фото).
2. Без надання **всіх** дозволів застосунком неможливо користуватися.
3. Застосунок запитує **точну** геолокацію (`ACCESS_FINE_LOCATION`), хоча йому потрібне лише місто.
4. Для вибору фото використовується власний пікер, якому потрібен доступ до **всієї** медіатеки (`READ_EXTERNAL_STORAGE` / `READ_MEDIA_IMAGES`).
5. Немає жодного механізму відстеження того, де і коли застосунок звертається до приватних даних.

### Чому це важливо

За дослідженням Pew Research Center, 84% американців вважають, що мало або зовсім не контролюють дані, які про них збирають компанії, а 52% відмовлялися від продукту чи сервісу через побоювання щодо приватності. Тобто прозорість і мінімізація збору даних прямо впливають на довіру користувачів і на аудиторію застосунку.

---

## 2. Налаштування середовища

1. Встановлено останню стабільну версію Android Studio.
2. Клоновано репозиторій з кодом codelab:
   ```bash
   git clone https://github.com/android/privacy-codelab
   ```
3. В Android Studio відкрито модуль `PhotoLog_start`.
4. Застосунок запущено на емуляторі / пристрої з Android 12 (API 31) або новішим. Перед входом на головний екран з'являється екран запиту дозволів, отже середовище налаштоване правильно.

> Еталонне рішення розробників міститься в теці `PhotoLog_End`. Усі зміни в цій роботі внесено в `PhotoLog_start`.

---

## 3. Запит дозволів у контексті

**Принцип:** дозвіл слід запитувати тоді, коли користувач уперше взаємодіє з функцією, якій він потрібен. Тоді запит не стає несподіванкою, а користувач розуміє, навіщо він.

### 3.1. Видалення примусового екрана дозволів

Файл `MainActivity.kt`. Раніше стартовий екран залежав від того, чи надано всі дозволи:

```kotlin
val startNavigation =
    if (permissionManager.hasAllPermissions) {
        Screens.Home.route
    } else {
        Screens.Permissions.route
    }
```

Тепер застосунок одразу відкриває головний екран:

```kotlin
val startNavigation = Screens.Home.route
```

Також:

- з `NavHost` видалено маршрут `composable(Screens.Permissions.route) { PermissionScreen(navController) }`;
- з класу `Screens` видалено `object Permissions : Screens("permissions")`;
- видалено файли `PermissionScreen.kt` та `PermissionViewModel.kt`;
- видалено `PermissionManager.kt` (він перевіряв набір «усіх» дозволів, включно з дозволами на сховище), а також його ініціалізацію в `PhotoLogApplication.kt` і виклик `checkPermissions()` в `MainActivity.onResume()`.

### 3.2. Дозвіл на камеру

Файл `AddLogScreen.kt`.

**Крок 1.** Реєстрація `ActivityResult` для запиту дозволу через контракт `RequestPermission()`. Якщо дозвіл надано, стан передається у ViewModel і відкривається екран камери (якщо не перевищено ліміт фото). Якщо відхилено, показується Snackbar з поясненням:

```kotlin
val requestCameraPermission =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        if (isGranted) {
            viewModel.onPermissionChange(CAMERA, isGranted)
            canAddPhoto {
                navController.navigate(Screens.Camera.route)
            }
        } else {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Camera currently disabled due to denied permission.")
            }
        }
    }
```

**Крок 3.** Діалог-пояснення (rationale), навіщо застосунку камера:

```kotlin
var showExplanationDialogForCameraPermission by remember { mutableStateOf(false) }
if (showExplanationDialogForCameraPermission) {
    CameraExplanationDialog(
        onConfirm = {
            requestCameraPermission.launch(CAMERA)
            showExplanationDialogForCameraPermission = false
        },
        onDismiss = { showExplanationDialogForCameraPermission = false },
    )
}
```

**Кроки 2 і 4.** Перевірка дозволу при натисканні кнопки камери. Якщо система рекомендує показати пояснення (`shouldShowRequestPermissionRationale()`), спочатку показується діалог; інакше одразу системний запит:

```kotlin
canAddPhoto {
    when {
        state.hasCameraAccess -> navController.navigate(Screens.Camera.route)
        ActivityCompat.shouldShowRequestPermissionRationale(
            context.getActivity(), CAMERA
        ) -> showExplanationDialogForCameraPermission = true
        else -> requestCameraPermission.launch(CAMERA)
    }
}
```

Для отримання `Activity` з Compose-контексту додано функцію-розширення:

```kotlin
fun Context.getActivity(): Activity {
    var currentContext = this
    while (currentContext is ContextWrapper) {
        if (currentContext is Activity) {
            return currentContext
        }
        currentContext = currentContext.baseContext
    }
    throw IllegalStateException("Permissions should be called in the context of an Activity")
}
```

**Поведінка після змін:** якщо користувач відмовив у доступі до камери, решта функцій (галерея, геолокація) працює. Під час наступного натискання на камеру спершу з'являється пояснення, і системний запит показується лише після натискання «Continue». Якщо натиснути «Dismiss», застосунок більше не турбує користувача, а можливість запитати дозвіл пізніше зберігається.

### 3.3. Дозвіл на геолокацію

**Крок 5.** Реєстрація `ActivityResult` для запиту геолокації. **Крок 6.** Діалог-пояснення `LocationExplanationDialog`. **Крок 7.** Перевірка, пояснення та запит дозволу при натисканні «Get location» (аналогічно до камери). Остаточний код (з урахуванням розділу 4, лише приблизна локація):

```kotlin
val requestLocationPermissions =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        if (isGranted) {
            viewModel.onPermissionChange(ACCESS_COARSE_LOCATION, isGranted)
            viewModel.fetchLocation()
        } else {
            coroutineScope.launch {
                snackbarHostState.showSnackbar("Location currently disabled due to denied permission.")
            }
        }
    }

var showExplanationDialogForLocationPermission by remember { mutableStateOf(false) }
if (showExplanationDialogForLocationPermission) {
    LocationExplanationDialog(
        onConfirm = {
            requestLocationPermissions.launch(ACCESS_COARSE_LOCATION)
            showExplanationDialogForLocationPermission = false
        },
        onDismiss = { showExplanationDialogForLocationPermission = false },
    )
}
```

```kotlin
LocationPicker(state.place) {
    when {
        state.hasLocationAccess -> viewModel.fetchLocation()
        ActivityCompat.shouldShowRequestPermissionRationale(
            context.getActivity(), ACCESS_COARSE_LOCATION
        ) -> showExplanationDialogForLocationPermission = true
        else -> requestLocationPermissions.launch(ACCESS_COARSE_LOCATION)
    }
}
```

### Підсумок розділу

| Зміна | Користь |
|---|---|
| Запит дозволів у контексті, а не при запуску | Менше плутанини і менше відмов від застосунку |
| Екрани-пояснення | Прозорість для користувача |
| `shouldShowRequestPermissionRationale()` | Вищий відсоток згоди і менший ризик остаточної відмови в дозволі |

---

## 4. Зменшення доступу до геолокації

Починаючи з Android 12 користувач може надати застосунку лише **приблизну** геолокацію (точність у межах приблизно 3 км²). Для PhotoLog цього достатньо, бо потрібне лише місто, де зроблено фото.

**Крок 8.** Launcher використовує контракт `RequestPermission()` (один дозвіл) замість `RequestMultiplePermissions()`, і в результаті обробляється лише `ACCESS_COARSE_LOCATION` (код наведено в п. 3.3).

**Кроки 9 і 10.** Обидва виклики `launch()` (у діалозі-поясненні та в пункті «Location») змінено з

```kotlin
requestLocationPermissions.launch(arrayOf(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION))
```

на

```kotlin
requestLocationPermissions.launch(ACCESS_COARSE_LOCATION)
```

**`AddLogViewModel.kt`.** З методу `onPermissionChange()` видалено обробку точної геолокації:

```kotlin
Manifest.permission.ACCESS_FINE_LOCATION -> {
    uiState = uiState.copy(hasLocationAccess = isGranted)
}
```

**`AndroidManifest.xml`.** Видалено рядок:

```xml
<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />
```

---

## 5. Мінімізація дозволів на сховище: Photo Picker

Android 13 має системний **Photo Picker**, через який користувач обирає конкретні фото, не надаючи застосунку доступу до всієї медіатеки. Через Google Play System Updates його перенесено також на Android 11 і 12. На старіших пристроях контракт `PickMultipleVisualMedia` автоматично використовує `ACTION_OPEN_DOCUMENT`.

**Крок 11.** Реєстрація `ActivityResult` для Photo Picker (`MAX_LOG_PHOTOS_LIMIT` = 3):

```kotlin
val pickImage = rememberLauncherForActivityResult(
    PickMultipleVisualMedia(MAX_LOG_PHOTOS_LIMIT),
    viewModel::onPhotoPickerSelect
)
```

**Крок 12.** Кнопка «Add photo» тепер запускає системний пікер замість власного:

```kotlin
canAddPhoto {
    pickImage.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
}
```

**Видалення застарілого коду власного пікера** (він більше не потрібен):

- `AddLogScreen.kt`: прибрано `ModalBottomSheetLayout`, стан `internalPhotoPickerState`, composable-функцію `PhotoPicker(...)` та пов'язані імпорти;
- `AddLogViewModel.kt`: прибрано поле `localPickerPhotos` з `UiState`, методи `loadLocalPickerPictures()` і `onLocalPhotoPickerSelect()`, а також `MediaRepository`;
- видалено файл `MediaRepository.kt`, який читав усю медіатеку через `MediaStore`;
- `AndroidManifest.xml`: видалено дозволи на сховище:
  ```xml
  <uses-permission android:name="android.permission.READ_MEDIA_IMAGES" />
  <uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE" />
  ```

Підсумок: доступ до фото тепер не потребує жодних дозволів, а користувач сам вирішує, які саме знімки передати застосунку.

---

## 6. Data Access Audit API

Data Access Audit API (з Android 11) дає змогу виконувати певну дію (наприклад, писати в лог) щоразу, коли код застосунку **або** сторонньої бібліотеки/SDK звертається до приватних даних. Це допомагає знайти «забуті» звернення до даних, за які застосунок однаково відповідає.

`AppOpsManager.OnOpNotedCallback` має три методи:

| Метод | Коли викликається |
|---|---|
| `onNoted()` | Синхронні API (двосторонній виклик), дані повертаються одразу |
| `onAsyncNoted()` | Асинхронні API з callback'ом (камера, геолокація) |
| `onSelfNoted()` | Рідкісний випадок: застосунок передає власний UID у `noteOp()` |

У PhotoLog доступ до камери та геолокації асинхронний, тому очікуємо виклики `onAsyncNoted()`.

**Крок 1.** Створено об'єкт-слухач у `MainActivity.kt`. Для геолокації в лог пишеться емодзі карти, для камери емодзі фотоапарата:

```kotlin
@RequiresApi(Build.VERSION_CODES.R)
object DataAccessAuditListener : AppOpsManager.OnOpNotedCallback() {
    override fun onNoted(op: SyncNotedAppOp) {
        Log.d("DataAccessAuditListener", "Sync Private Data Accessed: ${op.op}")
    }

    override fun onSelfNoted(op: SyncNotedAppOp) {
        Log.d("DataAccessAuditListener", "Self Private Data accessed: ${op.op}")
    }

    override fun onAsyncNoted(asyncNotedAppOp: AsyncNotedAppOp) {
        val emoji = when (asyncNotedAppOp.op) {
            OPSTR_COARSE_LOCATION -> "🗺"
            OPSTR_CAMERA -> "📸"
            else -> "?"
        }

        Log.d("DataAccessAuditListener", "Async Private Data ($emoji) Accessed: ${asyncNotedAppOp.op}")
    }
}
```

**Крок 2.** Колбек зареєстровано якомога раніше, на початку `onCreate()`, бо система відстежує доступ лише після реєстрації:

```kotlin
if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
    val appOpsManager = getSystemService(AppOpsManager::class.java) as AppOpsManager
    appOpsManager.setOnOpNotedCallback(mainExecutor, DataAccessAuditListener)
}
```

Результат можна побачити в Logcat за фільтром `DataAccessAuditListener` після отримання геолокації або відкриття камери.

---

## 7. Перелік змінених файлів

Усі шляхи відносно `PhotoLog_start/src/main/`.

| Файл | Зміни |
|---|---|
| `java/.../MainActivity.kt` | Старт з Home Screen; видалено маршрут і об'єкт `Permissions`; додано `DataAccessAuditListener` та його реєстрацію |
| `java/.../AddLogScreen.kt` | Запит дозволів камери та геолокації в контексті; діалоги-пояснення; лише `ACCESS_COARSE_LOCATION`; системний Photo Picker; видалено власний пікер; додано `Context.getActivity()` |
| `java/.../AddLogViewModel.kt` | Видалено обробку `ACCESS_FINE_LOCATION`, `MediaRepository` і логіку власного пікера |
| `java/.../PhotoLogApplication.kt` | Видалено ініціалізацію `PermissionManager` |
| `java/.../PermissionScreen.kt` | **Видалено** |
| `java/.../PermissionViewModel.kt` | **Видалено** |
| `java/.../PermissionManager.kt` | **Видалено** |
| `java/.../MediaRepository.kt` | **Видалено** |
| `AndroidManifest.xml` | Видалено `READ_MEDIA_IMAGES`, `READ_EXTERNAL_STORAGE`, `ACCESS_FINE_LOCATION` |

Дозволи в маніфесті **до** і **після**:

| До | Після |
|---|---|
| `READ_MEDIA_IMAGES` | — |
| `READ_EXTERNAL_STORAGE` | — |
| `CAMERA` | `CAMERA` |
| `ACCESS_COARSE_LOCATION` | `ACCESS_COARSE_LOCATION` |
| `ACCESS_FINE_LOCATION` | — |

---

## 8. Перевірка результату

Порядок перевірки на пристрої / емуляторі (Android 12+). Перед перевіркою застосунок слід видалити й установити заново, щоб скинути надані раніше дозволи.

1. **Запуск.** Застосунок одразу відкриває головний екран, без запитів дозволів.
2. **Add Log → «Add photo».** Відкривається системний Photo Picker, дозволів не запитується. Можна обрати до 3 фото.
3. **Add Log → іконка камери.** З'являється системний запит дозволу на камеру.
   - «Allow»: відкривається екран камери.
   - «Don't allow»: Snackbar «Camera currently disabled due to denied permission.», інші функції працюють.
   - Повторне натискання після відмови: спочатку діалог-пояснення «Camera access», системний запит лише після «Continue».
4. **Add Log → «Get location».** Системний запит пропонує лише **приблизну** геолокацію (без вибору «Precise»). Після надання дозволу в полі з'являється назва міста.
5. **Logcat** (фільтр `DataAccessAuditListener`). Після отримання геолокації та відкриття камери з'являються записи на зразок:
   ```
   D/DataAccessAuditListener: Async Private Data (🗺) Accessed: android:coarse_location
   D/DataAccessAuditListener: Async Private Data (📸) Accessed: android:camera
   ```

---

## 9. Висновки

У ході лабораторної роботи застосунок PhotoLog перероблено відповідно до рекомендацій Android щодо приватності:

1. **Дозволи запитуються в контексті**, а не всі одразу при запуску. Користувач може працювати з застосунком без надання дозволів, а для камери та геолокації додано пояснення, які показуються з урахуванням `shouldShowRequestPermissionRationale()`.
2. **Доступ до геолокації зменшено** до приблизної (`ACCESS_COARSE_LOCATION`), бо застосунку потрібне лише місто.
3. **Доступ до сховища більше не потрібен**: системний Photo Picker дозволяє обирати окремі фото без дозволів, а власний пікер і `MediaRepository` видалено.
4. **Додано аудит доступу до даних** через `AppOpsManager.OnOpNotedCallback`, що дає змогу відстежувати звернення до камери та геолокації, зокрема зі сторонніх бібліотек.

У результаті застосунок збирає мінімум даних, прозоро пояснює користувачу свої потреби і менше ризикує втратити його довіру. Саме ці фактори, за даними досліджень, впливають на те, чи користуватимуться люди застосунком.
