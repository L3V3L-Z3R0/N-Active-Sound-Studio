# 다른 차량 지원하기

자기 차량용 버전은 이 저장소를 포크해 독립적으로 개발할 수 있습니다. 공식 앱에 포함하고 싶은 변경만 원본 저장소의 `main`을 대상으로 Pull Request(PR)를 열어 주세요. 프로젝트 소유자가 코드와 검증 결과를 직접 확인하고 병합 여부를 결정합니다.

## 1. 대상 차량과 헤드유닛 식별하기

앱의 저장소 화면에서 **차량 호환 정보 저장**을 누르고 차종·연식·구동 방식·헤드유닛 품번·펌웨어를 대조합니다. 호환 보고서는 장치 식별을 위한 자료입니다. RPM이나 기어가 실제로 수신되는지는 별도로 확인합니다. 같은 헤드유닛과 소프트웨어를 ICE·EV·HEV가 공유하는 경우도 고려해 주세요. 관측한 정보로 사양을 구분할 수 없다면 개발 중인 프로필을 공식 지원 목록에 넣기 전에 구분 방법을 먼저 설명해 주세요.

## 2. 차량 프로필과 입력 구현하기

설치할 차량 하나의 예시는 [GrandeurIgpeV039.java](app/src/com/grandeur5w/activesound/GrandeurIgpeV039.java)입니다. 사운드 선택 화면에서 고르는 차량은 재생할 음색을 정합니다. 새 설치 차량 지원에는 아래 코드가 쓰입니다.

| 추가할 내용 | 구현 위치 |
| --- | --- |
| 제품·펌웨어 식별값, Android API, 순정 파일 검증값, 구동 방식, 실제·가상 전진 단수, 입력·출력·성능 설정 | 대상 차량용 프로필 파일. 기본 형식은 [VehiclePlatforms.Platform](app/src/com/grandeur5w/activesound/VehiclePlatforms.java)에 정의돼 있습니다. |
| 주행 데이터 수신 및 단위 변환 | [VehicleInputSource.Factory](app/src/com/grandeur5w/activesound/VehicleInputSource.java)와 세션별 `VehicleInputSource`를 구현합니다. 그랜저 수신 방식은 [GrandeurV039Input.java](app/src/com/grandeur5w/activesound/GrandeurV039Input.java)에서 볼 수 있습니다. |
| 스피커 출력과 순정 오디오 우선순위 | [VehicleAudioOutput](app/src/com/grandeur5w/activesound/VehicleAudioOutput.java)에서 PCM 스트림과 [VehicleAudioRoute](app/src/com/grandeur5w/activesound/VehicleAudioRoute.java)를 함께 지정합니다. 기존 경로를 공유할 때도 해당 차량에서 열기·종료·복구를 확인합니다. |
| 실행 환경의 성능 설정 | [VehiclePerformance](app/src/com/grandeur5w/activesound/VehiclePerformance.java)의 `STANDARD`를 선택할 수 있습니다. 그랜저는 별도 검증된 스케줄링 정책을 사용합니다. |

입력 팩터리의 생성자는 설정만 보관합니다. 차량과 프레임워크 검증이 끝나면 `VehicleReader`가 해당 팩터리의 `create()`와 입력 소스의 `read()`를 호출합니다. 연결 종료 시 `close()`는 여러 번 호출되어도 자원을 정상적으로 반환해야 합니다. 포크에서 대상 프로필을 시험하려면 [VehiclePlatforms.APPROVED](app/src/com/grandeur5w/activesound/VehiclePlatforms.java)에 그랜저 항목과 새 항목을 함께 등록하세요. 한 기기가 여러 항목에 일치하면 앱은 사용할 프로필을 선택하지 않습니다.

## 3. 구동 방식에 맞는 신호 연결하기

| 구동 방식 | 입력과 재생 기준 |
| --- | --- |
| 내연기관차(ICE) | 실제 RPM, 페달, 차속, 셀렉터, 체결 단수, 브레이크에서 읽을 수 있는 항목을 연결합니다. D 위치와 실제 체결 단수를 구분합니다. |
| 전기차(EV) | 차속·페달로 사운드용 RPM을 계산할 수 있습니다. 예를 들어 실제 다단 변속 신호가 없는 차량에 가상 6단을 구현하면 실제 단수는 0, 가상 단수는 6으로 지정합니다. |
| 하이브리드차(HEV) | 엔진 주행에서 실측 RPM을, 전기 주행에서 모델값을 사용한다면 출처를 `mixed`로 지정합니다. 엔진 정지로 들어온 유효한 0과 입력이 끊긴 상태를 구분하고 두 주행 모드 사이의 전환을 확인합니다. |

사운드용 RPM·페달은 [SignalState.observeDrive](app/src/com/grandeur5w/activesound/SignalState.java)에 전달합니다. 페달 기준은 0~100%이고 시각 기준은 `elapsedRealtimeNanos()`입니다. 계산값에는 모델에 필요한 신호 중 가장 오래된 수신 시각을 사용합니다. 0.11.0의 재생 준비 범위는 450~8,000 RPM입니다. 정지한 엔진의 실측값 0을 보존하고, 전기 주행 사운드를 낼 때 쓸 모델 RPM은 따로 계산하세요. 수신이 끊겼을 때는 재연결 전에 `reader.inputGap()`에 끊긴 시각을 전달합니다.

차속(km/h), 브레이크 압력(bar), 셀렉터, 실제 단수 및 가상 단수는 [LiveModel](app/src/com/grandeur5w/activesound/LiveModel.java)에서 관리합니다. 기어 정보가 없으면 `unavailable`로 선언합니다. 가상 변속은 `modeledGear()`, 실제 체결 단수는 `current()`로 전달합니다. [차종별 테스트 예제](tests/VehicleProfileChecks.java)에서 실제 6단과 가상 6단이 어떻게 기록되는지 비교할 수 있습니다.

## 4. 테스트하고 변경 제안하기

[README의 빌드 환경](README.md#소스에서-빌드하기)을 준비한 뒤 포크의 프로젝트 폴더에서 실행합니다.

```sh
python3 tests/check_runtime.py
python3 -m unittest discover -s demo
python3 build.py
```

새 프로필이 자기 차량·펌웨어에만 일치하는 테스트와 대표 입력으로 예상한 RPM·기어가 나오는 테스트를 추가해 주세요. 실차에서는 입력과 계기판 표시의 대응, ASD 재생과 종료, 순정 오디오 복귀를 확인합니다. EV·HEV에서는 적용한 가상 변속이나 전기↔엔진 주행 전환도 기록해 주세요. 확인한 항목과 아직 시험할 수 없었던 항목을 나누어 알려주면 실차 결과를 해석하기 쉽습니다.

공식 반영을 원할 때 [PR 양식](pull_request_template.md)에 차종·펌웨어, 변경 파일, 실행한 테스트와 실차 관찰 결과를 적어 주세요. 원본 펌웨어, 차량 식별번호(VIN)나 개인 이동 경로를 첨부할 필요는 없습니다.
