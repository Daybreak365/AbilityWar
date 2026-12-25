# Paper 26.3의 실제 틱과 설인 지형 변경 측정

MatchLoad는 테스트 이후 서버를 종료한다. 다른 사용자가 없는 일회용 서버에서만 실행한다. EULA에 동의한 테스트 환경과 별도 월드가 필요하다. 외부 접속, 실제 플레이어, 클라이언트 렌더링 및 프록시는 사용하지 않는다.

## 준비

공식 AbilityWar 26.0.2 JAR을 A, `399ae31`의 시험 빌드를 B, 현재 시험 빌드를 C로 둔다. 두 시험 빌드에는 같은 JDK 및 같은 `tools/build-engine-test.py` 입력 의존성을 사용한다. JDK 25에서 아래 명령으로 검사 플러그인을 한 번만 빌드해 여섯 번 모두 재사용한다. `PAPER_CP`는 26.3 build 278의 라이브러리 디렉터리 아래 JAR 경로들을 운영체제에 맞게 연결한 값이다. 컴파일에는 Paper API, 어노테이션 및 A가 필요하다.

```sh
cd tools/engine-bench/paper26
out=$(mktemp -d)
javac -proc:none -encoding UTF-8 -cp "$AW_ORIGINAL:$ANNOTATIONS:$PAPER_CP" -d "$out" MatchLoad.java
jar cf "$out/MatchLoad.jar" -C "$out" . plugin.yml
```

각 서버 디렉터리를 새로 만들고, 동일한 Paper 빌드와 `plugins/MatchLoad.jar`, 해당 판본의 `plugins/AbilityWar.jar`만 설치한다. 게임 설정은 최초 실행의 기본값을 사용한다. 프로파일러를 켠 실행과 끈 실행을 섞지 않는다.

```properties
server-ip=127.0.0.1
server-port=0
enable-rcon=false
enable-query=false
online-mode=true
enable-status=false
spawn-protection=0
view-distance=3
simulation-distance=3
level-seed=105485
generate-structures=false
allow-nether=false
sync-chunk-writes=false
max-players=1
white-list=true
level-type=minecraft:flat
generator-settings={"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":62},{"block":"minecraft:grass_block","height":1}],"biome":"minecraft:plains"}
```

```sh
java -Xms384m -Xmx1380m -XX:ActiveProcessorCount=3 -Dfile.encoding=UTF-8 \
  -Dabilitywar.gameplaySmoke=true -Dterminal.jline=false -Dterminal.ansi=false \
  -jar paper.jar nogui </dev/null >server.log 2>&1
```

## 실험 설계

같은 CPU 그룹에서 A→B→C→C→B→A 순서로 실행한다. 각 프로세스가 완전히 종료된 후 다음 서버를 시작한다. 병렬 측정은 피한다. 공유 머신의 JVM 컴파일과 다른 코어의 호환성 검사, OS 부하는 남는다. 각 판본당 독립 서버 2회의 결과여서 작은 차이는 방향을 단정하기 어렵다.

표준 게임의 참가자 12명을 서버 더미로 만들고 각각 다른 능력을 지급한다. 준비 200틱이 지난 후 1,300틱을 기록한다.

| 틱 번호 | 검사 내용 |
| --- | --- |
| 0–399 | 100틱씩 대기와 이동·공격 이벤트를 교대한다. 이동 구간에는 틱마다 12회 이동과 두 틱마다 1회 타격을 호출한다. |
| 400–799 | 40틱마다 철괴 우클릭으로 설인을 시전한다. 20틱 시점에 지형을 검사하고 능력을 재지급해 복구한다. |
| 800–859 | 더미가 실제 접속자처럼 주변 청크를 유지하지 않는 영향을 분리하려고 검사 플러그인에서만 16개 청크를 유지하고 안정화한다. |
| 860–1059 | 청크 유지 상태에서 100틱씩 대기와 이동·공격을 반복한다. |
| 1060–1299 | 청크 유지 상태에서 설인 6회를 더 시전한다. |

각 회차의 지형 3,267칸 중 눈 1,432개와 전체 재질 순서 해시를 확인한다. 최종적으로 이동 3,600회, 타격 150회, 이벤트 결과, 남은 타이머와 청크 상태별 표본을 검증한다. 시작·종료 누락, 플러그인·설정 불일치, 잘린 로그 또는 다른 결과가 나오면 분석을 중단한다.

```sh
python3 analyze.py 1-original 2-previous 3-candidate 4-candidate 5-previous 6-original --out results
python3 analyze.py --ticks results/ticks.tsv --out recheck
```

- `ticks.tsv`의 tickNs는 Paper ServerTickEndEvent의 틱 작업 시간이다. cpuNs와 bytes는 검사 타이머가 실행되는 연속 시점 사이의 서버 메인 스레드 비용이다. 두 경계가 조금 다르다. eventNs와 eventBytes는 이벤트 생성·발행 루프에 한정한다.
- `steady.tsv`는 구간별 분포, `casts.tsv`는 시전부터 첫 15틱까지의 작업 합계, 최장 틱, 메인 스레드 CPU 및 할당량이다. 시전 후 검사용 전수 조회와 복구는 15틱 합계에 들어가지 않는다. 검사와 복구를 포함한 틱은 verify_restore와 loaded_verify_restore로 구분한다. all에는 시작 이후 1,300틱 전체가 들어간다.
- p95·p99는 올림 순위다. over50은 50ms 초과 틱 수다. combined는 같은 판본의 두 회차를 합쳐 계산한다. 시전 첫 틱은 두 번만 측정하므로 개별 값도 살핀다. 프레임 시간과 TPS는 별도로 해석해야 한다.
