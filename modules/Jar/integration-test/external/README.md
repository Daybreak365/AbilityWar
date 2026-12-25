# 배포된 애드온을 사용한 회귀 검사

더미와 임시 게임을 생성하며 검사 후 서버를 종료한다. 외부 접속이 차단된 일회용 테스트 서버에만 설치한다. 애드온 바이너리와 운영 서버 설정은 저장소에 넣지 않는다. 두 서버에 동일한 검사 JAR을 넣고, 각 시나리오의 서버 버전과 설정을 맞춘다. JVM에 `-Dabilitywar.gameplaySmoke=true`를 지정한다.

검사 코드는 JDK 21로 공식판과 Bukkit 1.15.2 API에 대해 한 번만 빌드한다. 아래에서 AW, BUKKIT, COKES는 각각 공식 26.0.2, API 및 CokesAddon 2.2.3 파일의 절대 경로다. 이 디렉터리에서 실행한다.

```sh
mkdir -p ../../target/probes/{cokes,skript}
out=../../target/probes
javac -proc:none --release 8 -encoding UTF-8 -cp "$AW:$BUKKIT:$COKES" -d "$out/cokes" cokes/CokesCheck.java
jar cf "$out/Probe.jar" -C "$out/cokes" . -C cokes addon.yml
javac -proc:none --release 8 -encoding UTF-8 -cp "$AW:$BUKKIT" -d "$out/skript" skript/ExtProbe.java
jar cf "$out/ExtProbe.jar" -C "$out/skript" . -C skript plugin.yml
```

## CokesAddon 2.2.3

Paper 1.12.2에 [엔진 검사](../engine/README.md)의 EngineSmoke 플러그인과 AbilityWar를 설치한다. Addon 폴더에는 [CokesAddon](https://github.com/Cokes86/CokesAddon/releases/tag/2.2.3)과 Probe.jar만 넣는다. Probe가 EngineChecks 역할을 하므로 다른 EngineChecks는 넣지 않는다. 두 경기의 `COKES TRACE`와 `ENGINE RESULT`를 비교한다. 룰렛의 등록·일시 중지·재개, 쿨타임 종료 이벤트, 독립 전투 타이머 및 종료 후 정리를 포함한다.

## SkAbi 3.3.7과 BkueAddon 1.0.8

Paper 1.20.6의 plugins에 AbilityWar, [Skript 2.9.5](https://github.com/SkriptLang/Skript/releases/tag/2.9.5)와 ExtProbe를 설치한다. Addon 폴더에 [SkAbi](https://github.com/Daybreak365/SkAbi/releases/tag/20231002)와 [BkueAddon](https://github.com/bkuenewbie/BkueAddon/releases/tag/1.0.8)을 넣고 skript/probe.sk를 plugins/Skript/scripts에 복사한다. `EXT TRACE`, `SKRIPT TRACE`, `EXT RESULT`를 비교한다. 참가자 두 명이 보이고 assignmentErrors와 failed가 모두 0이어야 한다.
