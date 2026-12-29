# web

공통 규칙은 루트 `CLAUDE.md`를 따른다. 정적 HTML, CSS, JavaScript를 nginx로 제공하고 `/api` 요청은 `api`로 넘긴다. 이유는 `docs/adr/0005_AUTHENTICATION.md`에 있다.

- 스택과 라이브러리는 사용자가 정하기 전에 임의로 고르지 않는다.
- 예약 규칙과 권한은 `api`에서 판단한다. 화면은 같은 규칙을 다시 구현하지 않고 API의 결과를 보여준다.
- 화면을 꾸미는 것보다 핵심 흐름이 동작하는지를 우선한다.
