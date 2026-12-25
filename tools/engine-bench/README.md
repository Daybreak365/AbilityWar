# 단일 스레드 회귀 측정

Temurin JDK 21, Bukkit API 1.15.2와 동일한 의존성으로 두 빌드를 각각 Java 8 타깃으로 컴파일한다. `EventManager.java`는 최신 후보 소스만 다시 컴파일해 후보 쪽 클래스패스 맨 앞에 둔다. 모의 Bukkit 객체를 사용하고 서버나 클라이언트를 띄우지 않는다.

## 실행

```sh
bash reproduce.sh /path/to/original/classes /path/to/candidate/classes '/path/to/dependencies/*' /path/to/candidate/modules/Plugin/src/daybreak/abilitywar/game/module/EventManager.java 5
```

의존성 디렉터리에는 두 빌드를 컴파일할 때 사용한 동일한 Bukkit, Guava, Gson 및 공식 AbilityWar 26.0.2 JAR 등이 있어야 한다. Java 소스에서 참조하는 새 클래스는 후보 쪽에만 존재한다. 원본과 후보가 같은 추가 벤치마크 클래스를 로드하고 원본 경로는 새 클래스를 호출하지 않는다.

- 원본과 후보의 실행 순서를 홀수와 짝수 라운드마다 바꾼다. 각 조건에서 별도 JVM 5쌍을 사용한다.
- 각 JVM은 결과 검사용 1회와 워밍업 5회를 거쳐 9회 측정한다. JVM마다 9개 값의 중앙값을 구하고 다시 JVM 5개의 중앙값을 구한다.
- `result.tsv` 열은 빌드, 실행 번호, 시나리오, 측정 번호, 반복 횟수, 경과 ns/op, 측정 스레드 CPU ns/op, 측정 스레드 할당 B/op, 결과 검사용 값이다. `summary.tsv`에서 양수 개선율은 시간이 줄었음을 뜻한다.
- `System.nanoTime()`은 경과 시간, `ThreadMXBean`은 스레드별 CPU 시간과 힙 할당량을 측정한다. 다른 프로세스가 공유하는 환경이므로 CPU 측정값도 함께 본다. 할당 0은 JIT 최적화가 적용된 모의 입력에서의 관측값이다.
- 모든 실행에서 콜백 호출 수 또는 결과 검사용 값이 같은지 확인한다. 네트워크, 실제 게임 서버의 블록 접근 비용, 클라이언트 화면, FPS, TPS는 측정하지 않는다.

## 입력

| 항목 | 1회 연산 | 측정당 횟수 |
| --- | --- | ---: |
| direct1, direct30 | 실제 EventManager에 같은 우선순위의 구독자 1개 또는 30개를 등록한 뒤 부모 이벤트 한 번 전달 | 150,000 |
| child1, child30 | 같은 등록 방식으로 자식 이벤트 한 번 전달 | 150,000 |
| unknown | 리스너를 등록한 적 없는 이벤트 한 번 전달 | 150,000 |
| empty | 마지막 리스너를 해제한 뒤 같은 이벤트 한 번 전달 | 150,000 |
| eyes15x30 | 시전자 1명과 대상 15명, 시청자 30명에 대해 450회 각도 기록 | 1,000 |
| ring101 | 높이 조회 즉시 바닥이 나오는 모의 평지에서 반경 7의 원 101점 계산 | 4,000 |
| ring101roof | y=79에 천장이 있고 y=64부터 공기인 모의 월드에서 같은 101점 계산 | 700 |

이벤트는 정적 HandlerList 없는 합성 이벤트다. 등록 전후 비용을 제외하고 실제 EventExecutor.execute를 호출한다. 시선 효과는 원본 루프를 같은 입력으로 옮겨 적어 변경된 CarpetTrail.facePlayer와 비교한다. 양쪽 모두 패킷 전송 대신 같은 각도 기록 콜백을 사용한다. 원형 효과는 실제 Circle, LocationUtil, 변경된 GroundRing에 같은 World 프록시를 전달한다. 모의 월드가 생성하는 부가 할당도 측정값에 포함된다.

## Paper에서 지형 조회 부하 측정

paper/TerrainLoad.java는 Paper 1.12.2 build 1620의 틱 소요 시간 배열을 사용하는 독립 검사 플러그인이다. 검사 뒤 서버를 종료하므로 외부 접속이 없는 일회용 서버에서만 실행한다. JDK 8의 java와 javac를 PATH에 두고 공식 26.0.2 JAR과 Bukkit API를 사용해 한 번만 빌드한다.

```sh
out=$(mktemp -d)
javac -proc:none -encoding UTF-8 -cp "$AW:$BUKKIT" -d "$out" paper/TerrainLoad.java
jar cf "$out/TerrainLoad.jar" -C "$out" TerrainLoad.class -C paper plugin.yml
```

- 6개 빈 디렉터리에 같은 서버와 같은 TerrainLoad.jar를 준비한다. AbilityWar는 원본·후보·후보·원본·원본·후보 순으로 넣고 한 대씩 실행한다. 테스트 결과 이름은 server.log로 통일한다.
- 시드 105485의 평지, 구조물과 네더 비활성, 시야 거리 3, 루프백만 허용한다. 시험 JVM 옵션은 `-Xms384m -Xmx1380m -XX:ActiveProcessorCount=3 -Dabilitywar.gameplaySmoke=true`다.
- 서버의 30개 고정 위치에서 매 틱 반경 1~15를 두 번씩 순환한다. 설인이 사용하는 getBlocks2D와 반환 좌표 순서만 측정한다. 참가자 접속이나 실제 얼음 블록 변경은 없다.
- 80틱 예열 뒤 100틱을 측정한다. 서버가 기록한 100개 틱 시간과 시험 플러그인의 지형 처리 시간 및 스레드 CPU 시간·할당량은 별도 지표다. 서버의 순환 배열은 시간순으로 정렬되어 있지 않으므로 같은 인덱스의 다른 값과 짝짓지 않는다.
- `python3 paper/summarize.py run1 run2 run3 run4 run5 run6`으로 플러그인과 결과 해시를 검증하고 각 실행의 중앙값과 지연 분포를 구한다. p95와 p99는 100개 중 오름차순 95번째와 99번째 값이다.

### 긴 구간 확인

같은 서버에서 `-Dterrain.windows=6 -Dterrain.warmup=200`을 추가하면 200틱 예열 후 100틱마다 서버 시간 배열을 복사해 연속된 600틱을 측정한다. 같은 설정에서 원본과 후보를 순서대로 한 번씩 실행하고 `python3 paper/summarize.py original test`로 요약한다. 600틱의 p95와 p99는 오름차순 570번째, 594번째 값이다. 두 서버에 같은 JVM 옵션을 사용한다. JDK 8에서 GC의 영향을 함께 확인하려면 양쪽 모두 `-Xloggc:gc.log -XX:+PrintGCDetails`를 지정한다.
