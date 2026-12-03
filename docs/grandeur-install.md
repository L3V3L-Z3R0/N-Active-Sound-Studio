# 그랜저용 0.11.0 설치

대상은 **2020년형 더 뉴 그랜저 IGPE 3.0 LPI**입니다. 헤드유닛 품번은 `96560G8JA0`, 소프트웨어는 `IGPE21.KOR.S5W_M.V039.001.260902`입니다. 설치팩에 들어 있는 600개 차종은 앱에서 선택할 수 있는 사운드입니다.

이 버전은 **신규 설치용**입니다. 예전 개인 개발판을 쓰고 있다면 그 설치를 유지하세요. 이번 APK의 배포 인증서가 달라 Android에서 기존 앱 위에 설치할 수 없습니다. 별도 N Performance 앱의 전원 버튼도 두 앱의 서명이 일치해야 작동합니다. N Active Sound Studio 안에서는 자체 전원 버튼을 쓸 수 있습니다.

## USB로 설치

1. PC에서 전체 설치 ZIP을 풉니다. USB 최상위에 `N-Active-Sound-Studio-0.11.0-Grandeur-Nemesis.zip`을 복사합니다.
2. 같은 USB에 `ActiveSound` 폴더를 만들고 압축에서 나온 `packs` 폴더를 통째로 넣습니다. 최종 경로는 `ActiveSound/packs/`입니다.
3. 정차 상태에서 차량에 USB를 연결합니다. 설치되어 있는 NEMESIS Manager에서 이름이 `-Nemesis.zip`으로 끝나는 파일을 선택해 설치합니다.
4. 앱의 **음원 저장소**에서 **USB 저장소**를 선택합니다. 검사가 끝나면 차량을 고르고 **사운드 켜기**를 누릅니다. USB에서 재생하는 동안은 USB를 연결해 두세요.

## 내장 저장소에 설치

USB 포트를 CarPlay에 쓸 때는 내장 저장소가 편합니다. PC에 Python 3.9 이상과 Android SDK Platform-Tools를 준비하세요. [Android Platform-Tools 다운로드](https://developer.android.com/tools/releases/platform-tools)

전체 ZIP을 풀고 그 폴더에서 아래 명령으로 파일을 먼저 검사합니다.

```sh
python3 install_grandeur.py --dry-run
```

차를 주차하고 ASD와 REV를 끈 상태에서 ADB를 연결합니다. 같은 폴더에서 설치를 시작하세요.

```sh
python3 install_grandeur.py
```

Windows에서는 `python3` 대신 `py -3`을 사용합니다. PC에서 adb를 찾지 못하면 `--adb` 뒤에 해당 실행 파일의 전체 경로를 입력하세요.

설치기는 헤드유닛 품번과 펌웨어, 기존 앱의 인증서, 여유 공간을 확인합니다. 두 팩은 `/storage/upgrade/active-sound/packs`에 저장합니다. 처음 설치하려면 이 파티션에 약 3.96 GiB의 여유가 필요합니다. 차량 앱에서 팩 검사가 끝났다는 메시지가 표시되면 앱을 열고 사운드를 켜세요.

## 첫 재생 확인

공회전 중 앱에 실제 RPM이 표시되는지 보고, 낮은 음량에서 사운드를 켜세요. 앱에서 소리를 끄면 합성음도 멈춰야 합니다. 순정 안내 음량은 내비 설정에서, 엔진음과 배기음의 상대적인 크기는 앱에서 조절합니다.

이 빌드는 그랜저의 기록된 입력으로 PC에서 검증했습니다. 새 인증서로 서명한 0.11.0의 실차 설치와 스피커 청취는 아직 확인 전입니다.
