# 🐛 세모알(semoR) 버그 리포트

2027-01-01 코드 기준. 코드 읽기, 빌드, 단위 테스트로 확인했고 기기에서는 돌려 보지 않았다.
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
- "주간 리포트 > 오늘"의 알람 해제 시간도 같은 까닭으로 언제나 "기록 없음"이다.

#### 고칠 방향
- `AlarmRingService`가 울리기 시작할 때와 해제·스누즈할 때 기록을 넣는다.

#### 관련 파일
- `data/repositories/ReportRepository.kt:54`, `data/dao/AlarmHistoryDao.kt:23`
- `services/AlarmRingService.kt:269` (해제), `:289` (스누즈)
- `ui/fragments/DailyReportFragment.kt:131`

---

## 🟡 우선순위: 중간

### 알람

#### 6. "2회 반복"·"3회 반복"이 횟수대로 동작하지 않는다
- 두 값은 한 번만 예약되고, 해제해도 꺼지지 않는다(자동으로 꺼지는 것은 `once`뿐이다). 켜진 채 남아 있다가 앱을 열거나
  재부팅하면 다시 예약되므로, 정한 횟수와 상관없이 울린다.
- 요일을 함께 골라도 요일은 저장되지 않는다. 목록에는 "한 번만"으로 보인다.
- 위치: `ui/activities/AddEditAlarmActivity.kt:541-549`, `services/AlarmRingService.kt:277`,
  `utils/NotificationAlarmManager.kt:111-115`, `ui/adapters/AlarmAdapter.kt:78-79`

#### 7. 알람음을 골라도 기본 알람음으로 울린다
- 선택 창이 소리 주소가 아니라 화면 글자("벨소리 1", "자연 소리" 등)를 저장한다. 울릴 때는 주소가 아닌 값을 걸러 기본
  알람음으로 울리므로 무음은 아니지만, 고른 것이 반영되지 않는다. "음악 파일에서 선택"도 파일을 고르지 않는다.
- 같은 값으로 "테스트"를 누르면 재생에 실패했다는 메시지가 나온다.
- 타이머의 "음악 파일 선택"은 아직 없는 기능이라는 안내만 나온다. 타이머의 나머지 소리는 주소로 저장된다.
- 위치: `ui/activities/AddEditAlarmActivity.kt:516-525`, `:553`, `ui/activities/AddEditTimerActivity.kt:272-275`

#### 8. 정확한 알람 권한이 없으면 예약을 조용히 건너뛴다
- 로그만 남기고 끝나며, 화면에는 저장됐다고 나오고 목록에는 켜진 알람으로 남는다. 권한을 다시 켜면 그때 예약된다.
- Android 12·12L에서 "알람 및 리마인더"를 끈 경우에 해당한다. Android 13 이상은 `USE_EXACT_ALARM`을 선언해 두어 해당하지
  않는 것으로 본다.
- 위치: `utils/NotificationAlarmManager.kt:121-126`

#### 9. 권한 요청 창에서 "취소"를 누르면 나머지 권한을 묻지 않는다
- 알림 권한이나 정확한 알람 권한을 거부한 뒤 나오는 창에서 "취소"나 "설정으로 이동"(알림)을 누르면 다음 권한으로 넘어가지
  않는다. 앱을 다시 실행하면 처음부터 다시 묻는다.
- 위치: `utils/PermissionManager.kt:265-288`

#### 10. 울림에 시간 제한이 없다
- 해제하거나 스누즈할 때까지 소리·진동과 WakeLock이 계속된다. 사람이 곁에 없으면 배터리를 계속 쓴다.
- 위치: `services/AlarmRingService.kt:588-603`

### 타이머

#### 11. 카테고리를 지워도 안의 타이머가 지워지지 않는다
- 확인 창은 "카테고리 내 모든 타이머도 함께 삭제됩니다"라고 하지만, 실제로는 독립 타이머로 바뀌어 메인 목록에 나타난다.
- 위치: `ui/fragments/CustomTimerFragment.kt:207`, `data/entities/TimerTemplate.kt:18` (`SET_NULL`)

#### 12. 타이머 편집을 저장하면 실행 상태가 어긋난다
- 화면을 열 때 받은 값을 통째로 덮어쓴다. 편집하는 사이 타이머가 끝났으면 DB가 다시 "실행 중"이 된다. 그 타이머를 한 번
  누르거나 앱을 다시 시작하면 멈춘 상태로 정리된다.
- 실행 중인 타이머의 시간·이름을 바꿔도 돌고 있는 카운트다운과 알림에는 반영되지 않는다.
- 일시정지한 타이머의 시간을 바꿔도 예전 남은 시간으로 이어진다. 리셋해야 새 시간이 된다.
- 위치: `ui/activities/AddEditTimerActivity.kt:529-551`, `data/dao/TimerTemplateDao.kt:52-53`

#### 13. 타이머 화면의 LiveData 관찰자가 계속 쌓인다
- `observeForever`를 걸고 떼지 않는다. 화면에 돌아오거나 타이머를 시작·리셋할 때마다 늘어난다.
- DB의 남은 시간은 매초 갱신되지 않으므로, 다른 타이머를 시작하거나 멈추면 실행 중인 타이머 표시가 시작 시점 값으로
  돌아갔다가 다음 초에 맞춰진다.
- 위치: `ui/viewmodels/CustomTimerViewModel.kt:64`, `:82`, `:169`, `:279`, `:428-443`

### 수면

#### 14. "최근 7일 평균"이 전체 기간 평균이다
- 평균 쿼리에 날짜 조건이 없다. 옆의 "기록 개수: N일"은 7일 전부터 센 기록 건수이고 날짜 수가 아니다.
- 위치: `data/dao/SleepRecordDao.kt:25-32`, `ui/fragments/SleepFragment.kt:132`,
  `app/src/main/res/layout/fragment_sleep.xml:195`

#### 15. 프로세스가 죽거나 재부팅하면 수면 추적 알림이 돌아오지 않는다
- 서비스가 다시 떠도 아무 일도 하지 않아 경과 시간 알림과 "기상" 버튼이 사라진다.
- 기록은 남아 있어 앱에서 "기상"을 누르면 끝낼 수 있다. 기록 길이에 상한이 없어 며칠 뒤에 눌러도 그대로 저장되고 평균에
  들어간다.
- 위치: `services/SleepTrackingService.kt:117-140`

#### 16. 예전에 쌓인 코골이 녹음을 앱에서 지울 수 없다
- 코골이 감지가 켜져 있던 버전이 저장한 파일이 `/Android/data/com.semo.alarm/files/Music/snoring_records/`에 남는다.
  자동 정리는 새 녹음을 시작할 때만 돌고, 녹음 목록 화면으로 가는 길도 막혀 있다.
- 위치: `utils/SnoringAudioRecorder.kt:64`, `:195`, `ui/fragments/SleepFragment.kt:262`

### 리포트·설정

#### 17. 주간·4주간·종합 리포트는 화면만 있다
- 세 탭 모두 "구현 예정" 글자만 나온다. 타이머 사용 기록은 저장하는 곳이 없고, 사용 횟수를 올리는 `incrementUsageCount`도
  부르는 곳이 없다.
- 위치: `ui/fragments/ReportTodayFragment.kt:94-117`, `data/repositories/TimerRepository.kt:94`

#### 18. 값을 저장하는 설정이 없다
- 설정 화면에는 알림 권한 바로가기와 정보 창 세 개(앱 정보, 개발자, 라이선스)만 있다.
- 위치: `ui/fragments/SettingsFragment.kt:76-96`

### 출시 준비

#### 19. targetSdk가 34다
- Google Play는 2025-08-31부터 새 앱과 업데이트에 API 35 이상을 요구한다(검토 보고서 기준). 그 뒤 더 올랐는지는 확인하지 않았다.
- 위치: `app/build.gradle:30`, `:35`

#### 20. `lintDebug`가 실패해 `./gradlew build`도 실패한다
오류 6개, 경고 305개다.

| 종류 | 위치 |
|---|---|
| MissingPermission | `utils/SnoringDetector.kt:372` |
| MissingSuperCall | `ui/activities/AlarmFullScreenActivity.kt:311` (뒤로 가기를 일부러 막은 곳) |
| SuspiciousIndentation | `ui/fragments/TimerCategoryFragment.kt:113` |
| UseAppTint 3개 | `app/src/main/res/layout/fragment_daily_report.xml:32`, `:52`, `item_recent_alarm.xml:80` |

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
| 22 | 타이머 표시가 1초 앞서고, 마지막 1초는 멈춘 것처럼 전체 시간이 보인다. 그 1초에 일시정지하면 남은 시간이 0으로 저장돼 처음부터 다시 돈다 | `services/TimerForegroundService.kt:569`, `:621`, `ui/adapters/TimerTemplateAdapter.kt:47-63`, `ui/adapters/MixedTimerAdapter.kt:100-114` |
| 23 | 카테고리 저장은 DB 결과를 기다리지 않고 "저장되었습니다"를 띄우고 닫는다. 실패해도 알 수 없다 | `ui/activities/AddEditCategoryActivity.kt:82-95` |
| 24 | 수면 로그가 세션마다 30초 주기 작업을 새로 걸고 취소하지 않아, 프로세스가 사는 동안 쌓인다 | `utils/SleepEventLogger.kt:72-74` |
| 25 | 일반 리포트의 날짜 하한이 오늘이 아니라 고른 날짜에서 31일 전이라, 고를 때마다 뒤로 밀린다 | `ui/fragments/DailyReportFragment.kt:101-122` |
| 26 | 쓰지 않는 권한을 선언한다: `RECORD_AUDIO`, 저장소 읽기·쓰기, `READ_MEDIA_AUDIO`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | `app/src/main/AndroidManifest.xml:21-29` |
| 27 | 앱 정보 글이 실제와 다르다: 버전이 "ver.0.90"으로 적혀 있고(빌드는 "beta 1.0"), 없는 기능(수면 주간·야간 선택, 주간 리포트 평균)을 적는다 | `ui/fragments/SettingsFragment.kt:71`, `:141-181` |
| 28 | 수면 시작 때 배터리 최적화를 "설정에서 변경할 수 있습니다"라고 안내하지만 앱 설정 화면에 그 항목이 없다 | `ui/viewmodels/SleepViewModel.kt:246` |
| 29 | 백업 규칙이 비어 있는데 `allowBackup`이 켜져 있다 | `app/src/main/AndroidManifest.xml:33-35`, `app/src/main/res/xml/` |
| 30 | 쓰지 않는 의존성(navigation, WorkManager)과 `dataBinding` 설정이 남아 있다 | `app/build.gradle` |
| 31 | 도달할 수 없는 코드가 남아 있다: 인터벌 타이머, 시간 추가, `TimerCategoryFragment`, `TimerRoundAdapter`, `CategoryListAdapter`, 코골이 녹음 화면 | 각 파일 |

### 코골이 감지를 다시 켤 때 함께 고칠 것

지금은 꺼져 있어 사용자에게 드러나지 않는다.

- 수면 서비스의 포그라운드 타입이 `systemExempted`뿐이고 `FOREGROUND_SERVICE_MICROPHONE` 권한이 없다. Android 11 이상에서
  화면을 벗어나면 무음이 녹음될 것으로 본다. (`AndroidManifest.xml`의 `SleepTrackingService`)
- 감지 기준이 시험용으로 낮춘 30dB다. 원래 값은 45dB다. (`utils/SnoringDetector.kt:35`)
- 감지 결과가 `sleep_records`에 저장되지 않는다. (`ui/viewmodels/SleepViewModel.kt:191`을 부르는 곳이 없다)
- 첫 실행 때 마이크 권한을 요청하지 않는다. (`utils/PermissionManager.kt:125`)

---

## 📱 기기에서 확인할 것

코드는 읽었지만 기기에서 돌려 봐야 결과를 알 수 있는 것들이다. 아직 아무것도 확인하지 않았다.

### 이번에 고친 것
- [ ] 화면을 끄고 잠근 상태에서 알람이 제때 울리고 해제 화면이 뜨는지
- [ ] 기기를 쓰는 중에 울릴 때 알림의 해제·스누즈 버튼으로 꺼지는지
- [ ] 알림 권한을 거부한 상태에서 소리가 나고, 앱을 열면 해제 화면이 나오는지
- [ ] Android 14에서 전체 화면 알림 권한이 없을 때 알림만으로 끌 수 있는지
- [ ] 두 알람이 같은 시각에 울릴 때 하나씩 꺼지는지
- [ ] 볼륨 0%인 알람과 타이머가 소리 없이 진동만 하는지
- [ ] 재부팅, 시간대 변경, 앱 업데이트 뒤 알람이 울리는지
- [ ] 화면을 끈 채 수 분 넘는 타이머가 제때 끝나는지
- [ ] 타이머가 도는 중에 프로세스를 죽이거나 재부팅했을 때 이어지거나 정리되는지
- [ ] Android 14에서 울림·타이머·수면 포그라운드 서비스가 막히지 않고 시작되는지
- [ ] 수면 알림의 "기상" 버튼으로 기록이 끝나고 화면에 반영되는지
- [ ] DB 버전 12인 기존 설치 위에 업데이트해도 데이터가 남는지

### 아직 결함인지 모르는 것
- [ ] 타이머 볼륨 0%에서 손잡이와 막대가 회색으로 보이는지. 레이아웃이 네온 블루 틴트를 지정해
      (`app/src/main/res/layout/activity_add_edit_timer.xml:387-389`) 코드에서 바꾼 회색이 덮일 수 있다
- [ ] 타이머가 도는 동안 목록이 매초 깜빡이거나 롱클릭이 끊기는지
- [ ] 타이머 추가·편집 화면을 돌리면 입력한 값이 사라지는지
- [ ] 타이머를 6개 넘게 돌릴 때 알림의 시간이 건너뛰는지, 알림 순서가 유지되는지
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

### 2027-01-01에 고친 것

코드와 단위 테스트로 확인했다. 기기 확인은 위 목록에 남아 있다.

#### 알람

| 문제 | 해결방법 | 위치 | 커밋 |
|---|---|---|---|
| 알람을 끄거나 지워도 그 시각에 울림 | 예약과 취소가 같은 PendingIntent를 쓴다. 울리기 전에 DB에서 꺼짐·삭제를 확인한다 | `utils/NotificationAlarmManager.kt:168-175`, `:224-237`, `services/AlarmRingService.kt:307-325` | `cdb3303`, `e8876ab` |
| 요일을 무시하고, 한 번 울린 뒤 반복이 끊김 | 요일을 반영해 다음 시각을 구하고, 울린 직후 다음 반복을 예약한다 | `utils/NotificationAlarmManager.kt:40-66`, `:111-115`, `receivers/AlarmNotificationReceiver.kt:44-57` | `cdb3303` |
| 재부팅 뒤 알람이 복원되지 않음 | 켜진 알람을 DB에서 읽어 다시 예약한다. 시간대·시각 변경, 앱 업데이트, 권한 허용, 앱을 열 때도 한다 | `receivers/BootReceiver.kt:43-66`, `ui/viewmodels/AlarmViewModel.kt:45-53` | `cdb3303`, `67cfe93` |
| 두 알람이 함께 울리면 하나를 끌 수 없음 | 알림과 PendingIntent의 id가 항목마다 다르다 | `services/AlarmRingService.kt:107-110`, `:387-406` | `e8876ab` |
| "정지" 버튼이 아무것도 끄지 않음 | 버튼을 없앴다. 해제와 스누즈만 남았다 | `ui/activities/AlarmFullScreenActivity.kt:220-228` | `e8876ab` |
| 기본음이 아닌 소리를 고르면 무음 | 재생에 실패하면 기본 알람음, 알림음, 벨소리, 진동 차례로 넘어간다 (고른 소리가 반영되지 않는 문제는 7번) | `services/AlarmRingService.kt:489-546` | `e8876ab` |
| 울리는 동안 프로세스를 붙잡는 장치가 없고 알림에 해제 버튼이 없음 | 포그라운드 서비스가 울림을 맡고, 알림에 해제·스누즈 버튼이 있다. 울리는 중에 앱을 열면 해제 화면으로 간다 | `services/AlarmRingService.kt`, `ui/activities/MainActivity.kt:151-155` | `e8876ab` |
| 스누즈한 "한 번만" 알람이 해제해도 안 꺼지고, 스누즈 예약이 취소되지 않음 | 스누즈도 원래 알람 id로 울리고, 알람을 취소할 때 스누즈 예약도 취소한다 | `utils/NotificationAlarmManager.kt:168-216` | `cdb3303` |
| 알림 채널의 소리·진동이 앱 소리와 겹침 | 소리·진동이 없는 새 채널을 쓰고 옛 채널은 지운다 | `utils/NotificationAlarmManager.kt:243-264` | `e8876ab` |
| 목록을 그릴 때마다 알람을 다시 켬 | 값을 넣는 동안 스위치 리스너를 뗀다 | `ui/adapters/AlarmAdapter.kt:53-61` | `cdb3303` |
| 쓰이지 않는 옛 알람 경로가 외부에 열려 있음 | `AlarmScheduler`, `AlarmReceiver`, `AlarmService`를 지웠다 | 삭제 | `cdb3303`, `e8876ab` |

#### 타이머

| 문제 | 해결방법 | 위치 | 커밋 |
|---|---|---|---|
| 프로세스가 죽으면 타이머가 "실행 중"으로 굳음 | 끝나는 시각을 따로 저장하고, 앱 시작·재부팅·타이머 화면을 열 때 상태를 맞춘다 | `utils/TimerEndStore.kt`, `services/TimerForegroundService.kt:101-112`, `:240-324` | `beb0ed3` |
| 화면이 꺼진 동안 종료가 늦음 | 끝나는 시각에 정확한 알람을 건다 | `receivers/TimerAlarmReceiver.kt:44-74` | `beb0ed3` |
| 타이머별 소리·볼륨·진동이 종료 때 쓰이지 않음 | 울림 서비스가 타이머에 저장된 값을 읽어 울린다 | `services/AlarmRingService.kt:340-362` | `e8876ab` |
| 종료 알림이 타이머를 구분하지 않음 | 알림 id가 타이머마다 다르다 | `services/AlarmRingService.kt:107-110` | `e8876ab` |
| 실행 중 타이머를 지워도 계속 돌고 울림 | 지울 때 카운트다운, 알림, 종료 알람을 함께 없앤다 | `ui/viewmodels/CustomTimerViewModel.kt:257-271`, `services/TimerForegroundService.kt:204-210` | `beb0ed3` |

#### 수면·리포트·데이터·빌드

| 문제 | 해결방법 | 위치 | 커밋 |
|---|---|---|---|
| 꺼졌다고 적힌 코골이 감지가 실제로는 켜져 있었음 | 감지를 켜지 않고 시작한다. 마이크 권한도 요청하지 않는다 | `ui/viewmodels/SleepViewModel.kt:96-101`, `utils/PermissionManager.kt:125` | `1cbca38` |
| 수면 알림의 "기상" 버튼이 기록을 끝내지 않음 | 서비스가 DB 기록을 끝낸다. 앱 버튼과 겹쳐도 한 번만 반영된다 | `services/SleepTrackingService.kt:180-199`, `data/dao/SleepRecordDao.kt:57-58` | `1cbca38` |
| 자정 전에 잠들면 "오늘 수면"이 안 나옴 | 취침일이 아니라 기상일로 찾는다 | `data/dao/SleepRecordDao.kt:38-39` | `1cbca38` |
| 리포트 수치가 고정값이고 DB에 저장됨 | 수면과 알람 기록에서 그때그때 계산하고, 기록이 없으면 "기록 없음"으로 보인다. 저장하지 않는다 | `data/repositories/ReportRepository.kt:29-44`, `:82-110` | `c59e3be` |
| DB 버전을 올리면 데이터가 모두 지워짐 | 버전 12부터는 마이그레이션이 없으면 지우지 않고 오류를 낸다. 스키마를 `app/schemas`에 남긴다. 버전 1~11에서 올라올 때만 새로 만든다 | `data/database/AlarmDatabase.kt:23-27`, `:42-68` | `6b07a39` |
| 쓰이지 않는 Kotlin DSL 빌드 파일이 함께 있음 | 지우고 Groovy로 통일했다. MPAndroidChart와 JitPack을 Groovy 쪽에 넣었다 | `build.gradle`, `settings.gradle`, `app/build.gradle` | `6b07a39` |
| release 빌드에 서명 설정이 없음 | `keystore.properties`가 있으면 서명한다 | `app/build.gradle:9-26`, `:45-64` | `6b07a39` |
| `gradlew`에 실행 권한이 없음 | 실행 권한을 넣었다 | `gradlew` | `6b07a39` |

### 2025년에 고친 것

#### ✅ "한 번만" 알람 자동 꺼짐 (해결됨)
**해결일**: 2025-09-29, 2027-01-01 보완
**위치**: `services/AlarmRingService.kt:269-287`
**문제**: "한 번만" 알람이 울린 뒤 자동으로 꺼지지 않던 문제
**해결방법**: 해제할 때 `alarm.days == "once"`이면 끈다. 처음 고친 `AlarmService.kt`는 실행되지 않는 코드여서 지웠고, 지금은
스누즈를 거친 뒤 해제해도 꺼진다.

#### ✅ 코골이 감지 (기능 제외)
**결정일**: 2025-09-29, 실제로 꺼진 날 2027-01-01
**결정**: 코골이 감지는 수면 체크에서 제외한다
**현황**: 2025년에는 화면만 숨겨지고 감지와 녹음은 계속 돌았다. 지금은 수면을 시작해도 감지를 켜지 않는다.
`SnoringDetector.kt`와 녹음 화면 코드, `RECORD_AUDIO` 권한 선언은 남아 있다(16번, 26번).

#### ✅ 타이머 볼륨바 색상 표시 오류 (코드 수정됨, 기기 확인 필요)
**해결일**: 2025-09-29
**위치**: `ui/activities/AddEditTimerActivity.kt:328-341`
**문제**: 볼륨 0일 때 네온블루색으로 표시되던 문제
**해결방법**: `updateSeekBarColors()`에서 0이면 회색 drawable을 넣는다. 레이아웃의 틴트가 덮을 수 있어 기기에서 봐야 한다.

#### ✅ 타이머 편집 버그 (해결됨)
**해결일**: 2025-09-10
**위치**: `ui/activities/AddEditTimerActivity.kt:529-551`
**문제**: 편집 시 새 타이머 생성되던 문제
**해결방법**: 같은 ID로 덮어쓴다. 이 방식의 부작용은 12번에 있다.

#### ✅ 타이머 기본값 문제 (해결됨)
**해결일**: 2025-09-10
**위치**: `ui/activities/AddEditTimerActivity.kt:100-129`
**문제**: 기본값을 5분에서 0초로 변경. 0초로는 저장되지 않는다
