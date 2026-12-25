# 엔진 호환성 검사

공식 26.0.2 API로 애드온 두 개와 구동용 Bukkit 플러그인을 **한 번만** 컴파일합니다. 더미 플레이어 두 명을 생성하고 검사 후 서버를 종료하므로 별도 테스트 월드에서만 실행합니다.

## 준비

저장소 루트에서 다음을 실행합니다. 첫 번째 검사는 JAR의 클래스 파일을 Python 3.9 이상으로 읽습니다. 공개·보호 API와 런타임 어노테이션이 있는 비공개 멤버까지 비교하고, 추가된 API는 별도로 표시합니다.

```sh
python3 tools/check-engine-abi.py /path/to/AbilityWar-26.0.2.jar /path/to/candidate.jar
JAVA_HOME=/path/to/jdk21 bash modules/Jar/integration-test/engine/build.sh \
    /path/to/bukkit-1.15.2.jar /path/to/AbilityWar-26.0.2.jar
```

두 서버의 설정, 초기 월드와 구동기 버전을 맞추고, 양쪽에 같은 검사 JAR을 복사합니다. `modules/Jar/target/engine-integration-test`에서 `EngineSmoke.jar`는 `plugins`에, `addons` 안의 두 파일은 `plugins/AbilityWar/Addon`에 넣습니다. 각 서버의 `plugins/AbilityWar.jar`에는 공식판과 후보판을 하나씩 배치합니다. 기본 설정으로 실행하며 다른 플러그인과 애드온은 제외합니다.

## 실행과 판정

각 서버에 맞는 Java 버전으로 실행합니다. 예를 들어 Paper 1.12.2는 Java 8, Paper 26.3은 Java 25를 사용합니다.

```sh
java -Dabilitywar.gameplaySmoke=true -jar paper.jar nogui > server.log 2>&1
grep 'ENGINE RESULT failed=0' server.log
sed -n 's/^.*ENGINE TRACE /ENGINE TRACE /p' server.log > trace.txt
```

양쪽 로그의 성공 문구를 확인하고 `diff -u baseline/trace.txt candidate/trace.txt`로 두 경기의 결과를 비교합니다. 각 행의 ready, start, end 뒤에는 게임 진행 여부, 현재 게임 참조 일치 여부, 시작 여부, 준비 시점과 동일한 순서의 참가자 수가 나옵니다.

- EngineHooks가 준비 이벤트에서 모듈을 등록하고 역순 타이머를 시작합니다. EngineChecks는 이 모듈을 타입으로 조회합니다. 각 애드온은 서로 다른 로더로 상대 애드온의 타입을 참조하며, 자기 JAR의 `addon.yml`을 읽습니다.
- EngineChecks는 능력 등록과 추첨 목록 등록을 분리합니다. 등록한 모드를 이름으로 조회하고 두 번 실행합니다. 직접 발생시킨 크레딧 이벤트로 상위 클래스의 비공개 구독과 다른 애드온의 크레딧 추가를 확인합니다.
- 실행 중인 타이머의 기존 조회 결과에 일시정지와 재개가 반영되는지 확인합니다. 쿨타임은 중첩 타입으로 찾아 정상 중지하고, 게임 종료 시 능력 타이머의 무음 종료와 모듈·이벤트 정리를 검사합니다.
- 타이머 두 개 사이에 다른 플러그인의 Bukkit 작업을 예약합니다. 첫 호출부터 월드의 전체 시간을 기준으로 0·2·4틱에 관찰자, 정방향 타이머, 외부 작업, 역방향 타이머가 순서대로 실행되고 6틱에 종료되는지 검사합니다.
- 커스텀 엔티티의 음수 좌표 변환, 청크 해시 충돌, 조회 목록의 복사 여부를 확인합니다. 월드가 둘 이상이면 같은 청크 좌표의 다른 월드에서도 조회합니다. 이동 전후의 위치, 이벤트 안에서 조회한 청크, 콜백 도중의 리스너 교체, 리스너가 없을 때 재정의한 위치 조회와 복제 호출도 검사합니다.

이 검사는 애드온이 사용하는 일부 API 호출을 재현합니다. 외부 배포 애드온 자체의 실행, 화면 출력과 클라이언트 성능은 별도 검증 대상입니다.
