# 디버그 더미 정리 검사

공식 26.0.2 API로 컴파일해 리팩토링한 서버에서 실행합니다. 참가자 정리를 확인하기 위해 새 내부 세션의 관찰자 목록을 리플렉션으로 조회하므로 공식판은 실행 대상에서 제외합니다. 더미와 기절 효과를 생성하고 검사가 끝나면 서버를 종료합니다. 접속자가 없는 일회용 테스트 서버와 빈 월드에서만 실행하세요.

저장소 루트에서 JDK 21로 테스트 플러그인을 만듭니다.

```sh
source_dir=modules/Jar/integration-test/debug
out=modules/Jar/target/debug-integration-test
mkdir -p "$out/classes"
javac --release 8 -encoding UTF-8 -cp /path/to/AbilityWar-26.0.2.jar:/path/to/bukkit-1.15.2.jar \
    -d "$out/classes" "$source_dir/DebugParticipantSmoke.java"
jar cf "$out/DebugParticipantSmoke.jar" -C "$source_dir" plugin.yml -C "$out/classes" .
```

전용 테스트 서버의 `plugins`에 생성한 플러그인과 검사할 AbilityWar JAR을 넣습니다. 서버 버전에 맞는 JDK로 실행하고 마지막 결과와 네 모드의 PASS 기록을 확인합니다.

```sh
java -Dabilitywar.gameplaySmoke=true -jar paper.jar nogui > server.log 2>&1
grep 'DEBUG SMOKE RESULT checks=63 failed=0' server.log
```

- 일반전·믹스전·디버그·믹스 디버그에서 같은 플레이어를 20회 다시 추가해 객체와 타이머, 로그인 리스너, 관찰자 수가 유지되는지 확인합니다.
- 디버그 두 모드에서는 더미 제거 후 능력과 기절 효과, 타이머, 로그인 리스너, 관찰자 및 참가자 맵을 확인합니다. 믹스 디버그는 초기 목록에 플레이어가 있는 참가자 전략도 생성해 검사합니다.
- 일반전과 믹스전에 별도로 생성한 더미 관리자는 기존 방식대로 엔티티만 정리하고 참가자 전략은 그대로 두는지 확인합니다.
