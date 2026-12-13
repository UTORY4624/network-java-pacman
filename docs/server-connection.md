# 2인용 게임 실행 안내

## 1. 프로젝트 가져오기

1. JDK 21과 Eclipse IDE for Java Developers를 준비합니다. Git을 사용할 경우 아래 명령으로 프로젝트를 받습니다. ZIP으로 받았다면 압축을 먼저 풉니다.

   ```powershell
   git clone https://github.com/UTORY4624/network-java-pacman.git
   ```

2. Eclipse에서 **File → Import → General → Existing Projects into Workspace → Next**를 선택합니다.
3. **Select root directory → Browse**에서 `.project`, `.classpath`, `src`가 함께 있는 폴더를 선택합니다. `network-java-pacman` 프로젝트를 체크하고 **Copy projects into workspace**는 해제한 뒤 **Finish**를 누릅니다.
4. **Window → Preferences → Java → Installed JREs**에서 JDK 21을 기본값으로 지정합니다. 목록에 없으면 **Add → Standard VM**에서 JDK 설치 폴더를 등록합니다.
5. 프로젝트의 **Properties → Java Build Path**에서 JRE System Library와 소스 폴더 `src/java`, `src/resources`, `src/test/java`를 확인합니다. 이미 가져온 프로젝트라면 **Refresh** 후 **Project → Clean**으로 다시 빌드합니다.

같은 이름의 프로젝트가 이미 열려 있는 상태에서 별도 사본을 확인하려면 **File → Switch Workspace → Other**로 새 작업 공간을 선택합니다.

## 2. 서버와 클라이언트 실행

프로젝트에서 아래 실행 설정을 우클릭하고 **Run As**로 실행합니다. 실행 설정이 보이지 않으면 해당 Java 파일을 우클릭해 **Run As → Java Application**을 선택합니다.

| 순서 | 실행 설정 | Java 클래스 | 확인할 내용 |
| --- | --- | --- | --- |
| 1 | `PacmanServer.launch` | `pacman.server.PacmanServer` | 콘솔에 `서버 시작 / 포트 5555` 표시 |
| 2 | `PacmanConnect.launch` | `pacman.client.ConnectionWindow` | 첫 번째 접속 창 열림 |
| 3 | `PacmanConnect.launch` | `pacman.client.ConnectionWindow` | 두 번째 접속 창 열림 |

`game.GameLauncher`는 원본 1인용 게임의 실행 클래스입니다.

### 접속 주소 선택

| 실행 환경 | 서버 실행 | 클라이언트 주소 | 포트 |
| --- | --- | --- | --- |
| 한 PC에서 두 창 확인 | 서버 1개, 접속 창 2개 | 두 창 모두 `127.0.0.1` | `5555` |
| 같은 네트워크의 PC 두 대 | 한 PC에만 서버 1개, 각 PC에 접속 창 1개 | 서버 PC에서는 `127.0.0.1`, 다른 PC에서는 서버 PC의 IPv4 주소 | 두 창 모두 서버와 같은 포트 |

Windows에서는 서버 PC의 명령 프롬프트에서 `ipconfig`를 실행합니다. 사용 중인 Wi-Fi 또는 이더넷 어댑터의 **IPv4 주소**를 확인해 다른 PC의 접속 창에 입력합니다. `127.0.0.1`은 입력한 PC 자신을 가리킵니다.

기본 포트를 바꾸려면 Eclipse의 **Run → Run Configurations → Java Application → PacmanServer → Arguments → Program arguments**에 사용할 포트 번호(예를 들어 `5556`)를 입력하고 서버를 실행합니다. 두 접속 창에서도 같은 번호를 사용합니다.

## 3. 접속부터 재대결까지

1. 두 창에서 **접속하기**를 누릅니다. 한 창에서는 **팩맨 선택**, 다른 창에서는 **유령 선택**을 누릅니다.
2. 두 명이 모두 **준비**를 누르면 3 → 2 → 1이 표시됩니다. 숫자가 사라진 뒤 게임 창을 선택하고 방향키를 누릅니다. 한 PC에서 조작할 때는 창을 전환해 각각 움직여 봅니다.
3. 가까이 가면 상대가 나타나고 10칸을 벗어나면 사라집니다. 팩맨이 잡혀 두 캐릭터가 재배치되면 카운트다운이 끝난 뒤 방향키를 다시 누릅니다.
4. [승리 조건](../README.md)에 도달하면 두 창에서 각각 승패와 종료 이유를 확인합니다. 5초 뒤 역할이 바뀌면 두 창에서 **재대결 준비**를 눌러 다음 판을 시작합니다.
5. 한 명이 연결을 끊으면 남은 사용자는 대기실로 돌아갑니다. 새 사용자가 빈자리에 접속할 수 있습니다. 실행을 마칠 때는 두 창을 닫고 Eclipse 콘솔에서 서버를 선택해 **Terminate**를 누릅니다.

## 4. 문제가 생겼을 때

| 증상 | 확인 방법 |
| --- | --- |
| 서버가 포트 사용 중 오류로 종료됨 | 이전에 실행한 서버가 남아 있는지 확인합니다. 다른 포트를 쓰면 접속 창에도 반영합니다. |
| 접속 실패 또는 응답 없음 | 서버 시작 메시지, IP, 포트를 확인합니다. PC 두 대를 쓰면 같은 네트워크인지, 서버 PC의 방화벽이 해당 네트워크에서 Java 연결을 허용하는지 확인합니다. |
| 인원 초과 | 서버는 두 명까지 받습니다. 기존 접속 창 하나를 종료한 뒤 다시 접속합니다. |
| 게임이 시작되지 않음 | 두 창이 서로 다른 역할을 골랐는지, 양쪽 모두 준비했는지 확인합니다. |
| 맵을 읽지 못함 | `src/resources/level/level.csv`가 있고 `src/resources`가 소스 폴더로 지정됐는지 확인한 뒤 다시 빌드합니다. |
| 한글이 깨짐 | **Project → Properties → Resource → Text file encoding**을 UTF-8로 맞추고 제공된 실행 설정으로 다시 실행합니다. |

## 5. Windows PowerShell로 실행하거나 검사하기

`java`, `javac`, `jar`를 사용할 수 있도록 JDK 21의 `bin` 폴더를 PATH에 등록합니다. 각 터미널에서 `server.ps1`이 있는 프로젝트 폴더로 이동합니다.

먼저 첫 터미널에서 서버를 실행합니다. 서버를 종료할 때는 **Ctrl+C**를 누릅니다.

```powershell
.\server.ps1 -Task run
```

두 번째 터미널에서 아래 명령으로 첫 창을 열고, 창이 열리면 세 번째 터미널에서 같은 명령으로 두 번째 창을 엽니다. 이후 접속과 조작 방법은 Eclipse와 같습니다.

```powershell
.\server.ps1 -Task connect
```

포트를 바꾸려면 서버 실행 시 `.\server.ps1 -Task run -Port 5556`처럼 지정합니다. 스크립트는 `src/java/pacman`의 네트워크 게임을 빌드합니다.

| 명령 | 확인할 내용 |
| --- | --- |
| `.\server.ps1 -Task build` | `build/server/pacman-server.jar` 생성 |
| `.\server.ps1 -Task test` | 맵 초기화, 이동·충돌·탐지·승패 판정, TCP 통신, 종료·재접속, 재대결 |
| `.\server.ps1 -Task test-ui` | 접속 화면과 두 Swing 창에서의 역할 선택, 이동, 카운트다운, 승패, 재대결, 연결 종료 |

테스트는 별도 로컬 서버를 사용하므로 게임 서버를 미리 켤 필요가 없습니다. 두 테스트는 같은 빌드 폴더를 사용하므로 하나가 끝난 뒤 다음 명령을 실행합니다.
