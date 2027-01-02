# 세모알 (SemoR)

알람, 타이머, 수면 체크, 리포트를 한 앱에 모은 Android 알람 앱입니다. 현재 버전은 `beta 1.0`입니다.

디버그 APK 경로: `app/build/outputs/apk/debug/app-debug.apk` (빌드하면 생깁니다)

## 🎯 기능

### 🔔 알람
- 추가·편집·삭제, 켜기·끄기
- 한 번만 울리기, 요일별 반복
- 알람별 볼륨·진동 (볼륨 0%는 진동만)
- 스누즈 (5분)
- 메리 캐릭터가 나오는 전체 화면 해제 화면, 알림의 해제·스누즈 버튼
- 재부팅, 시간대·시각 변경, 앱 업데이트 뒤 다시 예약

### ⏱️ 타이머
- 사용자 카테고리와 카테고리 없는 독립 타이머
- 여러 타이머 동시 실행, 일시정지·재개·리셋
- 앱을 닫아도 실행, 끝나는 시각에 정확한 알람으로 종료
- 타이머별 소리·볼륨·진동

### 🌙 수면 체크
- 취침·기상 기록 (앱과 알림에서)
- 오늘 수면 시간, 평균 수면 시간

### 📊 리포트
- 오늘의 수면 시간과 수면 제안
- 알람 기록, 주간·4주간·종합 리포트는 아직 데이터가 없습니다

### ⚙️ 설정
- 권한 설정 창, 앱 정보

## 🚧 남은 일

- 알람이 울린 기록 저장 (지금은 일반 리포트가 비어 있음)
- "2회 반복"·"3회 반복", 알람음 선택
- 7일·30일 수면 차트, 주간·4주간 리포트
- 실제 기기에서의 동작 확인

전체 목록은 [bug-reports.md](./bug-reports.md)에 있습니다.

## 🏗️ 기술 스택

- **Language**: Kotlin 1.9.10
- **Architecture**: MVVM + Repository Pattern
- **Database**: Room 2.6.1 (SQLite)
- **DI**: Hilt 2.51.1
- **UI**: Material 3, ViewBinding, 글꼴 [Pretendard](https://github.com/orioncactus/pretendard) (SIL OFL 1.1, [원문](./licenses/Pretendard-OFL.txt))
- **Background**: AlarmManager(정확한 알람) + BroadcastReceiver + Foreground Service
- **지원 버전**: Android 7.0(API 24) 이상, targetSdk 36

## 📁 프로젝트 구조

```
app/src/main/java/com/semo/alarm/
├── ui/
│   ├── activities/        # 메인, 알람·타이머·카테고리 편집, 타이머 목록, 해제 화면
│   ├── fragments/         # 알람, 타이머, 수면, 리포트, 설정 탭
│   ├── adapters/
│   └── viewmodels/
├── data/
│   ├── entities/          # Room 테이블 7개와 집계용 클래스
│   ├── dao/
│   ├── database/          # AlarmDatabase (버전 12)
│   └── repositories/      # 알람, 타이머, 수면, 리포트
├── services/              # AlarmRingService(울림), TimerForegroundService, SleepTrackingService
├── receivers/             # AlarmNotificationReceiver, TimerAlarmReceiver, BootReceiver
├── character/             # 메리 캐릭터 애니메이션
├── utils/                 # NotificationAlarmManager(예약), TimerEndStore, PermissionManager 등
└── di/                    # Hilt 모듈

app/src/test/              # 단위 테스트 (다음 알람 시각과 반복, 예약 되살리기, 타이머 시작·종료·복구, 리포트 계산)
app/schemas/               # Room 스키마
licenses/                  # 앱에 함께 넣는 라이선스 원문
```

## 🚀 빌드 방법

JDK 17 또는 21과 Android SDK 36이 필요합니다.

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew assembleDebug        # 디버그 APK
./gradlew testDebugUnitTest    # 단위 테스트
```

Android Studio에서는 저장소 폴더를 열고 Gradle 동기화 뒤 실행합니다. Windows, macOS, release 서명은
[BUILD_INSTRUCTIONS.md](./BUILD_INSTRUCTIONS.md)에 있습니다.

## 📋 권한

| 권한 | 쓰는 곳 |
|---|---|
| `USE_EXACT_ALARM`, `SCHEDULE_EXACT_ALARM` | 정확한 시각에 알람과 타이머 종료 |
| `POST_NOTIFICATIONS` | 알람·타이머·수면 알림 |
| `USE_FULL_SCREEN_INTENT` | 잠금 화면 위 해제 화면 |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` | 울림, 타이머, 수면 추적 서비스 |
| `RECEIVE_BOOT_COMPLETED` | 재부팅 뒤 알람·타이머 복원 |
| `WAKE_LOCK`, `VIBRATE` | 울리는 동안 화면·CPU 유지, 진동 |

알림(Android 13 이상), 정확한 알람(12 이상), 전체 화면 알림(14 이상) 권한은 창 하나에서 상태를 보고 허용합니다. 창은 첫 실행에
없는 권한이 있으면 한 번 뜨고, 그 뒤에는 메인 화면의 배너나 설정 탭에서 엽니다.

매니페스트에는 지금 쓰지 않는 권한(`RECORD_AUDIO`, 저장소·미디어 읽기, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`)도 남아 있습니다.
코골이 감지는 꺼져 있어 마이크 권한을 요청하지 않습니다.

## 🐛 알려진 제한

- 알림 권한이나 전체 화면 알림 권한이 없으면 해제 화면이 스스로 뜨지 않습니다. 울리는 동안 앱을 열면 해제 화면이 나옵니다.
- Android 12·12L에서 "알람 및 리마인더"(정확한 알람) 권한을 끄면 알람이 예약되지 않고, 스누즈와 타이머 종료는 늦을 수 있습니다.
- 잠금을 설정한 기기가 재부팅하면 첫 잠금 해제 전까지 알람이 다시 예약되지 않습니다. 그 사이 시각의 알람은 지난 지 10분 안에 잠금을 풀면 늦게 울리고, 그보다 오래됐으면 울리지 않습니다.
- 스누즈를 기다리는 중에 재부팅하거나 앱을 강제 종료하면 그 스누즈는 울리지 않습니다. 2025년 버전에서 업데이트할 때도 같습니다.
- DB 버전 1~11을 쓰던 옛 버전에서 업데이트하면 알람, 타이머, 수면 기록이 모두 지워집니다. 버전 12부터는 남습니다.
- 저장된 알람을 읽지 못하면 기본 알람음과 최대 볼륨으로 울립니다. 울려야 할 알람을 놓치지 않으려는 선택입니다.
- "한 번만" 알람이 울리는 순간이나 직후에 고쳐 저장하면, 그 울림을 해제할 때 방금 저장한 알람까지 꺼질 수 있습니다.
- 시스템이 울림 시작을 막으면 "울리지 못했습니다" 알림만 남고, 이 알림에는 알람 이름이 없습니다.
- 알람 id가 수만 번대로 커지면 스누즈 예약이나 알림이 다른 알람·타이머의 것과 겹칠 수 있습니다.
- 시스템이 포그라운드 서비스 전환을 거부했을 때의 동작은 기기에서 확인하지 않았습니다.
- Android 15 이상에서 화면이 시스템 바 뒤까지 그려질 때의 모습과 Android 16의 뒤로 가기 동작은 기기에서 확인하지 않았습니다.
- 제조사 절전 기능이 강한 기기에서는 알람이나 타이머가 막힐 수 있습니다. 배터리 최적화에서 세모알을 빼야 합니다.
