# 능력 등록과 생명주기 회귀 검사

실험용 플러그인으로 비어 있는 일회용 Paper 서버에서만 실행한다. 더미 플레이어 두 명과 전용 게임 하나를 만들고 검사 후 서버를 종료한다. 실제 운영 서버에서는 사용하지 않는다.

## 실행 방법

1. Bukkit 1.15.2 API와 공식 AbilityWar 26.0.2 JAR로 한 번만 컴파일한다. `JAVA_HOME`은 JDK를 가리켜야 한다.

   ```sh
   bash build.sh /path/to/bukkit.jar /path/to/AbilityWar-26.0.2.jar
   ```

2. 같은 Paper 26.3 빌드, Java 25, 월드 시드, 평지 설정을 쓰는 새 서버 두 개를 준비한다. 외부 연결을 막고 애드온과 다른 플러그인은 제외한다. 앞서 만든 `AbilityLifecycleSmoke.jar`를 양쪽 서버의 `plugins` 폴더에 복사하고, 한쪽에 공식 JAR를, 다른 쪽에 리팩터링 JAR를 넣는다.
3. 각 서버를 JVM 옵션 `-Dabilitywar.gameplaySmoke=true`와 함께 실행한다. 로그에 `ABILITY LIFECYCLE RESULT`가 남는지, 각 실행의 `failed`가 0인지 확인한다.
4. 결과 파일 두 쌍을 비교한다. 아래 명령은 두 서버의 폴더 이름이 `baseline`과 `candidate`일 때 사용할 수 있다.

   ```sh
   diff -u baseline/plugins/AbilityLifecycleSmoke/registry.tsv candidate/plugins/AbilityLifecycleSmoke/registry.tsv
   diff -u baseline/plugins/AbilityLifecycleSmoke/lifecycle.tsv candidate/plugins/AbilityLifecycleSmoke/lifecycle.tsv
   ```

## 기록 범위

- `registry.tsv`에는 전체 등록 능력, 일반 능력 목록, 시너지와 조합, 게임 모드와 팀 모드, 상태 효과를 구분해 기록한다. 같은 능력이 일반 목록과 전체 등록에 모두 등장할 수 있다.
- `lifecycle.tsv`는 일반 목록 순서대로 능력을 검사하고, 목록에 없는 단독 능력과 시너지도 클래스명 순서대로 검사한 결과다. 시너지는 실제 믹스 능력에 재료 두 개를 넣어 생성한다.
- 정상 이벤트 순서는 `ACRCD`다. A는 참가자에게 능력을 부여한 이벤트이고 C는 제한 해제, R은 제한 설정, D는 제거 이벤트다. 각 능력이 파괴되고 실행 중인 타이머가 남지 않는지도 검사한다.
- 이 검사는 수동 스킬을 발동하지 않는다. 특정 모드 전용 직업의 동작, 플레이어 간 전투, 패킷과 화면 표현, 클라이언트 FPS는 별도 검사가 필요하다.
