# 파티클 전송 준비 비용 비교

한 묶음의 파티클을 Bukkit에 전달할 때 드는 메인 스레드 CPU 시간과 할당량을 측정한다. 실제 설정 파일과 플러그인의 설정 조회·색상 변환 코드를 사용한다. Bukkit 1.15.2의 World와 Player는 호출을 기록하는 모의 객체다. 네트워크 전송, 서버 월드 갱신, 클라이언트 렌더링과 FPS는 범위 밖이다.

## 실행

저장소 루트에서 JDK 25, Python 3.9 이상으로 실행한다. 세 JAR은 각각 공식 26.0.2, 이전 브랜치 커밋 `399ae31`의 시험 빌드, 변경 후 시험 빌드다. `PARTICLE_CP`에 Bukkit 1.15.2, SnakeYAML 1.25, Commons Lang 2.6, Guava, failureaccess, Gson, Authlib 1.5.26, JetBrains annotations, JSR-305 JAR을 플랫폼에 맞는 경로 구분자로 연결한다. 이 변수에는 AbilityWar를 넣지 않는다. 출력 파일은 새 경로를 사용한다.

```sh
python3 tools/engine-bench/particles/compare.py \
  original.jar previous.jar candidate.jar \
  --api "$PARTICLE_CP" --samples particles.tsv
```

## 측정 및 검증

- 60개는 두 색을 번갈아 월드에, 101개는 고정 색을 한 플레이어에게, 560개는 고정 색을 월드에 보낸다. 이 세 가지는 동기화·쇼맨십·축복의 전송 패턴을 모사하며 실제 능력 로직이나 좌표 계산은 제외한다.
- 판본별 독립 JVM 3개에서 패턴별 4회 예열하고 8회 측정한다. 한 측정은 약 5만 개 파티클이다. 각 JVM의 중앙값을 구한 뒤 세 JVM의 중앙값을 표시한다. frame_cpu_ns와 frame_bytes는 한 묶음 기준이다. sends와 file_checks는 한 측정의 총횟수다.
- 측정 구간 밖에서 넥스의 두 날개 회전 결과가 기존의 복제 후 회전 방식과 완전히 같은지 검사한다. 세 판본의 수신 범위·좌표 순서·색상 체크섬, 개수, 크기, 오프셋을 비교한다. 첫 전송 중 플러그인이 설정을 비활성화했을 때 남은 전송이 중단되는지, 다음 묶음이나 직접 호출에서 파일 수정이 반영되는지 확인한다.
- 새 코드에서 디스크 수정 시각은 한 묶음의 첫 파티클마다 조회한다. 한 반복문이 실행되는 도중 외부에서 파일을 편집하면 다음 묶음 또는 일반 설정 조회에서 반영된다. 기존 공개 spawnParticle 호출은 매번 파일을 확인한다.
