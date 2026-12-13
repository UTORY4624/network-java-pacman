# 승패와 재대결 확인 방법

두 창에서 같은 라운드의 승패와 종료 이유를 확인한다. 결과 화면은 5초 동안 유지되고 이후 두 사용자의 역할이 바뀐다. 누적 승수는 사용자를 따라가며, 양쪽이 **재대결 준비**를 눌러야 새 판이 시작된다.

- 상세 동작: [서버 게임 진행 안내](server-gameplay.md)
- 프로토콜: [통신 규약](protocol.md)
- 핵심 경계: RoundResultTests, RoundLifecycleTests
- 실제 TCP 및 반복 재대결: RematchTests
- 결과 화면과 재대결 대기실 확인은 `LobbyWindowTests`에서 진행한다.
- 명령과 실행 순서는 [실행 안내](server-connection.md)를 참고한다.
