# 참가자 입력 검사

격리한 빈 Paper 서버에서만 실행한다. 더미 둘을 만들며 종료 시 서버를 정지한다. JDK 21에서 아래와 같이 한 번만 빌드한다. AW와 BUKKIT은 공식 26.0.2와 Bukkit 1.15.2 API의 절대 경로다.

```sh
out=../../target/input
mkdir -p "$out/classes"
javac -proc:none --release 8 -encoding UTF-8 -cp "$AW:$BUKKIT" -d "$out/classes" InputSmoke.java
jar cf "$out/InputSmoke.jar" -C "$out/classes" . plugin.yml
```

양쪽 서버의 plugins에 같은 InputSmoke.jar를 넣고 JVM 인자에 `-Dabilitywar.gameplaySmoke=true`를 추가한다. INPUT RESULT의 failed가 0이고 호출 기록이 같은지 확인한다. 아이템 사용 거부, 물리 상호작용, 사전 취소, 일반 클릭 직후 대상 클릭, 엔티티 우클릭의 활성 성공 및 대상 처리 전환을 검사한다.
