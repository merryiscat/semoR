# 세모알(SemoR) 빌드 가이드

## 버전

| 항목 | 값 | 적힌 곳 |
|---|---|---|
| Gradle | 8.6 (래퍼가 내려받음) | `gradle/wrapper/gradle-wrapper.properties` |
| Android Gradle Plugin | 8.1.4 | `build.gradle` |
| Kotlin / KSP | 1.9.10 / 1.9.10-1.0.13 | `build.gradle` |
| JDK (Gradle 실행) | 17 이상 21 이하 | 아래 설명 |
| compileSdk / targetSdk / minSdk | 34 / 34 / 24 | `app/build.gradle` |
| Java·Kotlin 바이트코드 | 1.8 | `app/build.gradle` |

- **JDK**: AGP 8.1은 JDK 17 이상이 필요하고, Gradle 8.6은 JDK 21까지 지원한다. Java 22 이상은 지원하지 않는다.
  이 저장소는 JDK 21(Temurin 21.0.12)로 빌드를 확인했다. JDK 17로는 돌려 보지 않았다.
- **빌드 파일**: Groovy(`build.gradle`, `settings.gradle`, `app/build.gradle`)만 쓴다. Kotlin DSL 파일과 버전 카탈로그는 없다.

## 준비

1. JDK 17 또는 21을 설치하고 `JAVA_HOME`이 그 JDK를 가리키게 한다.
2. Android SDK를 설치하고 플랫폼 34(`platforms;android-34`)를 받는다.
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

기기에 설치: `"$ANDROID_HOME/platform-tools/adb" install -r app/build/outputs/apk/debug/app-debug.apk`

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

## Room 스키마

DB 버전을 올리면 빌드가 `app/schemas/com.semo.alarm.data.database.AlarmDatabase/<버전>.json`을 만든다. 마이그레이션과 함께
커밋한다. 마이그레이션은 `AlarmDatabase.kt`의 `MIGRATIONS`에 더한다.

## lint

`./gradlew lintDebug`는 지금 실패한다(오류 6, 경고 305). 그래서 lint를 포함하는 `./gradlew build`와 `./gradlew check`도 실패한다.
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
