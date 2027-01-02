# 세모알(SemoR) 빌드 가이드

## 버전

| 항목 | 값 | 적힌 곳 |
|---|---|---|
| Gradle | 8.11.1 (래퍼가 내려받음) | `gradle/wrapper/gradle-wrapper.properties` |
| Android Gradle Plugin | 8.9.3 | `build.gradle` |
| Kotlin / KSP | 1.9.10 / 1.9.10-1.0.13 | `build.gradle` |
| Hilt | 2.51.1 | `build.gradle`, `app/build.gradle` |
| JDK (Gradle 실행) | 17 이상 (21로 확인) | 아래 설명 |
| compileSdk / targetSdk / minSdk | 36 / 36 / 24 | `app/build.gradle` |
| Java·Kotlin 바이트코드 | 1.8 | `app/build.gradle` |
| Robolectric (스크린샷) | 4.16.1 | `app/build.gradle` |

- **JDK**: AGP 8.9는 JDK 17 이상이 필요하다. Gradle 8.11.1은 JDK 23까지 실행을 지원하고 24 이상은 지원하지 않는다(Gradle
  호환표 기준). 이 저장소는 JDK 21(Temurin 21.0.12)로 빌드를 확인했다. JDK 17, 22, 23으로는 돌려 보지 않았다.
  스크린샷(`captureScreenshots`)은 JDK 21 이상이 필요하다.
- **빌드 파일**: Groovy(`build.gradle`, `settings.gradle`, `app/build.gradle`)만 쓴다. Kotlin DSL 파일과 버전 카탈로그는 없다.

## 버전을 올릴 때 묶여 있는 것

2027-01-01에 targetSdk를 36으로 올리면서 확인한 것이다. 필요한 만큼만 올렸다.

| 올린 것 | 까닭 |
|---|---|
| compileSdk·targetSdk 34 → 36 | Google Play가 2026-08-31부터 새 앱과 업데이트에 API 36 이상을 요구한다 ([대상 API 수준 요구사항](https://developer.android.com/google/play/requirements/target-sdk)) |
| AGP 8.1.4 → 8.9.3 | API 36으로 컴파일하려면 AGP 8.9.1 이상이어야 한다 ([AGP 호환표](https://developer.android.com/build/releases/about-agp)). 8.9의 마지막 패치를 골랐다 |
| Gradle 8.6 → 8.11.1 | AGP 8.9가 요구하는 가장 낮은 버전이다 |
| Hilt 2.48 → 2.51.1 | Hilt 2.48의 Gradle 플러그인으로는 AGP 8.9.3의 `assembleRelease`가 `transformReleaseClassesWithAsm`의 `FileNotFoundException`으로 실패했다. AGP 8.3부터 나는 문제로 2.49에서 고쳐졌다(Dagger 릴리스 노트). 2.52부터는 KSP 1.9.24-1.0.20 이상이 필요해 그 앞의 마지막 버전을 골랐다 |
| `dataBinding` 끔 | AGP 8.9.3의 데이터 바인딩 라이브러리가 Kotlin 2.1로 만들어져 Kotlin 1.9.10으로는 읽지 못한다. 쓰는 레이아웃이 없어 껐다 |

- Robolectric은 API 36을 그릴 수 있는 첫 버전대(4.16)의 마지막 패치를 골랐다. Kotlin 1.9.10에서 그대로 돈다.
- Kotlin과 KSP는 올리지 않았다. 다시 `dataBinding`을 켜거나 Hilt를 2.52 이상으로 올리려면 Kotlin과 KSP를 먼저 올린다.
- `gradle/wrapper/gradle-wrapper.jar`는 다시 만들지 않았다. `gradle-wrapper.properties`의 배포판 주소만 바꿨다.
- 옛 AGP로 만든 `app/build`가 남아 있으면 실패가 가려질 수 있다. 버전을 바꾼 뒤에는 `./gradlew clean`부터 한다.

## 준비

1. JDK 17 또는 21을 설치하고 `JAVA_HOME`이 그 JDK를 가리키게 한다.
2. Android SDK를 설치하고 플랫폼 36(`platforms;android-36`)을 받는다.
   SDK 라이선스에 동의돼 있으면 빠진 플랫폼과 build-tools는 Gradle이 받는다.
3. SDK 위치를 알려 준다. 둘 중 하나면 된다.
   - 환경변수 `ANDROID_HOME`
   - 저장소 루트의 `local.properties`에 `sdk.dir=<SDK 경로>` (git에 올리지 않는다. Android Studio는 스스로 만든다)

`JAVA_HOME`을 바꿀 수 없으면 `~/.gradle/gradle.properties`에 `org.gradle.java.home=<JDK 경로>`를 적는다.
`local.properties`에 적으면 Gradle이 읽지 않는다.

## 명령줄 빌드

저장소 루트에서 실행한다.

### 리눅스·macOS

```bash
export ANDROID_HOME="$HOME/Android/Sdk"            # 리눅스의 기본 위치
# export ANDROID_HOME="$HOME/Library/Android/sdk"  # macOS의 기본 위치

./gradlew assembleDebug        # 디버그 APK
./gradlew testDebugUnitTest    # 단위 테스트
./gradlew assembleRelease      # 릴리스 APK
```

`Permission denied`가 나오면 실행 권한이 빠진 것이다. `bash ./gradlew ...`로 부르거나 `chmod +x gradlew`를 한다.

### Windows

```cmd
set ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk
gradlew.bat assembleDebug
```

### 결과물

| 명령 | 위치 |
|---|---|
| `assembleDebug` | `app/build/outputs/apk/debug/app-debug.apk` |
| `assembleRelease` (서명 설정 있음) | `app/build/outputs/apk/release/app-release.apk` |
| `assembleRelease` (서명 설정 없음) | `app/build/outputs/apk/release/app-release-unsigned.apk` |
| `testDebugUnitTest` | `app/build/reports/tests/testDebugUnitTest/index.html` |
| `captureScreenshots` | `app/build/screenshots/<화면 이름>.png` |

기기에 설치: `"$ANDROID_HOME/platform-tools/adb" install -r app/build/outputs/apk/debug/app-debug.apk`

## 화면 스크린샷

기기나 에뮬레이터 없이 JVM에서 앱의 화면을 그려 PNG로 남긴다(Robolectric).

```bash
./gradlew captureScreenshots                                          # 모두
./gradlew captureScreenshots --tests '*.AlarmScreenshots.alarmTab'    # 하나만
```

- `app/build/screenshots`에 화면마다 한 장씩 나온다. 부를 때마다 폴더를 비우고 그리므로, 하나만 그리면 그 한 장만 남는다.
- 360×800dp(1080×2400px), 한국어, 어두운 테마, Android 16(API 36)으로 그린다. 크기와 언어는 `ScreenshotTest.kt`의 `@Config`에 있다.
- 처음 한 번은 Robolectric이 Android 16 런타임(약 213MB)을 `~/.m2`에 내려받는다.
- `testDebugUnitTest`에서는 돌지 않는다.
- 기기와 다른 점: 상태 바의 시계·아이콘과 키보드는 그려지지 않는다. 글꼴은 앱에 든 Pretendard로, 이모지는
  Robolectric에 든 것으로 그려진다.

### 화면 더하기

`app/src/test/java/com/semo/alarm/screenshots/`에 `ScreenshotTest`를 상속한 클래스가 화면 묶음마다 하나씩 있다. 화면 하나가
`@Test` 함수 하나이고, 함수 이름이 파일 이름이 된다. 다른 클래스의 함수와도 이름이 겹치지 않게 짓는다.

```kotlin
@Test
fun alarmTabOne() {
    runBlocking { database.alarmDao().insertAlarm(Alarm(time = "07:00", label = "출근 준비")) }  // 견본 자료
    openTab(R.id.nav_alarm)    // 탭이 아닌 화면은 open<AddEditAlarmActivity> { putExtra(...) }
    waitForText("출근 준비")    // 자료가 화면에 나올 때까지
    capture()                  // alarmTabOne.png
}
```

- 아래쪽을 그리려면 `capture()` 앞에서 `scrollTo(R.id.…)`를 부른다.
- 고르기 창에서 줄을 누르려면 `chooseInDialog(<몇 번째>)`를 부른다.
- 다른 크기로 그리려면 함수에 `@Config(qualifiers = "w320dp-h533dp")`처럼 적는다.
- 앱은 권한을 모두 받은 상태로 열린다. 권한을 묻는 화면은 클래스에서 `permissionsGranted`를 `false`로 재정의한다
  (`PermissionScreenshots.kt`).

## Android Studio

1. File > Open에서 저장소 루트 폴더를 연다.
2. Settings > Build, Execution, Deployment > Build Tools > Gradle의 Gradle JDK를 17 또는 21로 맞춘다.
3. Gradle 동기화가 끝나면 Build > Make Project로 빌드하거나 기기를 골라 실행한다.

## release 서명

저장소 루트에 `keystore.properties`를 두면 `assembleRelease`가 그 값으로 서명한다. 파일이 없으면 서명 없이 빌드하며,
서명 없는 APK는 기기에 설치되지 않는다.

`keystore.properties`에 적는 칸:

| 칸 | 뜻 |
|---|---|
| `storeFile` | 키 저장소 파일 경로 (저장소 루트 기준 또는 절대 경로) |
| `storePassword` | 키 저장소 암호 |
| `keyAlias` | 키 별칭 |
| `keyPassword` | 키 암호 |

- 네 칸 중 하나라도 비어 있으면 debug를 포함한 모든 빌드가 `keystore.properties에 … 값이 없습니다.`로 멈춘다.
- `keystore.properties`, `*.jks`, `*.keystore`는 `.gitignore`에 있다. 저장소에 올리지 않는다.
- 키 저장소를 잃으면 같은 앱으로 업데이트를 낼 수 없으므로 저장소 밖에 따로 보관한다.
- 코드 축소(`minifyEnabled`)는 꺼져 있다.

## 글꼴과 라이선스

글꼴 파일은 `app/src/main/res/font`에 있다. `licenses/`의 원문은 `app/build.gradle`이 APK의 `assets`에 함께 넣는다. 글꼴을
바꾸거나 더하면 원문도 `licenses/`에 두고 설정 탭의 라이선스 창(`SettingsFragment.kt`)에 적는다.

## Room 스키마

DB 버전을 올리면 빌드가 `app/schemas/com.semo.alarm.data.database.AlarmDatabase/<버전>.json`을 만든다. 마이그레이션과 함께
커밋한다. 마이그레이션은 `AlarmDatabase.kt`의 `MIGRATIONS`에 더한다.

## lint

`./gradlew lintDebug`는 지금 실패한다(오류 1, 경고 162). 그래서 lint를 포함하는 `./gradlew build`와 `./gradlew check`도 실패한다.
APK가 필요하면 `assembleDebug`나 `assembleRelease`를 쓴다. 오류 목록은 [bug-reports.md](./bug-reports.md)에 있다.

## 설치한 뒤 필요한 권한

| 권한 | 버전 | 없으면 |
|---|---|---|
| 알림 | Android 13 이상 | 울려도 알림과 해제 화면이 스스로 뜨지 않는다. 앱을 열면 해제 화면이 나온다 |
| 알람 및 리마인더(정확한 알람) | Android 12·12L | 알람이 예약되지 않는다. 스누즈와 타이머 종료는 늦을 수 있다 |
| 전체 화면 알림 | Android 14 이상 | 해제 화면이 스스로 뜨지 않고 알림으로만 나온다 |

제조사 절전 기능이 강한 기기에서는 설정에서 세모알을 배터리 최적화 대상에서 뺀다.

## 기기에서 확인할 것

에뮬레이터나 기기에서 확인할 항목은 [bug-reports.md](./bug-reports.md)의 "기기에서 확인할 것"에 모아 두었다.
