# CLAUDE.md

이 파일은 Claude Code(claude.ai/code)가 이 저장소에서 작업할 때 참고하는 지침이다.
**여기 적힌 지침은 기본 동작보다 우선하며, 그대로 따라야 한다.**

## 저장소 상태

현재는 **기획 단계** 저장소다. 명세 문서만 있고 소스 코드·빌드 도구·테스트는 아직 없다.

- `PRD.md` — **단일 진실 공급원(source of truth)**. 아키텍처, 데이터 모델, API, 유효성 규칙, 범위 결정이 모두 여기 있다. 구현 시 이 문서를 기준으로 삼는다.
- `기획서.pdf` — 원본 와이어프레임 기획서(eBrainSoft 포트폴리오 기획서 v0.1). PRD는 이 PDF를 정리·형식화한 것이다. PRD의 페이지 참조(예: `p.7~8`)는 이 PDF의 페이지를 가리킨다.

> PDF가 상위 설계, PRD가 이를 조정·확정한 명세다. 둘이 충돌하면 PRD를 따르되, 충돌 사실을 PRD **부록 A(의사결정 기록)** 에 기록한다.
> PRD의 번호 섹션은 내부 상호참조된다(예: `§8`은 정책/유효성). 결정 이력은 `부록 A #N`으로 참조한다. PRD를 편집할 때 섹션 번호와 `§N`·`부록 A #N` 참조의 일관성을 유지한다.

## 작업 원칙 (절대 준수)

이 프로젝트는 **Claude Code를 주 개발 도구**로 쓰고 **하네스 엔지니어링**을 적용한다 — 목표는 단순한 코드 생성이 아니라, AI 에이전트가 일관되고 검증 가능하게 작업하는 개발 환경이다.

- **기획서가 곧 법 — 기능을 임의로 만들지 않는다.** 모든 기능은 `기획서.pdf`(및 PRD)에 명시된 동작에 근거해야 한다. 명세에 없는 기능을 추가하거나 명시된 동작을 말없이 바꾸지 않는다. 화면을 구현할 때마다 PRD의 해당 FR 번호와 기획서 페이지와 대조한다.
- **모호하면 추측하지 말고 올린다.** 명세가 불명확하거나 비어 있으면 가정으로 메우지 말고 PRD **부록 A(의사결정 기록)** 에 항목으로 올려 확정한 뒤 진행한다. 추론이 불가피했던 부분은 "추론"임을 표시해 명세 근거와 구분한다.
- **명세 기준으로 검증한다.** 각 작업 단위의 합격 기준은 해당 FR / 기획서 페이지다. "완료"는 컴파일이 아니라 명세와 일치함을 뜻한다.

## 계획된 아키텍처 (PRD 기준)

공지/자유/갤러리/문의 4종 게시판을 갖춘 **멀티 게시판 포트폴리오 웹앱**. 프론트엔드/백엔드 분리 구조다.

- **백엔드**: Spring Boot REST API (Java, Gradle), MySQL, Spring Security + Validation, **영속성 = MyBatis**(JPA 미사용). 스키마는 **Flyway** 마이그레이션으로 관리(MyBatis는 자동 DDL이 없음 — 엔티티 추가 시 `db/migration/V*.sql` 작성). API 프리픽스 `/api/v1`(가정). 엔드포인트 맵은 PRD §11.
- **프론트엔드**: **단일 React 프로젝트** 안에서 사용자/관리자 영역을 분리한다. axios 인스턴스를 토큰용·세션용으로 분리해 인증 모델 혼선을 막는다.
  - **사용자 영역(SPA)**: JWT 토큰 기반. 로그인 시 **Access-token(단명, 예 1h)을 LocalStorage에 저장**하고 `Authorization: Bearer`로 전송. 만료 시 **Refresh-token(예 14d)** 으로 재발급, Refresh 만료 시 재로그인.
  - **관리자 영역(`/admin`, MPA 성격)**: **세션 기반**(서버 세션 30분, 쿠키). 모든 `/api/admin/**` 경로는 유효한 세션을 요구.

> **핵심: 한 Spring Boot 백엔드 위에 인증 모델 2개가 공존한다 — 사용자=JWT Bearer(Access+Refresh), 관리자=서버 세션.** 이 분리는 라우팅·시큐리티 설정·프론트 상태 관리 전반을 관통하므로 절대 섞지 않는다.
> **비밀번호 해시**: 사용자=**BCrypt**, 관리자=**SHA2**(기획서 고정). 서로 다른 인코더이므로 인증 처리에서 혼용하지 않는다.

### 거의 모든 기능에 걸치는 규칙 (화면 하나만 보고 구현하면 놓치기 쉬움)

- **이중 유효성 검증**: 모든 입력 규칙은 클라이언트·서버 양쪽에서 **동일하게** 강제한다(PRD §8). 서버가 최종 권위다 — 소유권 확인(내 글에만 수정/삭제 버튼 노출), 파일 제약, 비밀글 접근은 모두 서버에서 재검증하고 클라이언트를 신뢰하지 않는다.
- **검색 상태 유지**: 목록 필터(기간·분류·검색어·정렬·페이지당 개수)는 화면을 떠났다 돌아와도 **유지**되어야 한다(FR-CM-05). 목록↔상세 네비게이션이 이 상태를 실어 나르도록 설계한다.
- **파일 업로드 제한**(게시판별 상이, 서버 강제):
  - 자유게시판 첨부 = jpg/gif/png/zip, 개당 2MB, 최대 5개
  - 갤러리 이미지 = jpg/gif/png, 개당 2MB, 최대 20개(사용자·관리자 공통), **첫 번째 이미지가 썸네일**
- **비밀글 문의**: 4자리 비밀번호로 보호하되, **작성자 본인은 비밀번호 입력을 패스**하고 **관리자는 비밀번호 없이** 열람한다.
- **알림글(상단 고정 공지)**: 관리자가 지정, 최대 5개만 노출, 모든 목록 페이지 **최상단**에 배경색으로 구분해 고정.
- **공통 입력 규칙**: 제목 필수·100자 미만, 내용 필수·4000자 미만. 목록 기본 정책 = 기간 검색 기본 1개월·최대 1년, 페이지당 10(기본)/20/30/40/50, 정렬 등록일시(기본)/제목/조회수 × 내림차순(기본)/오름차순(선택 즉시 적용), New 아이콘 기본 7일(게시판별 조정 가능).

### 게시판별 상세 FR (.claude/rules/)

PRD §6의 기능 요구사항(FR)은 게시판별 path-scoped 규칙 파일로 분리되어 있고, 해당 코드 파일을 열 때만 자동 로드된다. 게시판 작업 시 해당 FR을 합격 기준으로 삼는다.

- `.claude/rules/board-notice.md` — 공지사항 (FR-NOTICE-*, FR-ADM-N-*)
- `.claude/rules/board-free.md` — 자유게시판 (FR-FREE-*, FR-ADM-F-*)
- `.claude/rules/board-gallery.md` — 갤러리 (FR-GAL-*, FR-ADM-G-*)
- `.claude/rules/board-inquiry.md` — 문의게시판 (FR-QNA-*, FR-ADM-Q-*)
- `.claude/rules/common-auth.md` — 공통·메인·인증·관리자 공통 (FR-CM-*, FR-MAIN-*, FR-AUTH-*, FR-ADM-*)
- `.claude/rules/infra.md` — 인프라/배포/영속성 (Dockerfile·compose·워크플로·MyBatis 매퍼·Flyway 작업 시 자동 로드)

> PRD.md가 여전히 단일 진실 공급원이다. rules 파일은 PRD §6을 그대로 옮긴 작업용 발췌이므로, FR이 바뀌면 PRD와 rules를 함께 갱신한다.

### 인프라 / 배포 / CI-CD (PRD §9.4)

로컬 PC가 꺼져도 24/7 구동되도록 **클라우드 상시 가동**한다. 상세 명세·결정 근거는 PRD §9.4, 작업 시 자동 로드되는 규칙은 `.claude/rules/infra.md`.

- **Docker + Docker Compose**: 멀티스테이지(백엔드 Gradle→JRE, 프론트 Node→Nginx). compose 서비스 = `mysql / backend / frontend(nginx)`. 업로드 파일·MySQL 데이터는 **named volume**으로 영속화한다(컨테이너 재시작에도 보존).
- **CI/CD = GitHub Actions**: 빌드·테스트 → `buildx`로 **arm64** 이미지 빌드 → **ghcr.io** 푸시 → VM에 SSH로 `docker compose pull && up -d` + Flyway 적용.
- **배포 = Oracle Cloud Always Free**(Ampere A1, **ARM/arm64**) VM. ⚠️ VM이 ARM이므로 이미지를 반드시 arm64로 빌드한다(x86 러너에서는 buildx/QEMU).
- **단일 VM 전제**: 관리자 세션(메모리)·디스크 파일 저장은 단일 인스턴스 기준. 다중화는 범위 밖.

### 데이터 모델 & API

논리 ERD(PRD §10)는 `member`/`admin`을 액터로, 4종 콘텐츠 엔티티(`notice`, `free_post`, `gallery`, `inquiry`)와 `comment`·`attachment`·`gallery_image`·`category`로 구성된다. 카테고리는 **사전 등록된 관리데이터**이며 카테고리 관리 UI는 범위 밖이다. 관리자 비밀번호는 MySQL `SHA2`로 저장한다.

## 빌드 & 테스트 명령

아직 없음 — `build.gradle`, `package.json`, `Dockerfile`, `docker-compose.yml`, `.github/workflows/`가 저장소에 없다. 다음을 스캐폴딩할 때 이 파일에 실제 명령(빌드/린트/테스트/`docker compose` 기동)을 추가한다.

- 백엔드(Gradle) + MyBatis 매퍼 + Flyway 마이그레이션
- 프론트(npm, 단일 React)
- Docker(멀티스테이지) + `docker-compose.yml`
- GitHub Actions 워크플로(CI → ghcr.io → VM 배포)

## 작업 진행 권장 (PRD §13 마일스톤)

M1 기반 구축 → M2 사용자 인증 → M3 공지/자유 → M4 갤러리/문의 → M5 관리자 → M6 안정화. 게시판 4종의 공통 로직(목록·검색·페이징)은 처음부터 재사용 가능하게 설계한다.

## Git 컨벤션

커밋·브랜치·PR 규칙은 **`git-conventions.md`** 에 있다. **커밋·PR을 만들기 전에 이 문서를 읽고 그대로 따른다.** 핵심만:

- **커밋 메시지**: Conventional Commits + 한글 본문. `<type>: <한글 요약>`, scope 없음, 제목에 마침표 없음. type = feat/fix/docs/refactor/style/test/chore/ci/infra.
- **메시지에 넣지 않는 것**: 검증/실행 결과 줄, 추적 트레일러(`Refs:` 등), **공동저자 트레일러(`Co-Authored-By:`)**, 변경 파일 목록. → 이 저장소에서는 `Co-Authored-By` 트레일러를 붙이지 않는다(프로젝트 컨벤션이 기본 동작보다 우선).
- **커밋 분리**: 한 커밋 = 한 논리적 변경. 기능(feat)과 문서(docs)·잡일(chore)은 따로 커밋.
- **브랜치**: base = `main`. 작업은 `<type>/<요약-kebab>` 브랜치에서 하고 **`main`에 직접 커밋하지 않는다**(PR로 머지).
- **커밋·push는 사용자가 요청할 때만.** 훅/서명 우회(`--no-verify` 등) 금지(명시 요청 시 제외).
