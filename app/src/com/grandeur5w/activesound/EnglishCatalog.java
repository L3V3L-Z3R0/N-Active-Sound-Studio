package com.grandeur5w.activesound;

/** English presentation of catalog fields and engine status; IDs and stored values stay intact. */
final class EnglishCatalog {
    private EnglishCatalog() { }

    static String text(String input) {
        if (input == null || !containsKorean(input)) return input;
        String exact = message(input);
        if (exact != null) return exact;

        // Preserve storage paths as supplied by the system.
        String prefix = "음원팩을 읽을 수 없습니다. ", suffix = " 에 파일을 배치하고 다시 검사하세요.";
        if (input.startsWith(prefix) && input.endsWith(suffix)) {
            String paths = input.substring(prefix.length(), input.length() - suffix.length());
            return "Sound pack not found. Copy it to " + paths.replace(" 또는 ", " or ") + " and check again.";
        }
        prefix = "음원팩 크기가 다릅니다. ";
        suffix = " 파일을 다시 복사하세요.";
        if (input.startsWith(prefix) && input.endsWith(suffix))
            return "Sound pack size mismatch. Copy " + input.substring(prefix.length(), input.length() - suffix.length()) + " again.";

        int colon = input.indexOf(": ");
        if (colon > 0) {
            String title = colonPrefix(input.substring(0, colon));
            if (title != null) return title + ": " + text(input.substring(colon + 2));
        }
        if (input.startsWith("Stock (") && input.endsWith(")"))
            return "Stock (" + text(input.substring(7, input.length() - 1)) + ")";
        if (input.contains("(파일 표기 "))
            return input.replace("(파일 표기 ", "(listed as ");
        if (input.startsWith("약 ")) return "Approx. " + text(input.substring(2));
        int digits = 0;
        while (digits < input.length() && input.charAt(digits) >= '0' && input.charAt(digits) <= '9') digits++;
        if (digits > 0) {
            String n = input.substring(0, digits);
            String tail = input.substring(digits);
            if ("번 프리셋에 저장되었습니다.".equals(tail)) return "Saved to preset " + n + ".";
            if ("번".equals(tail)) return "#" + n;
            if (tail.startsWith("번 ")) return ("#" + n + " " + text(tail.substring(2))).trim();
            if ("단".equals(tail)) return "Gear " + n;
            if (tail.startsWith("로터 로터리")) return n + "-rotor rotary" + text(tail.substring("로터 로터리".length()));
            if (tail.startsWith("개 원본 파일")) return n + ("1".equals(n) ? " source file" : " source files")
                    + text(tail.substring("개 원본 파일".length()));
        }
        int newline = input.indexOf('\n');
        if (newline >= 0) return text(input.substring(0, newline)) + "\n" + text(input.substring(newline + 1));
        int divider = input.indexOf(" · ");
        if (divider >= 0) return text(input.substring(0, divider)) + " · " + text(input.substring(divider + 3));
        return input;
    }

    private static boolean containsKorean(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= '가' && c <= '힣') return true;
        }
        return false;
    }

    private static String colonPrefix(String prefix) {
        switch (prefix) {
        case "수신 중지": return "Input stopped";
        case "RPM 수신 중지": return "RPM input stopped";
        case "화면 자료 누락": return "Missing display file";
        case "지원하지 않는 화면 명령": return "Unsupported display command";
        case "지원하지 않는 음원": return "Unsupported sound";
        case "알 수 없는 조작": return "Unknown action";
        case "심볼릭 링크 또는 별칭 저장소는 지원하지 않습니다": return "Symbolic links and storage aliases are unsupported";
        case "음원팩에 필요한 파일이 없습니다": return "Required sound pack file missing";
        default: return null;
        }
    }

    private static String message(String text) {
        switch (text) {
        // Driving and selector status.
        case "기어 수신 확인 중": return "Waiting for gear data";
        case "기어 확인 중": return "Checking gear";
        case "수동": return "Manual";
        case "실차 수신 중": return "Receiving vehicle data";
        case "연결 종료": return "Disconnected";
        case "외기온 수신 확인 중": return "Waiting for outside temperature";
        case "자동": return "Automatic";
        case "주차": return "Park";
        case "중립": return "Neutral";
        case "후진": return "Reverse";
        case "차량 연결 확인 중": return "Checking vehicle connection";
        case "D · 단수 미확인": return "D · Gear unknown";
        case "이전 수신 작업 정리 중": return "Closing the previous input session";
        case "차량 연결 준비": return "Connecting to vehicle";
        case "차량 연결 프로필·프레임워크 불일치": return "Vehicle profile and system framework do not match";
        case "차량 입력 어댑터 없음": return "No input adapter for this vehicle";
        case "확인 중": return "Checking";
        case "RPM·페달 수신 대기": return "Waiting for RPM and pedal input";
        case "RPM·페달 유효값 대기": return "Waiting for valid RPM and pedal readings";
        case "실차 RPM·페달 수신": return "Receiving vehicle RPM and pedal input";
        case "이전 RPM 읽기 종료 대기": return "Waiting for the previous RPM reader to stop";
        case "이전 차속 읽기 종료 대기": return "Waiting for the previous speed reader to stop";
        case "차속 수신 대기": return "Waiting for vehicle speed";
        case "차속 작업 시작 실패": return "Could not start the speed reader";
        case "차속 캐시 수신": return "Received cached vehicle speed";
        case "미수신": return "No signal";
        case "유지": return "Holding gear";
        case "차량 입력 단절 · 꺼짐": return "Vehicle input lost · Sound off";
        case "차량 신호": return "Vehicle input";
        case "가상 입력": return "Simulated input";
        case "가상": return "Simulated";
        case "오디오 서비스 연결 실패": return "Could not connect to the audio service";
        case "오디오 서비스 연결 중": return "Connecting to the audio service";
        case "오디오 연결 대기": return "Waiting for audio";
        case "오디오 연결 중": return "Connecting audio";
        case "차량 목록 읽기 실패": return "Could not read the vehicle list";
        case "화면 연결 오류": return "Could not connect to the display service";
        // Controller state.
        case "프리셋 데이터 확인 필요": return "Check the saved preset";
        case "프리셋 번호 오류": return "Invalid preset number";
        case "프리셋 선택 저장 실패": return "Could not save the selected preset";
        case "프리셋 저장 실패": return "Could not save the preset";
        case "REV Brake · 가상 감속": return "REV Brake · Simulated deceleration";
        case "REV · 가상 감속": return "REV · Coasting";
        case "REV · 가속 60% · 자동 변속": return "REV · 60% throttle · Automatic shifts";
        case "REV · 정차 신호 확인 중 · 가속 해제": return "REV · Checking vehicle standstill · Throttle released";
        case "REV 모드 · 공회전": return "REV mode · Idling";
        case "REV 모드 꺼짐": return "REV mode off";
        case "REV 모드 종료 · 차량 이동 또는 주행 기어": return "REV mode ended · Vehicle moving or drive gear selected";
        case "REV 모드 준비": return "Preparing REV mode";
        case "REV 모드는 정차·P/N에서 사용할 수 있습니다": return "REV mode is available when stopped in P or N";
        case "REV 모드를 먼저 켜세요": return "Turn REV mode on first";
        case "REV 변속 중": return "REV shifting";
        case "REV 자동 변속": return "REV automatic shift";
        case "REV 전체 음원 준비 중": return "Loading REV sounds";
        case "REV 종료": return "REV ended";
        case "REV 준비 · 이전 출력 종료": return "Preparing REV · Closing previous output";
        case "REV는 정차·P/N에서 사용할 수 있습니다": return "REV is available when stopped in P or N";
        case "개별 미리듣기 · 3초": return "Individual preview · 3 seconds";
        case "기본 연결": return "Stock source";
        case "기본 음원 없음": return "No stock sample";
        case "꺼짐": return "Off";
        case "꺼짐 · 차량과 사운드를 선택하세요": return "Off · Select a vehicle and sound";
        case "꺼짐 · 켜기 버튼으로 시작하세요": return "Off · Tap Sound on to start";
        case "라이브러리 준비 중": return "Loading the library";
        case "미리듣기 종료": return "Preview ended";
        case "브랜드 범위 밖 차량": return "Vehicle outside the available brands";
        case "사운드 구성 준비": return "Loading the sound configuration";
        case "사운드와 REV를 끄고 음원 확인이 끝난 뒤 저장해 주세요": return "Turn off sound and REV, then save after the sound check finishes.";
        case "선택한 전체 음원 준비 상태가 다릅니다": return "Prepared audio no longer matches the selection";
        case "설치 음원팩 검사 · 꺼짐": return "Verifying installed sound pack · Sound off";
        case "시동 음원 준비 중 · 꺼짐": return "Loading sounds at startup · Sound off";
        case "앱 카탈로그 준비 실패": return "Could not load the catalog";
        case "음원 미확보": return "Sample unavailable";
        case "음원 자료 연결을 확인하세요": return "Check the sound pack connection";
        case "음원 준비 메모리 부족 · 다시 시도하세요": return "Out of memory while loading sounds · Try again";
        case "음원 준비 시간 초과 · 사운드를 다시 켜세요": return "Sound loading timed out · Turn sound on again";
        case "음원 준비 완료 · 꺼짐": return "Sounds ready · Sound off";
        case "음원 준비 중 · 조작 가능": return "Loading sounds · Controls available";
        case "음원 준비 후 재생": return "Playback will start when sounds are ready";
        case "음원 준비가 끝난 뒤 눌러주세요": return "Wait for the sounds to load";
        case "음원팩 검사 · 꺼짐": return "Checking sound pack · Sound off";
        case "음원팩 검사 실패": return "Sound pack check failed";
        case "음원팩 검사 중": return "Checking sound pack";
        case "음원팩 확인 후 재생": return "Playback will start after the sound pack check";
        case "이 차량의 연결 프로필을 준비 중입니다. 저장소에서 호환 정보를 저장해 주세요": return "A connection profile for this vehicle is in development. Save its compatibility report from Sound storage.";
        case "이미 음원팩 검사 중입니다": return "Sound pack check already in progress";
        case "이전 출력 정리 중": return "Closing previous output";
        case "이전 출력 정리 중 · 다시 선택하세요": return "Closing previous output · Select again";
        case "이전 출력 정리 확인 필요": return "Previous audio output has not finished closing";
        case "자유 조합 · 가상 연출": return "Custom mix · Simulated effect";
        case "재생 중": return "Playing";
        case "저장된 음원 · 사용자 선택": return "Saved sample · User selection";
        case "저장소 변경 · 꺼짐": return "Storage changed · Sound off";
        case "전원 OFF 또는 미리듣기 종료 요청": return "Sound off or preview stop requested";
        case "조절 범위 오류": return "Value outside the supported range";
        case "지원하지 않는 연결 구성": return "Unsupported sound configuration";
        case "차량 변경": return "Vehicle changed";
        case "차량 연결·출력 준비 중": return "Preparing vehicle input and audio output";
        case "차량 입력 재생으로 복귀": return "Resuming playback with vehicle input";
        case "차량의 순정 프레임워크 확인 실패": return "Could not verify the vehicle's factory framework";
        case "채널 오류": return "Invalid channel";
        case "청취 시점 오류": return "Invalid listening position";
        case "초기화 저장 실패": return "Could not save the reset settings";
        case "출력 정리 중": return "Closing audio output";
        case "프로필 오류": return "Invalid profile";
        case "프리셋 불러오는 중": return "Loading preset";
        case "프리셋 차량을 찾을 수 없습니다": return "Vehicle saved in this preset could not be found";
        case "현재 차량에서 지원하지 않는 음원": return "Sound unavailable for this vehicle";
        case "현재 차량에서 지원하지 않는 효과 음원": return "Effect sample unavailable for this vehicle";
        case "호환 정보 저장 중": return "Saving compatibility report";
        case "호환 정보 저장이 끝난 뒤 사운드를 켜주세요": return "Wait for the compatibility report to save before turning on sound.";
        case "확보 연결 없음": return "No linked source";
        case "확보된 연결 음원이 없습니다": return "No linked sound source available";
        case "효과 ID 오류": return "Invalid effect ID";
        case "효과 오류": return "Invalid effect";
        case "BUSY: 이전 출력 정리가 끝나지 않았습니다": return "Busy: previous audio output is still closing";
        case "ASD 출력 경로 정리 대기 · 확인 후 재개": return "Waiting for the active sound output to close · Playback will resume";
        case "AudioTrack 초기화 실패": return "AudioTrack initialization failed";
        case "PCM 형식 미지원": return "Unsupported PCM format";
        case "길안내 대기 · 안내 종료 후 재개": return "Paused for navigation guidance · Resumes afterward";
        case "미리듣기 완료": return "Preview finished";
        case "수동 청취 시험": return "Manual listening test";
        case "순정 우선 오디오 해제 · 재생 재개": return "Factory audio priority released · Resuming playback";
        case "오디오 상태 재확인 · 확인 후 자동 재개": return "Checking audio status · Playback will resume automatically";
        case "우선 오디오 감지 · 미리듣기 종료": return "Priority audio detected · Preview ended";
        case "음원 없음": return "No sound source";
        case "이전 경로 반환 확인 필요": return "Previous audio route has not been released";
        case "차량 데이터 연결 준비 중 · 잠시 후 다시 켜세요": return "Connecting to vehicle data · Turn sound on again shortly";
        case "차량 연결 프로필을 확인해 주세요": return "Check the vehicle connection profile";
        case "차량 입력 연동": return "Linked to vehicle input";
        case "출력 정체 반복 · 꺼짐": return "Repeated output stalls · Sound off";
        case "출력 종료": return "Output stopped";
        case "출력 종료 · 경로 반환 확인 필요": return "Output stopped · Check that the audio route was released";
        case "출력 종료 요청": return "Output stop requested";
        case "통화·음성인식 대기 · 종료 후 재개": return "Paused for call or voice control · Resumes afterward";
        case "오디오 상태 재확인 중": return "Checking audio status";
        case "오디오 상태 확인 지연 · 재확인 중": return "Audio status check delayed · Retrying";
        case "ASD 제어 공급 지연 · 사운드를 다시 켜세요": return "Sound control update delayed · Turn sound on again";
        case "미리들을 주음원을 먼저 선택하세요": return "Select a main sound to preview";
        case "미리들을 효과 음원을 먼저 선택하세요": return "Select an effect sound to preview";
        case "실내음 기본 설정 저장 실패": return "Could not save the interior sound default";
        case "실내음 설정 완료 기록 실패": return "Could not record the interior sound setting";
        // Catalog, numbered options and specifications.
        case "기본": return "Default";
        case "원형": return "Default";
        case "사운드 타입 01": return "Sound Type 01";
        case "사운드 타입 02": return "Sound Type 02";
        case "479.874 기본 구성": return "Default configuration";
        case "원형 · 사운드 타입 01 빈 구성의 명시적 대안": return "Default alternative when Sound Type 01 has no samples";
        case "차량 XML·업그레이드 설정에 연결된 음원": return "Linked to this vehicle's configuration and upgrades";
        case "XML 자산 연결": return "Linked in the vehicle configuration";
        case "미지원·None": return "Unavailable";
        case "Backfire 테이블 공유·로컬 트리거": return "Uses backfire samples with a separate trigger";
        case "업그레이드 테이블 연결": return "Linked to the upgrade configuration";
        case "명시된 Burbles 또는 Backfire 공유": return "Uses assigned burble or shared backfire samples";
        case "명시적 팝 연결 없음": return "No pop sample assigned";
        case "제공 XML의 직접 값·프로필 테이블에서 연결한 로컬 자산": return "Local sample linked by vehicle and profile data";
        case "명시적 연결 없음·None·미지원 ordinary 루프 또는 뱅크 부재": return "No linked sample, supported loop or sound bank";
        case "AntiLag 속성이 Backfire 테이블을 공유; 트리거는 로컬 시연 규칙": return "Anti-lag shares the backfire sample bank and uses a separate simulated trigger";
        case "원본 업그레이드 테이블 연결; 실제 차량 과급기 장착 여부를 뜻하지 않음": return "Assigned by the upgrade configuration. The vehicle's installed equipment may differ.";
        case "별도 Burbles 뱅크 없이 Backfire 자산을 공유하는 로컬 시연": return "Simulated burbles use the shared backfire sample bank";
        case "자연흡기": return "Naturally aspirated";
        case "트윈터보": return "Twin-turbo";
        case "터보": return "Turbocharged";
        case "슈퍼차저": return "Supercharged";
        case "원심식 슈퍼차저": return "Centrifugally supercharged";
        case "터보 디젤": return "Turbodiesel";
        case "전기 모터": return "Electric motor";
        case "과급기 없음": return "No forced induction";
        case "과급기 미확인": return "Induction unknown";
        case "배기량 해당 없음": return "No engine displacement";
        case "배기량 미확인": return "Displacement unknown";
        case "토크 미확인": return "Torque unknown";
        case "마력 미확인": return "Power unknown";
        case "엔진 사양 미확인": return "Engine specifications unavailable";
        case "엔진 · 과급기 · 배기량 미확인": return "Engine type, induction and displacement unknown";
        case "제원 미확인": return "Specifications unavailable";
        case "5세대 MT/Type SH 참고": return "Based on the fifth-generation manual Type SH";
        case "DeBerti 개조형; 확인되지 않은 토크는 순정 Mustang 값으로 대체하지 않음": return "DeBerti conversion. Torque for this build is unavailable.";
        case "구동 사양 미확정": return "Drivetrain specification unconfirmed";
        case "동시기 4L V12 계열 배기량 참고; 개별 출력·토크 미확인": return "Displacement based on the contemporary 4L V12 family. Power and torque are unconfirmed.";
        case "랠리 개별 차량 출력·토크 미확인": return "Power and torque for this rally car are unconfirmed";
        case "배기량은 공식 5.2L 표기의 환산값": return "Displacement converted from the official 5.2 L figure";
        case "배기량은 공식 7.0L 표기의 환산값": return "Displacement converted from the official 7.0 L figure";
        case "복원 경기차 제원 참고; 원본 1983 개별 차량의 튜닝 수치 인증 아님": return "Based on the restored race car; the original 1983 tuning figures are unconfirmed";
        case "추출 차량은 내연기관형; 신형 전기 GTS와 구분": return "This specification is for the combustion-engine GTS";
        case "리미터": return "Rev limiter";
        case "백파이어음": return "Backfire";
        case "변속기 와인음": return "Transmission whine";
        case "변속음 · 크랙": return "Shift crack";
        case "블로오프음": return "Blow-off valve";
        case "슈퍼차저 회전음": return "Supercharger whine";
        case "안티랙": return "Anti-lag";
        case "전기차 모터·감속·후진": return "EV motor, deceleration and reverse";
        case "터보 회전음": return "Turbo spool";
        case "팝앤뱅·감속 버블링": return "Pops and overrun burbles";
        // Storage, data and diagnostics.
        case "지원하지 않는 카탈로그 이전 형식": return "Unsupported catalog migration format";
        case "카탈로그 이전 순서 오류": return "Invalid catalog migration order";
        case "카탈로그 이전 표 형식 오류": return "Invalid catalog migration table";
        case "화면 자료 SHA-256 불일치": return "Display data checksum mismatch";
        case "화면 자료 ZIP 형식 오류": return "Invalid display data archive";
        case "화면 자료 개수 불일치": return "Display data file count mismatch";
        case "화면 자료 경로 오류": return "Invalid display data path";
        case "화면 자료 명세 오류": return "Invalid display data manifest";
        case "화면 자료 연결이 바뀌었습니다. 저장소를 연결하고 앱을 다시 열어주세요.": return "Display data has changed. Reconnect the storage device and reopen the app.";
        case "화면·차종 자료가 없습니다. 설치 명령으로 자료를 복사한 뒤 앱을 다시 열어주세요.": return "Display and vehicle data is missing. Copy the data with the installer and reopen the app.";
        case "그레인 경계 오류": return "Invalid grain boundaries";
        case "그레인 순서 오류": return "Invalid grain order";
        case "루프 경계 오류": return "Invalid loop boundaries";
        case "선택 PCM 상한 초과": return "Selected PCM data exceeds the size limit";
        case "선택 음원의 PCM 메모리 상한 초과": return "Selected audio exceeds the PCM memory limit";
        case "음원 SHA 불일치": return "Audio checksum mismatch";
        case "음원 SHA 불일치 · 팩을 다시 복사하고 검사하세요": return "Audio checksum mismatch · Copy the pack again and verify it";
        case "음원 설정 ID 불일치": return "Sound configuration ID mismatch";
        case "음원 설정 SHA 불일치": return "Sound configuration checksum mismatch";
        case "음원 설정 경로 오류": return "Invalid sound configuration path";
        case "음원 준비 취소": return "Sound loading canceled";
        case "음원팩 무결성 오류": return "Sound pack integrity check failed";
        case "지원하지 않는 효과 음원": return "Unsupported effect sample";
        case "카탈로그 SHA 길이 오류": return "Invalid catalog checksum length";
        case "카탈로그 SHA 형식 오류": return "Invalid catalog checksum format";
        case "카탈로그 연결 개수 불일치": return "Catalog reference count mismatch";
        case "카탈로그 음원 연결 누락": return "Missing catalog sound reference";
        case "변속 규칙 형식 확인 필요": return "Check the shift rule format";
        case "변속 설정 형식 확인 필요": return "Check the shift settings format";
        case "이전 변속 규칙 형식 확인 필요": return "Check the legacy shift rule format";
        case "이전 변속 규칙이 중복됩니다": return "Duplicate legacy shift rules";
        case "이전 변속 설정 형식 확인 필요": return "Check the legacy shift settings format";
        case "이전 변속 설정이 중복됩니다": return "Duplicate legacy shift settings";
        case "이전 음원 번호가 중복됩니다": return "Duplicate legacy sound numbers";
        case "이전 프로필 연결이 중복됩니다 · 저장 자료 확인 필요": return "Multiple legacy profiles match · Check the saved settings";
        case "이전 프로필 초기화 상태가 중복됩니다": return "Duplicate legacy profile reset flags";
        case "저장된 프로필 형식 확인 필요": return "Check the saved profile format";
        case "Stock 검토 구성 서명 오류": return "Invalid stock configuration signature";
        case "Stock 검토 대상 구성 없음": return "Stock configuration unavailable";
        case "Stock 검토 음원 없음": return "Stock sound unavailable";
        case "Stock 검토 자료 크기 오류": return "Invalid stock configuration size";
        case "Stock 검토 자료 형식 오류": return "Invalid stock configuration format";
        case "Stock 검토 효과 오류": return "Invalid stock effect definition";
        case "Stock 구성 ID 오류": return "Invalid stock configuration ID";
        case "Stock 회전음 연결 오류": return "Invalid stock whine source";
        case "Stock 효과 길이 오류": return "Invalid stock effect length";
        case "Stock 효과음 연결 오류": return "Invalid stock effect source";
        case "USB 저장소": return "USB storage";
        case "내장 대용량 저장소": return "Internal storage";
        case "검사 중 음원팩 연결이 바뀌었습니다. 다시 검사하세요.": return "The sound pack changed during verification. Check it again.";
        case "메타데이터 길이 불일치": return "Metadata length mismatch";
        case "선택한 저장소를 검사하세요": return "Verify the selected storage location";
        case "앱에서 전체 SHA-256 검증 완료": return "Full SHA-256 verified by the app";
        case "음원 경로 오류": return "Invalid audio path";
        case "음원 파일 길이 불일치": return "Audio file size mismatch";
        case "음원팩 SHA-256 불일치. 해당 버전의 팩을 다시 복사하세요.": return "Sound pack checksum mismatch. Copy the pack for this version again.";
        case "음원팩 내부 형식 오류": return "Invalid sound pack structure";
        case "음원팩 메타데이터 누락/크기 오류": return "Sound pack metadata missing or invalid";
        case "음원팩 명세 오류": return "Invalid sound pack manifest";
        case "음원팩 버전 불일치": return "Sound pack version mismatch";
        case "음원팩 사용 불가": return "Sound pack unavailable";
        case "음원팩 연결 확인 필요": return "Check sound pack connection";
        case "음원팩 연결이 끊기거나 파일이 바뀌었습니다. 저장소를 연결하고 다시 검사하세요.": return "Sound pack disconnected or changed. Reconnect the storage device and verify again.";
        case "음원팩 원본 크기 불일치": return "Sound pack source size mismatch";
        case "음원팩 인덱스 SHA 불일치": return "Sound pack index checksum mismatch";
        case "음원팩 인덱스 개수 오류": return "Invalid sound pack index count";
        case "음원팩 인덱스 항목 불일치": return "Sound pack index entry mismatch";
        case "음원팩 읽기 실패": return "Could not read the sound pack";
        case "음원팩 준비됨": return "Sound pack ready";
        case "음원팩 크기가 다릅니다.": return "Sound pack size mismatch.";
        case "음원팩 파일 수 불일치": return "Sound pack file count mismatch";
        case "음원팩 확인 필요": return "Sound pack verification required";
        case "이전 전체 검증과 파일 상태 일치": return "Matches the previously verified file";
        case "자동 검색": return "Auto-detect";
        case "저장소 선택 변경으로 검사 취소됨": return "Verification canceled after storage selection changed";
        case "저장소 선택 오류": return "Invalid storage selection";
        case "저장소를 연결한 뒤 다시 검사하세요": return "Connect storage and verify again";
        case "지원하지 않는 저장소": return "Unsupported storage";
        case "파일을 읽고 있습니다. 검사 후 자동 재생하지 않습니다.": return "Reading files. You can start playback after verification.";
        case "검사 토큰 내용이 다릅니다": return "Verification token mismatch";
        case "검사 파일 경로가 다릅니다": return "Invalid verification file path";
        case "설치 저장소 디렉터리가 없습니다": return "Installation storage directory missing";
        case "앱 UID에서 검사 파일을 읽을 수 없습니다": return "The app cannot read the verification file";
        case "음원 준비 서비스 시작 실패": return "Could not start the sound loading service";
        case "호환 정보 저장 완료": return "Compatibility report saved";
        case "오디오 상태 재확인": return "Checking audio status";
        case "차속 미수신": return "Vehicle speed unavailable";
        case "라이브러리 확인 대기": return "Waiting for a library check";
        case "호환 정보 저장 실패": return "Could not save compatibility report";
        case "음원 준비 실패": return "Could not load sounds";
        case "음원팩 준비 실패": return "Could not load sound pack";
        case "전원 변경 실패": return "Could not change power state";
        case "출력 오류": return "Audio output error";
        case "처리 실패": return "Request failed";
        case "효과 준비 실패": return "Could not load effect";
        case "네이티브 재생 엔진 준비 실패": return "Could not start the native audio engine";
        case "음원 준비 요청": return "Sound loading requested";
        case "저장된 선택": return "Saved selection";
        case "확인 필요": return "Check required";
        default: return null;
        }
    }
}
