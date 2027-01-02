# 세모알(semoR) - Android 알람 앱

## 프로젝트 개요
알람, 커스텀 타이머, 수면 체크, 리포트를 한 앱에 모은 Android 네이티브 애플리케이션

## 🎨 세모알 브랜드 아이덴티티

### 브랜드 컬러
- **네온 블루**: `#00D4FF` (활성화 상태, 주요 버튼)
- **딥 그레이**: `#6B7280` (비활성화 상태, 보조 요소)
- **Pure White**: `#FFFFFF` / **Deep Black**: `#000000` (텍스트)

### 디자인 철학
**"Simple yet Futuristic"** - 단순하면서도 미래지향적인 디자인

장식 그림이나 이모지를 더하지 않고 글자 크기, 정렬, 여백, 면의 밝기로 완성도를 낸다. 값은 모두 `app/src/main/res/values`의
`colors.xml`·`type.xml`·`dimens.xml`·`styles.xml`·`themes.xml`에 있다. 레이아웃에는 이름을 쓰고 sp·dp·색 값을 바로 적지 않는다.

모든 화면과 대화상자에 입혔다. 코골이 녹음 목록(`activity_all_snoring_recordings`, `item_snoring_recording`)만은 들어가는 길이
없는 화면이라 글꼴과 색만 맞췄고, 간격은 예전 값이 그대로 있다.

### 글꼴
- **Pretendard 1.3.9** (SIL OFL 1.1). `res/font/pretendard_{regular,medium,semibold,bold}.otf`. 이름이 예약돼 있어 글자를 덜어
  내거나 고친 파일은 이 이름으로 쓸 수 없다. 받은 파일을 그대로 둔다. 라이선스 원문은 `licenses/`에 있고 앱에도 함께 들어간다
- **`TextAppearance.Material3.*`를 레이아웃에 쓰지 않는다.** 글꼴이 `sans-serif`로, 자간이 넓게 적혀 있다
- **테마에 `fontFamily`를 적지 않는다.** 글자 단계의 굵기를 덮어 제목까지 보통 굵기가 된다

| `android:textAppearance` | 크기·굵기 | 쓰는 곳 |
|---|---|---|
| `TextAppearance.SemoR.Time` | 40sp 세미볼드, 숫자 폭 고정 | 알람 시각, 타이머 남은 시간 |
| `TextAppearance.SemoR.Time.Large` | 72sp 세미볼드, 숫자 폭 고정 | 울림 화면의 시각 |
| `TextAppearance.SemoR.Value` | 16sp 세미볼드, 숫자 폭 고정 | 줄 안의 숫자 값 (볼륨 70%) |
| `TextAppearance.SemoR.Value.Large` | 24sp 세미볼드, 숫자 폭 고정 | 카드의 주된 값 (수면 7시간 30분) |
| `TextAppearance.SemoR.Title` | 26sp 볼드 | 탭 화면의 제목 |
| `TextAppearance.SemoR.Heading` | 18sp 세미볼드 | 카드·툴바·대화상자 제목 |
| `TextAppearance.SemoR.Body` | 16sp | 본문, 줄 이름 |
| `TextAppearance.SemoR.Secondary` | 14sp 회색 | 보조 글, 지금 상태. 아무것도 적지 않은 `TextView`의 기본값 |
| `TextAppearance.SemoR.Caption` | 12sp 미디엄 회색 | 아래 탭, 입력 칸 이름표 |
| `TextAppearance.SemoR.Label` | 15sp 세미볼드 | 버튼, 칩 |

### 색의 역할
어두운 화면 하나만 있다(`Theme.Material3.Dark`). 기기의 밝은 모드에서도 같은 모습이다.

| 역할 | 색 |
|---|---|
| 켜짐, 고름, 화면의 주요 버튼 | `neon_blue`, 그 위의 글자는 `on_neon_blue`(검정) |
| 꺼짐 | 글자·아이콘 `deep_gray`, 바탕 `deep_gray_container` |
| 화면 바탕 / 카드 / 대화상자 | `md_theme_background` / `md_theme_surface` / `md_theme_surfaceContainerHigh` (위에 놓일수록 밝다) |
| 글자 / 보조 글자 | `text_primary` / `text_secondary` |
| 지우기 확인, 오류 / 할 일이 남음 / 허용됨 | `md_theme_error` / `orange` / `green` |

### 간격과 모서리
- 간격 `space_xs·s·m·l·xl` = 4·8·12·16·24dp. 화면 양옆 `screen_margin`, 카드 안쪽 `card_padding`은 16dp
- 이름과 값(스위치)이 놓이는 한 줄의 높이 `row_height` 56dp, 빈 상태의 아이콘 `empty_icon` 56dp
- 모서리 `corner_control` 12dp(버튼·칩), `corner_card` 16dp(카드·입력 칸·추가 버튼), `corner_dialog` 24dp

### 위젯 스타일
"기본"은 테마에 걸려 있어 `style`을 적지 않아도 된다.

| 스타일 | 쓰는 곳 |
|---|---|
| `Widget.SemoR.Card` (기본) | 묶음 하나. 테두리와 그림자가 없다 |
| `Widget.SemoR.Button` (기본) / `.Secondary` | 화면의 주요 버튼 하나(저장) / 그 옆의 다른 버튼(취소) |
| `Widget.SemoR.Button.Small` / `.Small.Secondary` | 줄 안의 작은 버튼. 주요(허용) / 보조(미리 듣기) |
| `Widget.SemoR.Button.Text` / `.Icon` | 카드 제목 옆의 글자 버튼 / 목록 줄의 편집·삭제 아이콘. 카드 오른쪽 선에 맞추려면 `icon_button_edge` |
| `Widget.SemoR.Button.Icon.Toggle` | 켜고 끄는 아이콘 버튼(타이머 시작·일시정지). `isSelected`가 켜짐이다 |
| `Widget.SemoR.Row` | 카드 안에서 누르면 창이 열리는 한 줄(설정). 끝에 `ic_chevron_right_24`를 둔다 |
| `Widget.SemoR.TabLayout` (기본) | 화면 안의 탭(리포트) |
| `Widget.SemoR.Switch` (기본) | `MaterialSwitch`. `SwitchMaterial`은 쓰지 않는다 |
| `Widget.SemoR.Slider` (기본) | 볼륨. `SeekBar`는 쓰지 않는다. 좌우 여백에 `slider_edge`를 주면 막대 끝이 카드 안쪽 선에 맞는다 |
| `Widget.SemoR.Chip.Choice` | 여럿 가운데 고르는 칩(요일). 한 줄은 `layout_weight`로 똑같이 나눈다 |
| `Widget.SemoR.TextInput` | 화면 바탕 위의 입력 칸. 카드 안에서는 면의 색이 같아 보이지 않는다 |
| `Widget.SemoR.Toolbar`·`FloatingActionButton`·`BottomNavigation`·`Divider` (기본) | 화면 틀 |
| `ThemeOverlay.SemoR.TimeWheel` | `NumberPicker`를 담은 뷰의 `android:theme`. 뒤에 `bg_wheel_selection`을 깔아 고른 줄을 보인다 |

- 대화상자는 `MaterialAlertDialogBuilder`로 만든다. 되돌릴 수 없는 일을 묻는 창은 두 번째 인자로
  `R.style.ThemeOverlay_SemoR_Dialog_Destructive`를 준다(버튼이 빨강)
- 날짜는 `MaterialDatePicker`로 고른다. 모습은 테마의 `materialCalendarTheme`에서 온다. `DatePickerDialog`는 달력을 시스템 글꼴로
  그리므로 쓰지 않는다
- 빈 상태는 회색 아이콘, 사실 한 마디, 추가 버튼이 있으면 그 버튼 하나다. 그때 떠 있는 추가 버튼은 숨긴다

## 🔍 수면 이벤트 로그 시스템

### 📂 로그 파일 위치
- **외부 저장소**: `/Android/data/com.semo.alarm/files/SemoAlarm_SleepLogs/`
- **파일 형식**: `YYYY-MM-DD_sleep_YYYY-MM-DD_HH-mm-ss.log`
- **예시**: `2025-09-10_sleep_2025-09-10_22-30-45.log`
- **보관**: 세션이 끝날 때 최신 7개만 남긴다

### 📝 로그 내용
- **수면 추적 과정**: 추적 시작·종료 시각, 수면 지속시간
- **시스템 상태**: 세션이 끝날 때의 메모리 사용량, 오류 정보
- **상세 타임스탬프**: 밀리초 단위 시간 기록

### 🔍 디버깅 가이드
1. **앱에서 수면 체크 시작** → `SESSION_START` 로그 생성
2. **수면 중** → 오류가 나면 `ERROR` 로그 생성 (코골이 감지가 꺼져 있어 감지 이벤트는 쌓이지 않는다)
3. **기상** → `SYSTEM_STATUS`, `SESSION_END` 로그 생성
4. **문제 진단**: `ERROR` 태그로 기록 저장 오류 확인

## 📊 현재 개발 상황 (2027-01-01 코드 기준)

빌드와 단위 테스트는 통과한다. **기기에서는 아직 확인하지 않았다** — 확인할 목록은
[bug-reports.md](./bug-reports.md#-기기에서-확인할-것)에 있다.

| 기능 | 상태 | 남은 것 |
|---|---|---|
| 🔔 알람 | 동작 구현됨 | "2회·3회 반복", 알람음 선택 |
| ⏱️ 커스텀 타이머 | 동작 구현됨 | 카테고리 삭제, 편집 중 실행 상태 |
| 🌙 수면 체크 | 취침·기상 기록, 오늘 수면, 평균 | 차트, 지난 기록 목록, 수면 품질 점수, 7일 평균 |
| 📊 리포트 | 오늘의 수면 시간과 제안만 실제 기록으로 표시 | 알람 기록 저장, 타이머 사용 기록, 주간·4주간·종합 탭 |
| ⚙️ 설정 | 권한 창 바로가기, 정보 창 | 저장되는 설정 값이 없음 |
| 🏗️ 데이터·빌드 | Room 버전 12, Groovy 빌드, release 서명 설정, targetSdk 36 | 첫 마이그레이션, lint 오류 1개 |

### 🎯 남은 개발 과제
1. **알람 기록 저장**: `alarm_history`에 넣는 코드가 없어 일반 리포트가 늘 비어 있다
2. **남은 결함**: 높음·중간 항목은 [bug-reports.md](./bug-reports.md)에서 확인
3. **수면 차트 시각화**: 7일/30일 패턴. MPAndroidChart 의존성은 들어 있고 쓰는 코드는 없다
4. **주간·4주간·종합 리포트**: 탭만 있다. 타이머 사용 기록부터 쌓아야 한다
5. **출시 준비**: 기기 확인(Android 15·16의 화면 가장자리와 뒤로 가기 포함), lint 오류, 쓰지 않는 권한 정리

## 🏗️ 기술 스택

### Android Native
- **Language**: Kotlin 1.9.10
- **Architecture**: MVVM + Hilt
- **Database**: Room 버전 12, 테이블 7개
- **UI**: Material3 + ViewBinding
- **Background**: AlarmManager + Foreground Service
- **빌드**: Gradle 8.11.1, AGP 8.9.3, compileSdk·targetSdk 36, Groovy 빌드 파일 — [BUILD_INSTRUCTIONS.md](./BUILD_INSTRUCTIONS.md)
- **화면 가장자리**: Android 15 이상에서는 화면이 시스템 바 뒤까지 그려진다. 새 Activity는 `setContentView` 뒤에
  `fitContentInsideSystemBars()`(`ui/activities/SystemBarInsets.kt`)를 부른다. Android 14 이하에서는 이 함수가 아무것도 하지
  않는다. 뒤로 가기는 `onBackPressed()`를 재정의하지 않고 `OnBackPressedCallback`으로 다룬다

### 핵심 컴포넌트
```
app/src/main/java/com/semo/alarm/
├── ui/                    # Activities & Fragments, Adapters, ViewModels
├── data/                  # Room Database, Entities, DAO, Repositories
├── services/              # AlarmRingService, TimerForegroundService, SleepTrackingService
├── receivers/             # AlarmNotificationReceiver, TimerAlarmReceiver, BootReceiver
├── character/             # 메리 캐릭터 애니메이션
├── utils/                 # NotificationAlarmManager, TimerEndStore, PermissionManager 등
└── di/                    # Hilt 모듈
```

### 데이터베이스
- **엔티티 7개**: `Alarm`, `AlarmHistory`, `TimerTemplate`, `TimerRound`, `TimerCategory`, `SleepRecord`, `ReportData`
- **마이그레이션**: 아직 하나도 없다. 버전을 올릴 때는 `AlarmDatabase.kt`의 `MIGRATIONS`에 반드시 더하고, `app/schemas`에
  생기는 `<버전>.json`을 함께 커밋한다. 빠뜨리면 데이터를 지우지 않고 `IllegalStateException`을 낸다
- 버전 1~11에서 올라올 때만 기존 데이터를 지우고 새로 만든다
- `report_data`에는 예전 버전이 저장한 고정값이 남아 있을 수 있다. 읽거나 화면에 쓰지 않는다

### 알람이 울리는 길
1. `NotificationAlarmManager`가 `setExactAndAllowWhileIdle`로 다음 시각을 예약하고, 그 시각을 SharedPreferences(`alarm_triggers`)에
   적는다. 걸지 못하면 기록을 시도 전 값으로 되돌린다(`armWithRecord`). 스누즈는 적지 않는다
2. `AlarmNotificationReceiver`가 `AlarmRingService`를 먼저 시작한다. 이어서 DB를 읽기 전에 울린 예약의 기록을 지우고
   (`consumeFiredTrigger`), 요일 반복의 다음 시각을 예약한다. 기준은 예약에 실린 울릴 시각과 지금 가운데 늦은 쪽이다. 울린
   시각보다 뒤인 예약이 이미 기록에 있으면 새로 구하지 않고 그 시각을 다시 건다(`nextRepeatTriggerMillis`). 서비스가 제
   WakeLock을 잡을 때까지는 시작하는 쪽이 잡은 10초짜리 WakeLock이 CPU를 붙잡는다
3. `AlarmRingService`(포그라운드 서비스)가 DB에서 켜진 알람인지 보고 소리·진동·알림·해제·스누즈를 맡는다.
   DB를 읽지 못하면 놓치지 않도록 기본값으로 울리고, 서비스 시작이 거부되면 "울리지 못했습니다" 알림을 남긴다
4. 타이머 종료도 `TimerAlarmReceiver`나 `TimerForegroundService`를 거쳐 같은 서비스로 울린다
5. `BootReceiver`가 재부팅, 시각·시간대 변경, 앱 업데이트, 정확한 알람 권한 허용 뒤 알람과 타이머를 되살린다.
   앱을 열 때도 알람을 되살린다. 되살리기는 `scheduleAlarm`이 아니라 `restoreAlarm`으로 한다. 받지 않은 채 지난 지 10분 안인
   예약은 다음 시각으로 넘기지 않고 같은 시각으로 다시 걸어 늦게라도 울린다.
   Direct Boot는 지원하지 않아 재부팅 뒤 첫 잠금 해제 전에는 되살리지 않는다

알람을 DB에서 읽거나 쓰고 예약·취소하는 코드는 `NotificationAlarmManager.withScheduleLock` 안에서 한다. 다시 들어갈 수 없는
잠금이므로 안에서 또 부르지 않는다.

알림 권한, 전체 화면 알림 권한, 정확한 알람 권한에 그대로 기댄다. 시스템 제약을 우회하지 않는다.

## 📱 주요 기능

### 1. 기본 알람
- 시간 설정 (커스텀 TimePicker)
- 요일별 반복 (세모알 브랜드 색상 Chip), 한 번만 울리기
- 알람별 볼륨과 진동 (볼륨 0%는 진동만)
- 스누즈, 전체 화면 해제 화면, 알림의 해제·스누즈 버튼

### 2. 커스텀 타이머
- **사용자 카테고리**: "홈트레이닝🏠", "베이킹🧁", "독서📚"처럼 이름을 정해 추가. 카테고리 없는 독립 타이머도 있다
- **실시간 카운트다운**: 목록과 알림에서 매초 갱신
- **백그라운드 실행**: `TimerForegroundService`가 카운트다운을, 정확한 알람이 종료 시각을 맡는다. 알람을 걸지 못하면
  카운트다운이 종료까지 맡는다(화면이 꺼져 있으면 늦을 수 있다)
- **복구**: 프로세스가 죽거나 재부팅해도 끝나는 시각 기록(`TimerEndStore`)으로 이어 돌리거나 정리한다. DB의 실행 상태는 기록보다
  늦게 쓰이므로 둘이 다르면 기록을 믿고, DB에서 지워진 타이머의 기록만 버린다
- **타이머 줄**: 시작·일시정지, 리셋(시작한 타이머만), 편집, 삭제 버튼. 줄을 누르면 시작·일시정지, 길게 누르면 편집이다.
  타이머 탭과 카테고리 안의 목록이 `ui/adapters/TimerItemBinding.kt`를 함께 쓴다

### 3. 수면 체크
- 취침/기상 시간 기록 (앱 버튼과 알림의 기상 버튼)
- 기상일 기준 오늘 수면, 평균 수면 시간
- 코골이 감지는 꺼져 있다. 코드는 남아 있다
- 차트와 7일/30일 통계는 없다

### 4. 설정 & 리포트
- 설정: 권한 창 바로가기, 앱 정보·개발자·라이선스 창
- 리포트: 오늘의 수면 시간과 제안. 기록이 없는 항목은 이름만 "기록 없음" 카드 하나에 모은다

## ✅ 확인 방법

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew assembleDebug testDebugUnitTest
./gradlew captureScreenshots    # 주요 화면을 app/build/screenshots/*.png로 그린다
```

- 단위 테스트는 다음 알람 시각, 울린 뒤 다음 반복으로 걸 시각, 예약 걸기가 실패했을 때 남는 기록, 예약 되살리기,
  타이머 종료·복구(시계 변경, 재부팅, DB와 기록이 다른 경우 포함), 타이머 시작 요청, 리포트 계산을 다룬다.
  화면과 서비스 테스트는 없다
- 화면을 고치면 `captureScreenshots`로 그려 PNG를 열어 본다. 화면을 더하는 법은
  [BUILD_INSTRUCTIONS.md](./BUILD_INSTRUCTIONS.md#화면-스크린샷)에 있다
- `./gradlew build`는 lint 오류로 실패한다
- 결함을 고치거나 찾으면 `bug-reports.md`를 함께 고친다
