# 팩맨 vs 유령

자바바 팀의 Java Swing 기반 2인용 네트워크 게임입니다. 한 명은 팩맨, 다른 한 명은 유령을 맡습니다. 클라이언트는 방향키 입력을 보내고, 서버는 두 캐릭터의 이동과 충돌, 아이템 획득, 승패를 판정합니다.

## Eclipse에서 한 판 실행하기

JDK 21과 Eclipse IDE for Java Developers를 사용합니다. [설치·가져오기와 접속 문제 해결](docs/server-connection.md)에 두 PC에서 접속하는 방법도 정리했습니다.

1. Eclipse에서 **File → Import → General → Existing Projects into Workspace**를 선택합니다. `.project`가 있는 `network-java-pacman` 폴더를 가져옵니다.
2. `PacmanServer.launch`를 한 번 실행합니다. 콘솔에 `서버 시작 / 포트 5555`가 표시되면 접속할 수 있습니다.
3. `PacmanConnect.launch`를 두 번 실행합니다. 한 PC에서 확인할 때는 두 창 모두 주소 `127.0.0.1`, 포트 `5555`로 **접속하기**를 누릅니다. 다른 PC에서는 같은 네트워크에 연결한 뒤 서버 PC의 IPv4 주소를 입력합니다.
4. 한 창에서 **팩맨 선택**, 다른 창에서 **유령 선택**을 누릅니다. 두 명 모두 **준비**를 누르고 3 → 2 → 1이 끝나면 방향키로 이동합니다. 한 PC에서는 선택한 창에만 키 입력이 전달됩니다.

**소리 끄기**를 누르면 해당 창만 음소거됩니다. **소리 켜기**로 다시 켤 수 있고, 재대결과 재접속 후에도 같은 창의 설정은 유지됩니다. 한 PC에서 두 창을 실행할 때는 한쪽만 켜 두면 공통 효과음이 겹치지 않습니다.

## 게임 규칙

- **팩맨**은 목숨 2개로 시작합니다. 제한 시간 180초 안에 일반 먹이 180개를 모두 먹으면 승리합니다.
- 팩맨의 목숨이 0이 되거나 제한 시간이 끝날 때 먹이가 남아 있으면 **유령**이 승리합니다. 팩맨이 잡히고 목숨이 남으면 두 캐릭터를 시작점에 다시 배치하고 3초 뒤에 이동을 재개합니다.
- **탐지**는 두 캐릭터 사이의 거리가 10칸 이하일 때만 가능합니다. 팩맨은 전체 먹이 상태를 볼 수 있고 유령은 자기 주변 반경 5칸 안에서만 먹이 정보가 갱신됩니다.
- **파워 아이템** 4개는 팩맨 시작점 반경 5칸을 피해 무작위로 배치됩니다. 위치는 화면에 표시되지 않습니다. 획득 후 5초 동안 팩맨이 유령을 잡을 수 있습니다. 이때 유령만 시작점에서 3초간 기다립니다.
- **재대결**을 준비하기 전에 결과 화면에서 승패와 종료 이유, 누적 전적을 확인할 수 있습니다. 5초 뒤 역할이 자동으로 바뀝니다. 두 명 모두 **재대결 준비**를 누르면 다음 판이 시작됩니다.

## 원본과 팀 구현 범위

원본은 Mathieu MURIE와 Lucas VIGIER의 [lucasvigier/pacman](https://github.com/lucasvigier/pacman/tree/c453f54137d950bfd916840717e5d94b826eab4f)입니다. 원본의 저작권 표시와 [MIT 라이선스](LICENSE)를 유지합니다.

| 구분 | 위치 | 내용 |
| --- | --- | --- |
| 원본 1인용 게임 | [src/java/game](src/java/game) | `game.GameLauncher`로 실행하는 기존 게임과 유령 AI |
| 원본 리소스 | [src/resources](src/resources) | 기존 이미지와 맵. 2인용 서버와 클라이언트는 같은 [level.csv](src/resources/level/level.csv)를 읽습니다. |
| 팀 서버 | [src/java/pacman/server](src/java/pacman/server) | TCP 접속 관리, 역할·준비 처리, 이동·충돌·먹이·파워 판정, 탐지 범위에 따른 정보 전송, 승패·역할 교대 |
| 팀 클라이언트 | [src/java/pacman/client](src/java/pacman/client) | 서버 연결과 메시지 처리, 대기실, 방향키 입력, 맵·캐릭터 표시, 카운트다운, 결과·재대결 화면 |
| 팀 테스트 | [src/test/java/pacman](src/test/java/pacman) | 서버 판정, TCP 통신, 연결 종료·재접속, 두 Swing 창에서의 게임 진행 검사 |

2인용 버전은 원본 맵의 벽과 먹이 배치, 캐릭터 크기와 충돌 방식을 참고했습니다. 원본 일반 먹이 240개 중 매 네 번째를 제외해 180개를 사용합니다. 유령은 두 번째 사용자가 직접 조작합니다.

## 빌드와 테스트

Windows PowerShell에서 `server.ps1`이 있는 폴더를 열고 아래 명령을 차례로 실행합니다. 화면 테스트에는 데스크톱 환경이 필요합니다.

```powershell
.\server.ps1 -Task build
.\server.ps1 -Task test
.\server.ps1 -Task test-ui
```

실행 방법과 확인 항목은 [실행 안내](docs/server-connection.md), 메시지 형식은 [통신 규약](docs/protocol.md), 판정 순서는 [서버 게임 진행 안내](docs/server-gameplay.md)를 참고하세요.
