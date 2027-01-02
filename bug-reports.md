# 🐛 세모알(semoR) 버그 리포트

2027-01-02 코드 기준. 코드 읽기, 빌드, 단위 테스트로 확인했고 기기에서는 돌려 보지 않았다.
기기에서만 알 수 있는 것은 [기기에서 확인할 것](#-기기에서-확인할-것)에 따로 적었다.

경로는 따로 적지 않으면 `app/src/main/java/com/semo/alarm/` 기준이다.

## 🔴 우선순위: 높음

### 5. 알람 기록이 쌓이지 않아 일반 리포트가 늘 비어 있다
**상태**: 미해결
**발견일**: 2027-01-01
**심각도**: 높음

#### 문제 설명
- `alarm_history` 테이블에 행을 넣는 코드가 없다. `insertAlarmHistory`는 정의만 있고 부르는 곳이 없다.
- 리포트 탭의 첫 화면인 "일반 리포트"는 이 테이블만 보여 주므로 언제나 빈 화면이다.
- "주간 리포트 > 오늘"의 알람 해제 시간도 같은 까닭으로 언제나 기록이 없는 것으로 나온다.

#### 고칠 방향
- `AlarmRingService`가 울리기 시작할 때와 해제·스누즈할 때 기록을 넣는다.

#### 관련 파일
- `data/repositories/ReportRepository.kt:54`, `data/dao/AlarmHistoryDao.kt:23`
- `services/AlarmRingService.kt:365` (해제), `:389` (스누즈)
- `ui/fragments/DailyReportFragment.kt:131`

---

## 🟡 우선순위: 중간

### 알람

#### 6. "2회 반복"·"3회 반복"이 횟수대로 동작하지 않는다
- 두 값은 한 번만 예약되고, 해제해도 꺼지지 않는다(자동으로 꺼지는 것은 `once`뿐이다). 켜진 채 남아 있다가 앱을 열거나
  재부팅하면 다시 예약되므로, 정한 횟수와 상관없이 울린다.
- 요일을 함께 골라도 요일은 저장되지 않는다. 목록에는 "한 번만"으로 보인다.
- 위치: `ui/activities/AddEditAlarmActivity.kt:425-433`, `services/AlarmRingService.kt:376`,
  `utils/NotificationAlarmManager.kt:255-263`, `ui/adapters/AlarmAdapter.kt:80-81`

#### 7. 알람음을 골라도 기본 알람음으로 울린다
- 선택 창이 소리 주소가 아니라 화면 글자("벨소리 1", "자연 소리" 등)를 저장한다. 울릴 때는 주소가 아닌 값을 걸러 기본
  알람음으로 울리므로 무음은 아니지만, 고른 것이 반영되지 않는다. "음악 파일에서 선택"도 파일을 고르지 않는다.
- 같은 값으로 "미리 듣기"를 누르면 재생에 실패했다는 메시지가 나온다.
- 타이머의 "음악 파일 선택"은 아직 없는 기능이라는 안내만 나온다. 타이머의 나머지 소리는 주소로 저장된다.
- 위치: `ui/activities/AddEditAlarmActivity.kt:398-409`, `:437`, `ui/activities/AddEditTimerActivity.kt:253-256`

#### 8. 정확한 알람 권한이 없으면 알람 예약을 건너뛰고, 스누즈와 타이머 종료는 늦을 수 있다
- 알람: 예약하지 않고 로그만 남긴다. 화면에는 저장됐다고 나오고 목록에는 켜진 알람으로 남는다. 권한을 다시 켜면 그때 예약된다.
- 스누즈와 타이머 종료: 부정확한 예약(`setAndAllowWhileIdle`)으로 걸려 정한 시각보다 늦을 수 있다.
- Android 12·12L에서 "알람 및 리마인더"를 끈 경우에 해당한다. Android 13 이상은 `USE_EXACT_ALARM`을 선언해 두어 해당하지
  않는 것으로 본다.
- 위치: `utils/NotificationAlarmManager.kt:269-274` (알람), `:350-363` (스누즈), `receivers/TimerAlarmReceiver.kt:53-76` (타이머 종료)

#### 10. 울림에 시간 제한이 없다
- 해제하거나 스누즈할 때까지 소리·진동과 WakeLock이 계속된다. 사람이 곁에 없으면 배터리를 계속 쓴다.
- 위치: `services/AlarmRingService.kt:702-719`

#### 32. 재부팅한 뒤 첫 잠금 해제 전에는 알람이 울리지 않는다
- Direct Boot를 지원하지 않는다. `BootReceiver`는 첫 잠금 해제 뒤에 오는 `BOOT_COMPLETED`만 받으므로, 잠금을 설정한 기기가
  재부팅하면 사용자가 잠금을 풀 때까지 알람이 다시 예약되지 않는다. 그 사이 시각의 알람은 제때 울리지
  않는다. 지난 지 10분 안에 잠금을 풀면 늦게라도 울리고, 그보다 오래됐으면 놓치고 다음 번 시각으로 예약된다.
- 밤사이 시스템 업데이트로 재부팅되면 아침 알람을 놓칠 수 있다.
- `AlarmNotificationReceiver`에 `directBootAware`가 켜져 있지만, 재부팅으로 예약이 사라진 뒤라 도움이 되지 않는다.
- 고치려면 `LOCKED_BOOT_COMPLETED`를 받고, 잠금 해제 전에도 읽을 수 있는 저장소에 예약 정보를 두어야 한다.
- 위치: `app/src/main/AndroidManifest.xml:117-128`, `receivers/BootReceiver.kt:43-68`

#### 36. 스누즈를 기다리는 중에 재부팅하면 그 스누즈가 울리지 않는다
- 스누즈 예약은 AlarmManager에만 있고 DB나 다른 저장소에 남기지 않는다. 재부팅하면 사라지는데, `BootReceiver`와 앱을 열 때의
  재예약은 켜진 알람의 본 예약만 다시 건다. "한 번만" 알람은 다음에 오는 같은 시각, 요일 반복은 다음 반복 때 울린다.
- 앱을 강제 종료하거나 Android 12·12L에서 정확한 알람 권한을 껐다 켜도 같다. 시스템이 예약을 지우고, 본 예약만 돌아온다.
- 시각 변경: 스누즈 예약은 남지만 다시 맞추지 않는다. 정해진 시계 시각(`RTC_WAKEUP`)에 걸려 있어, 시계를 앞으로 옮기면 그만큼
  일찍(지났으면 바로), 뒤로 옮기면 그만큼 늦게 울린다. 시간대만 바꾸면 영향이 없다.
- 앱 업데이트: 재예약은 본 예약만 다루지만, 지금 형식으로 건 스누즈 예약은 그대로 남아 울린다. 시스템이 업데이트 때 예약을
  지우지 않는다(Android 12·14의 `AlarmManagerService` 소스로 확인, 기기에서는 확인하지 않음). 2025년 버전에서 올라올 때는 울리지
  않는다(41번).
- 고치려면 스누즈가 울릴 시각을 저장하고 재예약할 때 함께 되살려야 한다.
- 위치: `utils/NotificationAlarmManager.kt:341-377`, `receivers/BootReceiver.kt:57-68`, `ui/viewmodels/AlarmViewModel.kt:40-48`

### 타이머

#### 11. 카테고리를 지워도 안의 타이머가 지워지지 않는다
- 확인 창은 "카테고리 내 모든 타이머도 함께 삭제됩니다"라고 하지만, 실제로는 독립 타이머로 바뀌어 메인 목록에 나타난다.
- 위치: `ui/fragments/CustomTimerFragment.kt:212`, `data/entities/TimerTemplate.kt:18` (`SET_NULL`)

#### 12. 타이머 편집을 저장하면 실행 상태가 어긋난다
- 화면을 열 때 받은 값을 통째로 덮어쓴다. 편집하는 사이 타이머가 끝났으면 DB가 다시 "실행 중"이 된다. 그 타이머를 한 번
  누르거나 앱을 다시 시작하면 멈춘 상태로 정리된다.
- 실행 중인 타이머의 시간·이름을 바꿔도 돌고 있는 카운트다운과 알림에는 반영되지 않는다.
- 일시정지한 타이머의 시간을 바꿔도 예전 남은 시간으로 이어진다. 리셋해야 새 시간이 된다.
- 위치: `ui/activities/AddEditTimerActivity.kt:462-484`, `data/dao/TimerTemplateDao.kt:52-53`

#### 13. 타이머 화면의 LiveData 관찰자가 계속 쌓인다
- `observeForever`를 걸고 떼지 않는다. 화면에 돌아오거나 타이머를 시작·리셋할 때마다 늘어난다.
- DB의 남은 시간은 매초 갱신되지 않으므로, 다른 타이머를 시작하거나 멈추면 실행 중인 타이머 표시가 시작 시점 값으로
  돌아갔다가 다음 초에 맞춰진다.
- 위치: `ui/viewmodels/CustomTimerViewModel.kt:64`, `:82`, `:169`, `:284`, `:424-439`

### 수면

#### 14. "최근 7일 평균"이 전체 기간 평균이다
- 평균 쿼리에 날짜 조건이 없다. 그 아래의 "기록 N개"는 7일 전부터 센 기록 건수라 평균을 낸 기록 수와 다르다.
- 위치: `data/dao/SleepRecordDao.kt:25-32`, `ui/fragments/SleepFragment.kt:132-145`,
  `app/src/main/res/layout/fragment_sleep.xml:180`

#### 15. 프로세스가 죽거나 재부팅하면 수면 추적 알림이 돌아오지 않는다
- 서비스가 다시 떠도 아무 일도 하지 않아 경과 시간 알림과 "기상" 버튼이 사라진다.
- 기록은 남아 있어 앱에서 "기상"을 누르면 끝낼 수 있다. 기록 길이에 상한이 없어 며칠 뒤에 눌러도 그대로 저장되고 평균에
  들어간다.
- 위치: `services/SleepTrackingService.kt:117-140`

#### 16. 예전에 쌓인 코골이 녹음을 앱에서 지울 수 없다
- 코골이 감지가 켜져 있던 버전이 저장한 파일이 `/Android/data/com.semo.alarm/files/Music/snoring_records/`에 남는다.
  자동 정리는 새 녹음을 시작할 때만 돌고, 녹음 목록 화면으로 가는 길도 막혀 있다.
- 위치: `utils/SnoringAudioRecorder.kt:64`, `:195`, `ui/fragments/SleepFragment.kt:263`

### 리포트·설정

#### 17. 주간·4주간·종합 리포트는 화면만 있다
- 세 탭 모두 "준비 중"만 나온다. 타이머 사용 기록은 저장하는 곳이 없고, 사용 횟수를 올리는 `incrementUsageCount`도
  부르는 곳이 없다.
- 위치: `ui/fragments/ReportTodayFragment.kt:110-111`, `data/repositories/TimerRepository.kt:94`

#### 18. 값을 저장하는 설정이 없다
- 설정 화면에는 권한 창 바로가기와 정보 창 세 개(앱 정보, 개발자, 라이선스)만 있다.
- 위치: `ui/fragments/SettingsFragment.kt:66-86`

### 출시 준비

#### 20. `lintDebug`가 실패해 `./gradlew build`도 실패한다
오류 1개, 경고 162개다(2027-01-02, 모든 화면에 공통 스타일을 입힌 뒤에 셌다).

| 종류 | 위치 |
|---|---|
| MissingPermission | `utils/SnoringDetector.kt:372` |

#### 21. 저장소에 두지 말아야 할 파일이 추적되고 있다
- `.claude/settings.local.json`: 개인 PC 경로와 넓은 명령 허용이 들어 있다. 비밀 값은 없다.
- `tempimage-generator-mcp`: `.gitmodules` 없는 서브모듈 기록이라, 받으면 빈 폴더만 생긴다.
- `app/src/main/res/drawable/characters/`: 27개, 약 17MB. 빌드가 읽지 않는 하위 폴더라 APK에 들어가지 않는다.

---

## 🟢 우선순위: 낮음

### 4. 캐릭터 이미지 관리 구조 확장성 문제
**상태**: 미해결
**발견일**: 2025-09-09
**심각도**: 낮음 (장기 과제)

#### 문제 설명
- 앱이 쓰는 캐릭터 이미지 12개가 `drawable` 폴더에 바로 들어 있고, 프레임 배열에 리소스 이름이 하나하나 적혀 있다.
- 캐릭터가 28개로 늘면 `drawable` 폴더에 이미지가 300개 넘게 쌓일 수 있다.
- 대기 프레임은 같은 그림 하나를 네 번 쓰고, 독촉·특별 동작은 임시 아이콘을 쓴다.

#### 장기 개선 방안
1. **assets 폴더 활용** (권장)
   ```
   assets/characters/
   ├── merry/idle/, attention/, spinning/
   ├── luna/idle/, attention/
   └── ruby/...
   ```

2. **CharacterConfig 동적 로딩**
   - 직접 적은 `ATTENTION_FRAMES` 같은 배열 → 동적 리소스 매핑
   - 캐릭터별 리소스 매니저 구현

#### 관련 파일
- `character/CharacterConfig.kt:76-150`
- `app/src/main/res/drawable/` (전체 구조)

#### 우선순위
- 현재는 메리 캐릭터만 있어 급하지 않음
- 다중 캐릭터 개발 시작 전 리팩토링 필요

### 그 밖의 낮은 항목 (발견일 2027-01-01, 모두 미해결)

| # | 문제 | 위치 |
|---|---|---|
| 22 | 타이머 표시가 1초 앞서고, 마지막 1초는 멈춘 것처럼 전체 시간이 보인다. 그 1초에 일시정지하면 남은 시간이 0으로 저장돼 처음부터 다시 돈다 | `services/TimerForegroundService.kt:765`, `:817`, `ui/adapters/TimerItemBinding.kt:22-23` |
| 23 | 카테고리 저장은 DB 결과를 기다리지 않고 "저장되었습니다"를 띄우고 닫는다. 실패해도 알 수 없다 | `ui/activities/AddEditCategoryActivity.kt:83-96` |
| 24 | 수면 로그가 세션마다 30초 주기 작업을 새로 걸고 취소하지 않아, 프로세스가 사는 동안 쌓인다 | `utils/SleepEventLogger.kt:72-74` |
| 25 | 일반 리포트의 날짜 하한이 오늘이 아니라 고른 날짜에서 31일 전이라, 고를 때마다 뒤로 밀린다 | `ui/fragments/DailyReportFragment.kt:101-122` |
| 26 | 쓰지 않는 권한을 선언한다: `RECORD_AUDIO`, 저장소 읽기·쓰기, `READ_MEDIA_AUDIO`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | `app/src/main/AndroidManifest.xml:21-29` |
| 28 | 수면 시작 때 배터리 최적화를 "설정에서 변경할 수 있습니다"라고 안내하지만 앱 설정 화면에 그 항목이 없다 | `ui/viewmodels/SleepViewModel.kt:246` |
| 29 | 백업 규칙이 비어 있는데 `allowBackup`이 켜져 있다 | `app/src/main/AndroidManifest.xml:33-35`, `app/src/main/res/xml/` |
| 30 | 쓰지 않는 의존성(navigation, WorkManager)이 남아 있다 | `app/build.gradle` |
| 31 | 도달할 수 없는 코드가 남아 있다: 인터벌 타이머, 시간 추가, `TimerCategoryFragment`, `TimerRoundAdapter`, `CategoryListAdapter`, 코골이 녹음 화면 | 각 파일 |
| 33 | 알람 id가 아주 크면 번호가 겹친다. 스누즈 requestCode(id+60000)는 id가 60001 이상인 알람의 예약과, 알람 알림 id(10000+id)는 id가 30001 이상이면 타이머 알림 id(40000+id)와 겹칠 수 있다. 겹치면 서로의 예약이나 알림을 덮어쓴다 | `utils/NotificationAlarmManager.kt:195`, `:418-419`, `services/AlarmRingService.kt:90-91`, `:119-122` |
| 34 | 알람이 울리는 순간이나 직후에 그 알람을 고쳐 저장하면 새 설정과 엇갈린다. 이미 발송된 알람은 그 순간 저장된 새 설정으로 한 번 울릴 수 있다. "한 번만" 알람이면 그 울림을 해제할 때, 또는 저장 직후 앞선 울림의 해제가 처리될 때 알람이 꺼져 새 시각에는 울리지 않는다. 해제는 DB의 지금 값만 보므로 울리던 것과 새로 저장한 것을 가리지 못한다. 오래된 발송을 걸러 낼 수도 있지만, 잘못 가리면 울려야 할 알람을 놓치므로 그대로 둔 선택이다 | `services/AlarmRingService.kt:331-359`, `:371-383`, `:411-441`, `ui/viewmodels/AlarmViewModel.kt:74-84` |
| 35 | 울리지 못함 알림에 알람 라벨이 없어 제목이 "알람"으로만 나온다. 타이머는 이름이 나온다 | `services/AlarmRingService.kt:124-126`, `:232` |
| 37 | 일시정지한 타이머를 앱에서 시작한 직후(DB를 읽는 사이) 알림의 "중지"를 누르면 타이머가 중지됐다가 다시 시작된다. 알림의 중지는 기다리는 시작 요청을 버리지 않는다. 앱의 리셋·삭제는 버린다 | `services/TimerForegroundService.kt:861-880`, `:362-369` |
| 38 | 시간 추가도 DB를 읽은 뒤 명령을 보내고 실행 구분이 없어, 그사이 리셋하고 다시 시작하면 옛 추가가 새 실행에 붙을 수 있다. 지금은 부르는 화면이 없어 드러나지 않는다 | `ui/viewmodels/CustomTimerViewModel.kt:401-422`, `services/TimerForegroundService.kt:829-859` |
| 39 | 리셋 직후 다시 시작하면 리셋이 DB에 쓰이기 전 값을 읽을 수 있다. 그러면 전체 시간이 아니라 리셋 전 남은 시간으로 시작하거나, 아직 실행 중으로 보여 시작이 무시된다. 이번 수정 전부터 있던 것이다 | `ui/viewmodels/CustomTimerViewModel.kt:340-365`, `:381-394` |
| 40 | 시작 명령을 보낸 직후, 서비스가 받기 전에 프로세스가 죽으면 그 시작은 무시된다. 시작 요청 번호가 메모리에만 있어 다시 뜬 서비스가 받아들이지 않는다. 타이머는 멈춘 상태로 남는다 | `services/TimerForegroundService.kt:172-213`, `:608-623` |
| 41 | 2025년 버전(`fa0d312`)에서 스누즈를 걸어 둔 채 업데이트하면 그 스누즈는 울리지 않는다. 옛 스누즈는 `alarm_id`에 원래 id가 아니라 id+60000을 실어, 지금 코드는 없는 알람으로 보고 거른다. 스누즈한 알람을 다시 스누즈한 예약(id+120000)은 지금 취소 코드가 찾지도 못해, 알람을 지워도 발송될 때까지 남는다 | `services/AlarmRingService.kt:411-429`, `utils/NotificationAlarmManager.kt:311-323`, `:418-419` |
| 42 | 2025년 버전이 건 본 예약에는 울릴 시각(`EXTRA_TRIGGER_AT`)도 기록(`alarm_triggers`)도 없다. 업데이트 뒤 첫 재예약이 발송 직전에 겹치면 다음 시각으로 바뀌어 이번 울림을 잃을 수 있고, 그 예약이 울린 직후 1분 안쪽의 새 시각으로 저장하면 다음 반복으로 밀릴 수 있다. 첫 재예약이 끝나면 새 형식이 되어 없어진다 | `utils/NotificationAlarmManager.kt:82-89`, `:103-115`, `:230-263` |
| 44 | 반복 알람이 울릴 때 리시버가 DB를 읽지 못하면 다음 반복이 걸리지 않는다. 앱을 열거나 재부팅, 시각·시간대 변경, 앱 업데이트가 있어야 되살아난다. 이번 수정 전부터 있던 것이다 | `receivers/AlarmNotificationReceiver.kt:49-64` |
| 45 | 타이머 종료를 처리해 종료 기록을 지운 직후, DB에 (정지, 0)이 쓰이기 전에 프로세스가 죽으면 다시 떴을 때 타이머가 멈춘 상태로 돌아가고 남은 시간은 시작할 때 값으로 보인다. 울림은 이미 시작을 요청한 뒤라 표시만 어긋난다 | `services/TimerForegroundService.kt:290-307`, `:481-486`, `receivers/TimerAlarmReceiver.kt:130-140` |
| 46 | 알람을 새로 저장하거나 고치거나 켤 때, 또는 울린 뒤 다음 반복을 걸 때 시스템의 예약 호출이 실패하면 예약도 기록도 없는 켜진 알람이 된다. 앱을 다시 열거나 재부팅, 시각·시간대 변경, 앱 업데이트가 있을 때까지 걸리지 않는다. 로그만 남기고, 실패를 화면에 알리거나 다시 시도하는 코드는 없다. 앱의 예약 수가 시스템 상한에 닿은 것이 한 까닭이다. 옛 예약과 옛 기록이 남는 경우는 47번이다 | `utils/NotificationAlarmManager.kt:276-290`, `ui/viewmodels/AlarmViewModel.kt:63-84`, `:100-117` |

### 47. 앱의 예약 수가 시스템 상한에 닿으면 알람이 옛 시각에 울리거나 스누즈가 걸리지 않는다
**상태**: 미해결 (가·나는 고치지 않기로 함)
**발견일**: 2027-01-01
**심각도**: 낮음 (켜진 알람이 수백 개일 때만)

#### 원인
- 시스템이 앱(UID)마다 대기 중인 예약 수를 제한한다. AOSP 12·14의 기본값은 500개다(`AlarmManagerService`의
  `MAX_ALARMS_PER_UID`, 소스로 확인). 상한에 닿은 뒤의 예약 호출은 `IllegalStateException`을 낸다.
- 이 앱의 예약 수는 켜진 알람 + 대기 중인 스누즈 + 돌고 있는 타이머다. 개수를 막는 코드가 없다.
- 상한에서는 이미 걸린 예약을 새 시각으로 바꾸는 호출도 거부되고 옛 예약이 남는다. 46번은 예약도 기록도 없는 경우이고,
  이것은 옛 예약과 옛 기록이 남는 경우다. 상한에서 알람을 새로 저장하거나 켜면 46번이 된다.

#### 증상
- **가. 옛 시각에 울린다**: 시간대를 바꾸거나 시계를 뒤로 돌려 다음 울릴 시각이 달라졌는데 되살리기가 거부되면, 알람이 옛
  시각에 울린다. 새 시각이 옛 시각보다 이르면 반복 알람은 몇 초 뒤 한 번 더 울린다. 예약은 옛것인데 거기 실린 울릴
  시각(`EXTRA_TRIGGER_AT`)만 새 값으로 바뀌어 있어, 울린 뒤에도 기록이 지워지지 않고 막 지난 그 시각을 다시 걸기 때문이다.
  소리와 진동이 처음부터 다시 시작되고, 그사이 해제했어도 다시 울린다. "한 번만" 알람은 다시 걸지 않지만, 해제하기 전에
  되살리기가 돌면(10분 안) 마찬가지로 한 번 더 울린다.
- **나. 스누즈가 옛 시각을 이어 간다**: 같은 실패 뒤 반복 알람의 스누즈가 옛 시각보다 먼저 울리면, 새 시간대의 시각을 구하지
  않고 기록에 남은 옛 시각을 다시 건다. 시간대를 바꿨을 때 DB를 읽지 못해 되살리기가 통째로 실패한 경우에도 같다.
- **다. 스누즈가 걸리지 않는다**: 켜진 알람의 본 예약만으로 상한이 찼을 때 반복 알람이 울리면, 다음 반복이 빈 자리를 먼저
  쓴다. 그 뒤 누른 스누즈는 걸리지 않고 로그만 남는다. 울린 직후 다음 반복을 걸게 한 수정(`cdb3303`)에서 생겼다.
- **라. 타이머가 늦거나 울리지 않을 수 있다**: 상한에서 시작한 타이머는 종료 알람 없이 서비스의 카운트다운만으로 끝난다. 화면이
  꺼져 CPU가 잠들면 늦을 수 있다. 프로세스가 죽으면, 타이머가 끝나기 전이나 끝난 지 60초 안에 복구가 돌 때만 울린다.

가·나는 다음 되살리기(앱 열기, 재부팅, 시각·시간대 변경, 앱 업데이트) 때 자리가 있으면 바로잡힌다. 실패한 예약을 자리가 나는
대로 다시 시도하는 코드는 없다.

#### 가·나를 고치지 않는 까닭
- 실패한 뒤 예약에 실린 값을 되써도 이미 발송 중인 사본은 바꾸지 못하고, 먼저 취소하고 다시 걸면 살아 있는 예약까지 잃을 수
  있으며, 기록을 믿지 않고 새로 구하면 막 울릴 예약을 지키는 분기(`1d8aeec`, `0aa9ca7`)와 부딪친다.

#### 관련 파일
- 가·나: `utils/NotificationAlarmManager.kt:157-170` (`armWithRecord`), `:384-399` (`createAlarmPendingIntent`), `:121-122`
  (`isRecordedTriggerFired`), `:132-149` (`nextRepeatTriggerMillis`), `receivers/BootReceiver.kt:57-68`
- 다: `utils/NotificationAlarmManager.kt:255-263`, `:341-377`, `receivers/AlarmNotificationReceiver.kt:50-59`
- 라: `receivers/TimerAlarmReceiver.kt:77-82`, `services/TimerForegroundService.kt:43`, `:151-162`, `:702-717`, `:763-781`

### 알고 둔 선택

결함으로 세지 않지만 동작을 알아야 하는 것들이다.

- **DB를 읽지 못하면 기본값으로 울린다**: 알람은 이름 "알람", 기본 알람음, 볼륨 100%, 진동으로 울리고 스누즈가 없다. 타이머는
  기본 알람음, 볼륨 70%로 울린다. 이때는 꺼졌거나 지워진 알람인지도 가리지 못한다. 울려야 할 알람을 놓치지 않으려는
  선택이다. (`services/AlarmRingService.kt:408-428`, `:444-466`)
- **Room 버전 1~11에서 올라오면 데이터를 모두 지운다**: 알람, 타이머, 수면 기록이 사라지고 빈 DB로 시작한다. 그 버전들의
  스키마 기록이 없어 마이그레이션을 쓸 수 없다. 버전 12부터는 지우지 않는다. (`data/database/AlarmDatabase.kt:42-68`)
- **되살릴 때, 받지 않은 채 지난 지 10분 안인 예약은 같은 시각으로 다시 건다**: 막 울릴 알람을 잃지 않으려는 선택이다. 지난
  시각으로 걸면 시스템이 5초쯤 뒤에 발송하므로 다음과 같이 움직인다. (`utils/NotificationAlarmManager.kt:91-115`, `:230-263`)
  - 발송이 늦어지는 순간 앱을 열면 알람이 5초쯤 늦게 울릴 수 있다.
  - 기기가 꺼져 있거나 앱이 강제 종료된 사이 울릴 시각이 지났고 10분 안에 되살리면 늦게라도 울린다. 전에는 다음 시각으로
    넘어갔다.
  - 발송된 뒤 리시버가 처리하기 전에 되살리기가 끼어들고, 그 처리가 5초 넘게 늦으면 한 번 더 울릴 수 있다.
  - 반복 알람이 울린 뒤 더 뒤의 예약을 다시 걸 때도 같다. 그 시각이 막 지났으면 5초쯤 늦게 울릴 수 있다.
    (`utils/NotificationAlarmManager.kt:132-149`)
  - 시계를 앞으로 돌려 알람 시각을 10분 넘게 지나치면, 시스템의 발송이 먼저면 울리고 재예약이 먼저면 다음 시각으로 넘어간다.
- **Android 15 이상에서는 상태 바와 내비게이션 바 자리를 맞닿은 화면 색으로 칠한다**: targetSdk 35부터 화면이 시스템 바
  뒤까지 그려지고 테마의 상태 바·내비게이션 바 색은 쓰이지 않는다. Android 14 이하에서는 테마가 두 바를 화면 바탕색으로
  칠한다.
  레이아웃은 그대로 두고 내용 틀에 시스템 바·카메라 구멍·키보드
  만큼 여백을 준다. 새 화면을 만들면 `setContentView` 뒤에 `fitContentInsideSystemBars()`를 부른다. Android 14 이하에서는
  이 함수와 울림 화면의 여백 처리가 버전을 보고 건너뛴다. 색은 코드로 본 것이고
  기기에서는 보지 않았다. (`ui/activities/SystemBarInsets.kt:29-54`, `ui/activities/AlarmFullScreenActivity.kt:141-162`)

### 코골이 감지를 다시 켤 때 함께 고칠 것

지금은 꺼져 있어 사용자에게 드러나지 않는다.

- 수면 서비스의 포그라운드 타입이 `systemExempted`뿐이고 `FOREGROUND_SERVICE_MICROPHONE` 권한이 없다. Android 11 이상에서
  화면을 벗어나면 무음이 녹음될 것으로 본다. (`AndroidManifest.xml`의 `SleepTrackingService`)
- 감지 기준이 시험용으로 낮춘 30dB다. 원래 값은 45dB다. (`utils/SnoringDetector.kt:35`)
- 감지 결과가 `sleep_records`에 저장되지 않는다. (`ui/viewmodels/SleepViewModel.kt:191`을 부르는 곳이 없다)
- 첫 실행 때 마이크 권한을 요청하지 않는다. (`utils/PermissionManager.kt:15-23`)

---

## 📱 기기에서 확인할 것

코드는 읽었지만 기기에서 돌려 봐야 결과를 알 수 있는 것들이다. 아직 아무것도 확인하지 않았다.

### 이번에 고친 것
- [ ] 화면을 끄고 잠근 상태에서 알람이 지연 없이 울리고 해제 화면이 뜨는지
- [ ] 알람이 울리는 순간 목록에서 끄거나 지웠을 때 소리와 전체 화면이 나오지 않는지
- [ ] 해제·스누즈 직후 같은 알람을 고치거나 껐을 때 목록의 상태와 실제 울림이 맞는지
- [ ] 기기를 쓰는 중에 울릴 때 알림의 해제·스누즈 버튼으로 꺼지는지
- [ ] 알림 권한을 거부한 상태에서 소리가 나고, 앱을 열면 해제 화면이 나오는지
- [ ] Android 14에서 전체 화면 알림 권한이 없을 때 알림만으로 끌 수 있는지
- [ ] 두 알람이 같은 시각에 울릴 때 하나씩 꺼지는지
- [ ] 볼륨 0%인 알람과 타이머가 소리 없이 진동만 하는지
- [ ] 재부팅, 시간대 변경, 앱 업데이트 뒤 알람이 울리는지
- [ ] 화면을 끈 채 수 분 넘는 타이머가 제때 끝나는지
- [ ] 타이머가 도는 중에 프로세스를 죽이거나 재부팅했을 때 이어지거나 정리되는지
- [ ] 타이머를 시작한 직후 프로세스를 죽이고 다시 띄웠을 때 타이머가 이어지는지
- [ ] 타이머 실행 중에 시계를 바꾸고 재부팅했을 때 남은 시간으로 이어지는지
- [ ] 타이머의 시작과 리셋을 빠르게 이어 눌렀을 때 타이머가 돌지 않는지
- [ ] 리셋한 뒤 다시 시작하면 전체 시간으로 정상으로 도는지
- [ ] 시작을 누른 뒤 목록이 곧바로 실행 중으로 바뀌는지. 이제 DB와 화면에는 서비스가 알린다
- [ ] 알람을 끄거나 지우면 예약이 사라지고, 반복 알람이 울린 뒤 다음 반복이 잡히는지
      (`adb shell dumpsys alarm | grep com.semo.alarm`)
- [ ] 앱을 강제 종료한 뒤 다시 열면 예약이 되살아나는지
- [ ] 알람이 울리는 순간 앱을 열어도 한 번만 울리는지
- [ ] 시간대를 바꾼 뒤 예약 시각이 맞는지 (`adb shell dumpsys alarm | grep com.semo.alarm`)
- [ ] 앱의 예약 수가 켜진 알람 + 스누즈 + 돌고 있는 타이머와 맞는지
      (`adb shell dumpsys alarm | grep "Pending alarms per uid"`, 앱의 UID는 `adb shell pm list packages -U com.semo.alarm`.
      UID 10123은 `u0a123`으로 나온다)
- [ ] 예약 수가 상한(500개)에 닿은 채 타이머를 시작해도 앱이 죽지 않고 카운트다운으로 끝나 울리는지
- [ ] 재부팅 직후, 막 지난 알람이 늦게라도 울리는지
- [ ] Android 14에서 울림·타이머·수면 포그라운드 서비스가 막히지 않고 시작되는지
- [ ] 수면 알림의 "기상" 버튼으로 기록이 끝나고 화면에 반영되는지
- [ ] DB 버전 12인 기존 설치 위에 업데이트해도 데이터가 남는지

### 권한 창

- [ ] 설치한 뒤 처음 열면 창이 하나만 뜨고, 닫은 뒤 앱을 다시 열면 뜨지 않는지. 지웠다 다시 설치하면 다시 뜨는지
- [ ] Android 버전에 있는 권한만 줄로 나오는지 (12·12L은 정확한 알람, 13은 알림 추가, 14 이상은 전체 화면 알림 추가)
- [ ] "허용"이 알림은 시스템 권한 창, 나머지 둘은 그 권한의 설정 화면을 열고, 돌아오면 줄의 상태가 바뀌는지
- [ ] 알림 권한을 두 번 거부한 뒤 "허용"을 누르면 앱 설정 화면이 열리는지
- [ ] 처음 뜬 알림 권한 창을 고르지 않고 뒤로 가기로 닫으면 앱 설정 화면이 이어서 열리는데, 거슬리지 않는지
- [ ] 없는 권한이 있는 동안 다섯 탭 모두에서 배너가 보이고, 모두 허용하면 배너가 사라지는지
- [ ] 설정 탭의 "권한 설정"이 같은 창을 열고, Android 11 이하에서는 배너와 권한 카드가 보이지 않는지
- [ ] 창이 떠 있을 때 화면을 돌려도 창이 하나이고, 글자 크기를 키워도 이름과 버튼이 잘리지 않는지

### 글꼴과 공통 스타일

서버에서 그린 스크린샷(360dp 너비, 울림 화면은 320dp도, Android 16)으로만 보았다.

- [ ] Android 7·8에서 글꼴이 Pretendard로 나오고 제목·버튼의 굵기가 구분되는지
- [ ] 기기를 밝은 모드로 두어도 어두운 화면이 그대로 나오고 상태 바 아이콘이 보이는지
- [ ] Android 14 이하에서 상태 바와 내비게이션 바가 화면 바탕과 같은 색인지
- [ ] 볼륨 슬라이더가 손가락을 따라 움직이고, 위아래로 화면을 밀 때 값이 바뀌지 않는지
- [ ] 볼륨을 0%로 내리면 "0% · 진동만"이 되고 손잡이가 회색이 되며 진동 스위치가 켜지는지
- [ ] "미리 듣기"가 고른 볼륨으로 소리를 내는지
- [ ] 예전 버전에서 저장한 알람을 열었을 때 볼륨이 저장한 값 그대로인지
- [ ] 글자 크기를 가장 크게 했을 때 요일 칩, 시각 휠, 알람 목록, 아래 탭의 글자가 잘리지 않는지
- [ ] 알람·타이머·카테고리 편집에서 키보드가 떴을 때 아래의 저장·취소 줄이 입력 칸을 가리지 않는지
- [ ] 시각 휠을 돌릴 때 고른 줄이 바탕 띠에 맞고, 눌러서 숫자를 직접 넣을 수 있는지
- [ ] TalkBack이 편집·삭제 버튼, 스위치, 볼륨 슬라이더의 이름과 값을 읽는지
- [ ] 타이머 탭이 카테고리부터 보이게 열리고, 타이머가 도는 동안 줄이 매초 깜빡이거나 길게 누르기가 끊기지 않는지
- [ ] 타이머 줄의 시작·일시정지·리셋·편집 버튼이 저마다 제 일을 하고, 카드 누르기·길게 누르기와 겹쳐 두 번 동작하지 않는지
- [ ] 타이머 편집의 휠과 "+1분" 같은 버튼이 시간을 맞게 바꾸고, 저장한 타이머를 열면 고른 알람음 이름이 나오는지
- [ ] 수면 탭의 "취침 시작"과 "기상" 가운데 누를 수 있는 쪽만 네온 블루이고, 수면 중에 경과 시간이 늘어나는지
- [ ] 리포트의 날짜 창이 앱의 다른 창과 같은 바탕과 모서리로 나오는지 (Android 버전마다 시스템이 그린다)
- [ ] 메리가 나타나고 움직이는 동안 둘레에 네모난 테두리가 보이지 않는지
- [ ] 글자 크기를 가장 크게 했을 때 울림 화면의 시각과 버튼, 1시간이 넘는 타이머의 시각이 잘리지 않는지

### targetSdk 36으로 올리며 바뀐 것

Android 15·16 기기가 있어야 보인다. 3버튼 내비게이션과 제스처 내비게이션 둘 다에서 본다.

- [ ] 메인, 알람 편집, 카테고리 편집, 타이머 편집, 타이머 목록, 캐릭터 테스트 화면의 내용이 상태 바·내비게이션 바·카메라
      구멍에 가리지 않는지
- [ ] 같은 화면에서 상태 바와 내비게이션 바 자리의 색이 맞닿은 화면 색과 이어지고, 상태 바 아이콘이 보이는지
- [ ] 알람·카테고리·타이머 편집 화면에 키보드가 떴을 때 입력 칸과 저장 버튼이 가리지 않는지
- [ ] 울림 화면이 잠금 화면 위에 뜨고, 시각과 해제·스누즈 버튼이 카메라 구멍과 시스템 바에 가리지 않는지
- [ ] Android 16에서 울리는 동안 뒤로 가기(제스처와 버튼)로 울림 화면이 닫히지 않는지
- [ ] Android 16에서 다른 화면은 뒤로 가기로 닫히는지
- [ ] Android 15·16에서 울림·타이머·수면 포그라운드 서비스가 막히지 않고 시작되고, 재부팅 뒤 돌던 타이머가 되살아나는지
- [ ] Android 15·16에서 울리는 동안 알림을 누르면 해제 화면이 열리는지
- [ ] Android 16의 태블릿·폴더블(너비 600dp 이상)에서 화면을 돌리거나 창 크기를 바꿔도 화면이 깨지지 않는지
- [ ] Android 14 이하에서 화면의 자리가 전과 같은지. 카테고리 편집 화면만 키보드가 뜨면 내용이 줄어든다
- [ ] Android 10 이하에서 편집 화면에 키보드가 떴을 때 내용과 키보드 사이가 비지 않고, 울림 화면 아래가 비지 않는지

### 아직 결함인지 모르는 것
- [ ] 포그라운드 승격이 거부됐을 때 울림과 타이머가 이어지는지, 시스템이 앱을 중단시키지 않는지. 코드는 예외를 잡고 이어 간다
      (`services/AlarmRingService.kt:782-799`의 `showForeground`, `services/TimerForegroundService.kt:677-687`의 `enterForeground`)
- [ ] 타이머 추가·편집 화면을 돌리면 입력한 값이 사라지는지
- [ ] 타이머를 6개 넘게 돌릴 때 알림의 시간이 건너뛰는지, 알림 순서가 유지되는지
- [ ] 예약 수가 상한에 닿았을 때 47번의 증상이 적은 대로 나타나는지, 기기의 상한이 500개인지
- [ ] 수면 추적 중 기기가 깊이 잠들었을 때 알림의 경과 시간이 멈추는지

---

## 📝 버그 리포트 작성 가이드

새로운 버그 발견 시 다음 형식으로 추가:

```markdown
### N. 버그 제목
**상태**: 미해결/진행중/해결됨  
**발견일**: YYYY-MM-DD  
**심각도**: 높음/중간/낮음

#### 문제 설명
- 구체적인 문제 상황 설명

#### 재현 방법
1. 단계별 재현 방법

#### 예상 원인
- 추정되는 원인

#### 관련 파일
- 관련 소스코드 파일 경로
```

---

## 🚀 해결된 버그

### 2027-01-02에 고친 것

코드와 빌드, 스크린샷으로 확인했다. 기기 확인은 위 "권한 창"과 "글꼴과 공통 스타일" 목록에 남아 있다.

| 문제 | 해결방법 | 위치 | 커밋 |
|---|---|---|---|
| 첫 실행 때 권한 창 두 개가 잇달아 뜨고, 권한이 없으면 앱을 열 때마다 다시 뜸 | 세 권한을 창 하나에서 이름·상태·버튼으로 보여 준다. 첫 실행에 한 번만 스스로 뜨고, 그 뒤에는 메인 화면의 배너와 설정 탭에서 연다 | `ui/fragments/PermissionDialogFragment.kt`, `ui/activities/MainActivity.kt:104-122`, `utils/PermissionManager.kt` | `94028c9` |
| 알람 탭의 "활성 알람 N개"가 꺼진 알람까지 셈 | 켜진 알람만 센다 | `ui/fragments/AlarmFragment.kt` | `74c7d7a` |
| 알람을 편집 화면에서 열고 저장하면 볼륨이 1% 낮아지는 값이 있음 (예: 59%가 58%로 보이고 그대로 저장됨) | 버림 대신 반올림으로 읽는다 | `ui/activities/AddEditAlarmActivity.kt:282` | `74c7d7a` |
| 360dp 너비에서 알람 편집의 요일 글자와 볼륨 테스트 버튼의 그림이 잘림 | 칩이 줄을 똑같이 나눠 갖고, 테스트 버튼은 글자가 있는 "미리 듣기"로 바꿨다 | `app/src/main/res/layout/activity_add_edit_alarm.xml` | `74c7d7a` |
| 독립 타이머가 있으면 타이머 탭이 아래로 밀린 채 열려 카테고리가 보이지 않음 | 카테고리와 독립 타이머를 둘 다 읽은 뒤 한 번에 보인다 | `ui/fragments/CustomTimerFragment.kt` (`updateMixedList`) | `26b0421` |
| 360dp 너비에서 일반 리포트의 종류·상태 글자가 잘림 | 표를 없애고 이름 아래 한 줄에 종류와 상태를 적는다 | `app/src/main/res/layout/item_recent_alarm.xml` | `26b0421` |
| 타이머 볼륨 0%의 회색이 레이아웃의 틴트에 덮일 수 있고, 편집 화면을 열면 볼륨이 1% 낮아지는 값이 있음 | 알람 편집과 같은 슬라이더로 바꾸고 반올림으로 읽는다 | `ui/activities/AddEditTimerActivity.kt` | `26b0421` |
| 기본음이 아닌 소리를 고른 타이머를 편집하면 "기본 알람음"으로 보임 | 저장된 주소에서 이름을 찾아 보인다 | `ui/activities/AddEditTimerActivity.kt` (`selectSound`) | `26b0421` |
| 앱 정보의 버전이 빌드와 다르고 없는 기능을 적음 (전 27번) | 버전은 설치된 앱에서 읽고, 기능 목록은 뺐다 | `ui/fragments/SettingsFragment.kt` | `26b0421` |
| 메리 둘레에 흐린 네모 테두리가 보임 | 그림 가장자리에 남아 있던 옅은 회색을 비웠다 | `app/src/main/res/drawable/character_merry_idle_01.png` | `26b0421` |
| 아래 탭의 리포트·설정 그림이 알람 그림 | 제 그림으로 바꿨다 | `app/src/main/res/menu/bottom_navigation_menu.xml` | `74c7d7a` |
| 권한 요청 창에서 "취소"를 누르면 나머지 권한을 묻지 않음 (전 9번) | 차례로 묻던 것을 없앴다. 권한마다 버튼이 따로 있다 | `ui/fragments/PermissionDialogFragment.kt:116-135` | `94028c9` |

### 2027-01-01에 고친 것

코드와 단위 테스트로 확인했다. 기기 확인은 위 목록에 남아 있다.

#### 알람

| 문제 | 해결방법 | 위치 | 커밋 |
|---|---|---|---|
| 알람을 끄거나 지워도 그 시각에 울림 | 예약과 취소가 같은 PendingIntent를 가리킨다. 울리기 전에 DB에서 꺼짐·삭제를 확인한다 | `utils/NotificationAlarmManager.kt:311-323`, `:384-422`, `services/AlarmRingService.kt:411-429` | `cdb3303`, `e8876ab` |
| 요일을 무시하고, 한 번 울린 뒤 반복이 끊김 | 요일을 반영해 다음 시각을 구하고, 울린 직후 다음 반복을 예약한다 | `utils/NotificationAlarmManager.kt:42-68`, `:255-263`, `receivers/AlarmNotificationReceiver.kt:46-65` | `cdb3303` |
| 재부팅 뒤 알람이 복원되지 않음 | 켜진 알람을 DB에서 읽어 다시 예약한다. 시간대·시각 변경, 앱 업데이트, 권한 허용, 앱을 열 때도 한다 | `receivers/BootReceiver.kt:43-68`, `ui/viewmodels/AlarmViewModel.kt:40-48` | `cdb3303`, `67cfe93` |
| 두 알람이 함께 울리면 하나를 끌 수 없음 | 알림과 PendingIntent의 id가 항목마다 다르다 | `services/AlarmRingService.kt:119-122`, `:496-514` | `e8876ab` |
| "정지" 버튼이 아무것도 끄지 않음 | 버튼을 없앴다. 해제와 스누즈만 남았다 | `ui/activities/AlarmFullScreenActivity.kt:267-275` | `e8876ab` |
| 기본음이 아닌 소리를 고르면 무음 | 재생에 실패하면 기본 알람음, 알림음, 벨소리, 진동 차례로 넘어간다 (고른 소리가 반영되지 않는 문제는 7번) | `services/AlarmRingService.kt:603-660` | `e8876ab` |
| 울리는 동안 프로세스를 붙잡는 장치가 없고 알림에 해제 버튼이 없음 | 포그라운드 서비스가 울림을 맡고, 알림에 해제·스누즈 버튼이 있다. 울리는 중에 앱을 열면 해제 화면으로 간다 | `services/AlarmRingService.kt`, `ui/activities/MainActivity.kt:136-140` | `e8876ab` |
| 스누즈한 "한 번만" 알람이 해제해도 안 꺼지고, 스누즈 예약이 취소되지 않음 | 스누즈도 원래 알람 id로 울리고, 알람을 취소할 때 스누즈 예약도 취소한다 | `utils/NotificationAlarmManager.kt:311-377` | `cdb3303` |
| 알림 채널의 소리·진동이 앱 소리와 겹침 | 소리·진동이 없는 새 채널을 쓰고 옛 채널은 지운다 | `utils/NotificationAlarmManager.kt:428-449` | `e8876ab` |
| 목록을 그릴 때마다 알람을 다시 켬 | 값을 넣는 동안 스위치 리스너를 뗀다 | `ui/adapters/AlarmAdapter.kt:62-70` | `cdb3303` |
| 울릴 내용을 DB에서 읽는 중에 끄거나 지운 알람이 울림 | 끄거나 지우면 읽는 중인 요청을 바로 무효로 만든다. 울리기 시작한 순간과 겹치면 곧바로 멈춘다 | `services/AlarmRingService.kt:149-160` (`stopAlarm`), `:331-359` (`handleRing`) | `6f71589` |
| 리시버에서 울림 서비스로 넘어가는 사이 WakeLock이 없어 기기가 다시 잠들 수 있음 | 시작하는 쪽이 10초짜리 WakeLock을 잡아 넘겨주고, 서비스는 `ACTION_RING`을 받자마자 DB를 읽기 전에 제 WakeLock을 잡는다 | `services/AlarmRingService.kt:174-208` (`startRing`), `:304-309` | `6f71589` |
| 서비스 시작이 둘 다 거부되면 아무 흔적이 없음 | "울리지 못했습니다" 알림을 남긴다. 알림 권한이 없으면 보이지 않는다 | `services/AlarmRingService.kt:185-187`, `:213-250` | `6f71589` |
| 예약 잠금이 화면에만 있어, 리시버가 먼저 읽은 옛 시각이 방금 저장한 예약을 덮을 수 있음 | 잠금을 `NotificationAlarmManager.withScheduleLock`으로 옮겨 화면, 두 리시버, 울림 서비스의 해제·스누즈가 함께 쓴다 | `utils/NotificationAlarmManager.kt:200-207`, `ui/viewmodels/AlarmViewModel.kt:55-61`, `receivers/BootReceiver.kt:60-64`, `receivers/AlarmNotificationReceiver.kt:50-59`, `services/AlarmRingService.kt:374-382`, `:396-403` | `93961b4`, `b47d671` |
| 울린 직후 같은 알람을 1분 안쪽의 새 시각으로 저장하면, 다음 반복 예약이 그것을 다음 반복일(요일이 하나면 다음 주)로 밀어 버림 | 예약에 울릴 시각(`EXTRA_TRIGGER_AT`)을 싣고, 울린 시각과 지금 가운데 늦은 쪽(`nextRepeatBaseMillis`) 뒤의 첫 반복을 잡는다. 울린 시각이 없거나 지금보다 1분 넘게 뒤면 전처럼 지금+1분을 쓴다. 취소는 걸린 예약을 `FLAG_NO_CREATE`로 찾기만 해, 발송 중인 예약에 실린 값을 지우지 않는다 | `utils/NotificationAlarmManager.kt:70-89`, `:255-263`, `:311-323`, `:405-412`, `receivers/AlarmNotificationReceiver.kt:38-60` | `0492780` |
| 울릴 시각이 됐지만 아직 발송되지 않은 예약을 앱 열기나 `BootReceiver`의 재예약이 다음 시각으로 바꿔, 이번 울림을 잃음 | 본 예약을 건 시각을 SharedPreferences(`alarm_triggers`)에 적는다. 되살릴 때(`restoreAlarm`, `restoreTriggerMillis`) 받지 않은 채 지난 지 10분 안이면 같은 시각으로 다시 건다. 리시버가 받으면 `consumeFiredTrigger`가 기록을 지우고 그사이 다시 걸린 예약도 취소한다 | `utils/NotificationAlarmManager.kt:91-122`, `:230-263`, `:151-170`, `:281-286`, `:325-336`, `receivers/BootReceiver.kt:57-68`, `ui/viewmodels/AlarmViewModel.kt:40-48` | `9e0538e`, `1d8aeec` |
| 울린 시각보다 뒤에 건 예약이 있는데도 리시버가 다음 반복으로 덮어, 막 울릴 새 시각을 잃음 (스누즈가 울린 직후 고쳐 저장한 경우 등) | 기록에 울린 시각보다 뒤인 예약이 있으면 다음 반복을 새로 구하지 않고 그 시각을 다시 건다(`nextRepeatTriggerMillis`). 기록만 남고 예약이 없는 경우에도 반복이 끊기지 않는다. 그 시각이 지난 지 10분이 넘었으면 다음 반복을 새로 구한다 | `utils/NotificationAlarmManager.kt:124-149`, `:255-263` | `1d8aeec`, `0aa9ca7` |
| 리시버가 DB를 읽지 못하면 울린 예약의 기록이 남아, 10분 안에 앱을 열 때 한 번 더 울림 | 기록을 지우는 일(`consumeFiredTrigger`)을 DB 조회보다 먼저 한다 | `receivers/AlarmNotificationReceiver.kt:50-59`, `utils/NotificationAlarmManager.kt:236-248` | `1d8aeec` |
| 예약 걸기가 실패하면 아직 받지 않은 기존 예약의 기록까지 지워, 10분 안에 되살려도 늦게 울리지 못하고 다음 시각으로 넘어감 | 걸지 못하면 기록을 지우지 않고 시도 전 값으로 되돌린다(`armWithRecord`) | `utils/NotificationAlarmManager.kt:151-170`, `:276-290` | `0aa9ca7` |
| 쓰이지 않는 옛 알람 경로가 외부에 열려 있음 | `AlarmScheduler`, `AlarmReceiver`, `AlarmService`를 지웠다 | 삭제 | `cdb3303`, `e8876ab` |

#### 타이머

| 문제 | 해결방법 | 위치 | 커밋 |
|---|---|---|---|
| 실행 중에 시계를 바꾼 뒤 재부팅하면 종료를 놓침 | 실행 중인 타이머를 다시 맞출 때 끝나는 시각 기록도 지금 시계 기준으로 다시 적는다. 시계가 바뀌면 `BootReceiver`가 이 일을 부른다 | `services/TimerForegroundService.kt:91-97`, `:444-454` (`refreshRunningTimerEnd`) | `0cd280b` |
| 시작을 받아들인 직후 DB에 실행 상태가 쓰이기 전에 프로세스가 죽었다 다시 뜨면, 복구가 유효한 종료 기록과 종료 알람을 지워 타이머가 울리지 않음 (전 43번) | 복구가 DB의 실행 상태가 아니라 종료 기록을 기준으로 삼는다(`recoverTimer`). 기록이 있으면 DB가 실행 중이 아니라고 해도 이어 돌리고, DB에서 지워진 타이머의 기록만 버린다. 기록은 `apply()`로 쓰므로 디스크에 닿기 전에 죽는 아주 짧은 틈은 남는다 | `services/TimerForegroundService.kt:99-162`, `:429-501`, `utils/TimerEndStore.kt` | `0c76eff` |
| 종료 명령에 실행 구분이 없어, 그사이 다시 시작한 같은 타이머를 건드릴 수 있음 | 종료 명령에 끝난 실행의 끝나는 시각을 싣고, 서비스가 같은 실행을 들고 있을 때만 카운트다운을 내려놓는다 | `services/TimerForegroundService.kt:301-305`, `:900-907` (`onTimerFinishedElsewhere`) | `0cd280b` |
| 프로세스가 죽으면 타이머가 "실행 중"으로 굳음 | 끝나는 시각을 따로 저장하고, 앱 시작·재부팅·타이머 화면을 열 때 상태를 맞춘다 | `utils/TimerEndStore.kt`, `services/TimerForegroundService.kt:151-162`, `:399-501` | `beb0ed3` |
| 화면이 꺼진 동안 종료가 늦음 | 끝나는 시각에 정확한 알람을 건다 | `receivers/TimerAlarmReceiver.kt:47-83` | `beb0ed3` |
| 종료 알람을 걸 때 `SecurityException`이 아닌 예외(예약 상한의 `IllegalStateException`, 시스템 연결 장애)가 나면 타이머를 시작하던 앱이 죽고, 복구는 도중에 끊겨 나머지 타이머를 건너뜀 | 로그만 남기고 돌아간다. 종료는 서비스의 카운트다운이 맡고, 복구는 나머지 타이머까지 끝까지 돈다. 다음에 되살릴 때 종료 알람을 다시 건다. 상한에서 남는 문제는 47번에 있다 | `receivers/TimerAlarmReceiver.kt:47-83` | `d585895` |
| 타이머별 소리·볼륨·진동이 종료 때 쓰이지 않음 | 울림 서비스가 타이머에 저장된 값을 읽어 울린다 | `services/AlarmRingService.kt:444-466` | `e8876ab` |
| 종료 알림이 타이머를 구분하지 않음 | 알림 id가 타이머마다 다르다 | `services/AlarmRingService.kt:119-122` | `e8876ab` |
| 시작을 누른 직후 리셋하거나 지우면, 뒤늦게 도착한 시작 명령으로 타이머가 되살아나 울림 | 시작을 누른 순간 요청 번호를 받아(`newStartRequest`) 명령에 싣고(`requestStart`), 서비스는 그 요청이 살아 있을 때만 시작한다. 리셋·삭제는 `discardTimer`에서 기다리는 요청을 버린다. DB의 실행 상태도 서비스가 요청을 받아들일 때만 쓴다 | `services/TimerForegroundService.kt:172-213` (`TimerStartRequests`), `:313-369`, `:608-623`, `ui/viewmodels/CustomTimerViewModel.kt:336-361` | `a92476a` |
| 실행 중 타이머를 지워도 계속 돌고 울림 | 지울 때 카운트다운, 알림, 종료 알람을 함께 없앤다 | `ui/viewmodels/CustomTimerViewModel.kt:260-276`, `services/TimerForegroundService.kt:362-369` | `beb0ed3` |

#### 수면·리포트·데이터·빌드

| 문제 | 해결방법 | 위치 | 커밋 |
|---|---|---|---|
| 꺼졌다고 적힌 코골이 감지가 실제로는 켜져 있었음 | 감지를 켜지 않고 시작한다. 마이크 권한도 요청하지 않는다 | `ui/viewmodels/SleepViewModel.kt:96-101`, `utils/PermissionManager.kt:15-23` | `1cbca38` |
| 수면 알림의 "기상" 버튼이 기록을 끝내지 않음 | 서비스가 DB 기록을 끝낸다. 앱 버튼과 겹쳐도 한 번만 반영된다 | `services/SleepTrackingService.kt:180-199`, `data/dao/SleepRecordDao.kt:57-58` | `1cbca38` |
| 자정 전에 잠들면 "오늘 수면"이 안 나옴 | 취침일이 아니라 기상일로 찾는다 | `data/dao/SleepRecordDao.kt:38-39` | `1cbca38` |
| 리포트 수치가 고정값이고 DB에 저장됨 | 수면과 알람 기록에서 그때그때 계산하고, 기록이 없으면 "기록 없음"으로 보인다. 저장하지 않는다 | `data/repositories/ReportRepository.kt:29-44`, `:82-110` | `c59e3be` |
| DB 버전을 올리면 데이터가 모두 지워짐 | 버전 12부터는 마이그레이션이 없으면 지우지 않고 오류를 낸다. 스키마를 `app/schemas`에 남긴다. 버전 1~11에서 올라올 때만 새로 만든다 | `data/database/AlarmDatabase.kt:23-27`, `:42-68` | `6b07a39` |
| 쓰이지 않는 Kotlin DSL 빌드 파일이 함께 있음 | 지우고 Groovy로 통일했다. MPAndroidChart와 JitPack을 Groovy 쪽에 넣었다 | `build.gradle`, `settings.gradle`, `app/build.gradle` | `6b07a39` |
| release 빌드에 서명 설정이 없음 | `keystore.properties`가 있으면 서명한다 | `app/build.gradle:9-26`, `:45-64` | `6b07a39` |
| `gradlew`에 실행 권한이 없음 | 실행 권한을 넣었다 | `gradlew` | `6b07a39` |
| targetSdk가 34라 Google Play에 새 앱과 업데이트를 올릴 수 없음 (전 19번) | compileSdk와 targetSdk를 36으로 올렸다. Google Play는 2026-08-31부터 새 앱과 업데이트에 API 36 이상을 요구한다(2027-01-01에 공식 문서로 확인). AGP 8.9.3, Gradle 8.11.1, Hilt 2.51.1로 함께 올렸고 까닭은 [BUILD_INSTRUCTIONS.md](./BUILD_INSTRUCTIONS.md#버전을-올릴-때-묶여-있는-것)에 있다 | `app/build.gradle:30`, `:35`, `build.gradle:3-7`, `gradle/wrapper/gradle-wrapper.properties:4` | `2bb6688` |
| targetSdk 35부터 화면이 시스템 바 뒤까지 그려져 내용이 상태 바·내비게이션 바에 가림 | 화면마다 내용 틀에 시스템 바·카메라 구멍·키보드만큼 여백을 주고, 바 자리에는 맞닿은 화면 색을 칠한다. 울림 화면은 전체 화면으로 두고 내용만 안쪽으로 들인다. 글자를 입력하는 세 화면은 키보드가 뜨면 내용이 줄어들게 했다. 여백 처리는 Android 15 이상에서만 하고 14 이하에서는 건너뛴다. 14 이하에서도 하면 Android 10 이하에서 키보드·카메라 구멍·숨긴 내비게이션 바의 여백이 한 번 더 들어간다 | `ui/activities/SystemBarInsets.kt`, `ui/activities/AlarmFullScreenActivity.kt:141-162`, `character/CharacterTestActivity.kt:35`, `app/src/main/AndroidManifest.xml:58`, `:64`, `:75` | `2bb6688`, `d38c2d3`, `83e5ddd` |
| 울림 화면이 뒤로 가기를 `onBackPressed()` 재정의로 막아, targetSdk 36의 Android 16에서는 불리지 않음. lint의 MissingSuperCall 오류이기도 했음 (전 20번의 한 줄) | `OnBackPressedCallback`으로 막는다. 코골이 녹음 목록의 위쪽 화살표도 `onBackPressedDispatcher`를 거친다 | `ui/activities/AlarmFullScreenActivity.kt:168-174`, `ui/activities/AllSnoringRecordingsActivity.kt:57` | `2bb6688` |
| 쓰지 않는 `dataBinding` 설정이 켜져 있음 (전 30번의 일부) | 껐다. AGP 8.9.3의 데이터 바인딩 라이브러리는 Kotlin 2.1로 만들어져, 켜 두면 Kotlin 1.9.10으로 빌드되지 않는다 | `app/build.gradle` | `2bb6688` |

### 2025년에 고친 것

#### ✅ "한 번만" 알람 자동 꺼짐 (해결됨)
**해결일**: 2025-09-29, 2027-01-01 보완
**위치**: `services/AlarmRingService.kt:365-387`
**문제**: "한 번만" 알람이 울린 뒤 자동으로 꺼지지 않던 문제
**해결방법**: 해제할 때 `alarm.days == "once"`이면 끈다. 처음 고친 `AlarmService.kt`는 실행되지 않는 코드여서 지웠고, 지금은
스누즈를 거친 뒤 해제해도 꺼진다.

#### ✅ 코골이 감지 (기능 제외)
**결정일**: 2025-09-29, 실제로 꺼진 날 2027-01-01
**결정**: 코골이 감지는 수면 체크에서 제외한다
**현황**: 2025년에는 화면만 숨겨지고 감지와 녹음은 계속 돌았다. 지금은 수면을 시작해도 감지를 켜지 않는다.
`SnoringDetector.kt`와 녹음 화면 코드, `RECORD_AUDIO` 권한 선언은 남아 있다(16번, 26번).

#### ✅ 타이머 볼륨바 색상 표시 오류 (해결됨)
**해결일**: 2025-09-29
**문제**: 볼륨 0일 때 네온블루색으로 표시되던 문제
**해결방법**: 2027-01-02에 슬라이더로 바꾸며 다시 고쳤다. 위 표에 있다.

#### ✅ 타이머 편집 버그 (해결됨)
**해결일**: 2025-09-10
**위치**: `ui/activities/AddEditTimerActivity.kt:462-484`
**문제**: 편집 시 새 타이머 생성되던 문제
**해결방법**: 같은 ID로 덮어쓴다. 이 방식의 부작용은 12번에 있다.

#### ✅ 타이머 기본값 문제 (해결됨)
**해결일**: 2025-09-10
**위치**: `ui/activities/AddEditTimerActivity.kt:104-133`
**문제**: 기본값을 5분에서 0초로 변경. 0초로는 저장되지 않는다
