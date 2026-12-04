# 그랜저용 0.11.0 설치

대상은 **2020년형 더 뉴 그랜저 IGPE 3.0 LPI**입니다. 헤드유닛 품번은 `96560G8JA0`, 소프트웨어는 `IGPE21.KOR.S5W_M.V039.001.260902`입니다. 설치팩에 들어 있는 600개 차종은 앱에서 선택할 수 있는 사운드입니다.

이 버전은 **신규 설치용**입니다. 예전 개인 개발판을 쓰고 있다면 그 설치를 유지하세요. 이번 APK의 배포 인증서가 달라 Android에서 기존 앱 위에 설치할 수 없습니다. 별도 N Performance Dash 앱의 전원 버튼도 두 앱의 서명이 일치해야 작동합니다. N Active Sound Studio 안에서는 자체 전원 버튼을 쓸 수 있습니다.

## PC에서 ADB로 설치하기

[한국어 릴리스](https://github.com/L3V3L-Z3R0/N-Active-Sound-Studio/releases/tag/v0.11.0)의 **Assets**에서 `N-Active-Sound-Studio-0.11.0-Grandeur-Full.zip`을 받으세요. 영문판은 [영문 설치 안내](grandeur-install.en.md)를 참고하세요.

앱과 두 데이터팩을 헤드유닛에 설치합니다. 설치가 끝나면 PC 연결을 해제하고 같은 포트에 CarPlay를 연결할 수 있습니다. PC에 Python 3.9 이상과 Android SDK Platform-Tools를 준비하세요. [Android Platform-Tools 다운로드](https://developer.android.com/tools/releases/platform-tools)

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
