# M2 사용자 인증 — 설계 문서

- 작성일: 2026-06-13
- 대상 마일스톤: **M2 사용자 인증** (PRD §13) — 회원가입(유효성) · 로그인(토큰) · 메인페이지
- 근거: PRD.md(단일 진실 공급원) §6.2·§6.3·§8.1·§10·§11·부록 A #2·#4·#9, CLAUDE.md, 기획서 p.4~6
- 상태: **승인됨** — 결정 확정 완료(PRD 부록 A #13~#16). writing-plans 단계로 전환. M1 머지 전까지 M1 설계에 고정(pin).
- 베이스 브랜치: `feat/m1-foundation` 기반 `feat/m2-auth` (M1이 main 머지되면 rebase)

---

## 0. 목표와 완료 기준 (DoD)

M2는 **비회원 → 회원 전환과 인증 세션 유지**를 끝까지 동작시키고, 그 위에 인증 상태를 반영하는 **메인페이지 셸**을 올린다. M1이 남긴 인증 골격(JWT 뼈대·BCrypt 인코더·member 테이블·axios 2개)에 실제 로직을 채운다.

**완료 기준:**

- [ ] 회원가입: §8.1 규칙을 **클라이언트·서버 동일** 검증, 통과 시 BCrypt 해시로 `member` 저장 (FR-AUTH-03·04)
- [ ] 아이디 중복확인 + 사용불가 아이디 필터링 동작 (FR-AUTH-03, §8.1)
- [ ] 로그인: ID/PW 검증 → **JWT Access(1h)+Refresh(14d)** 발급, Access는 LocalStorage 저장 (FR-AUTH-01, 부록 A #2)
- [ ] `JwtAuthenticationFilter`가 Bearer 토큰 검증 성공 시 `SecurityContext`에 인증 주입 → 보호 API 통과
- [ ] Access 만료 시 `tokenClient`가 Refresh로 재발급 후 원요청 재시도, Refresh 만료 시 재로그인 유도
- [ ] 로그아웃: Refresh 폐기 + LocalStorage 정리, GNB 상태 갱신
- [ ] GNB: 미로그인 시 `로그인/회원가입`, 로그인 시 `{이름}님 안녕하세요! + 로그아웃` (FR-CM-02)
- [ ] 메인페이지 셸 + "나의 문의내역" 로그인 체크 라우팅 패턴 (FR-MAIN-05의 라우팅 부분)
- [ ] 백엔드/프론트 테스트 통과, `docker compose up`에서 회원가입→로그인→보호요청 수동 검증

> **범위 밖(후속):** 메인페이지의 4종 게시판 최신글 요약(FR-MAIN-01~04)은 게시판 테이블/API가 생기는 **M3/M4 의존** → M2는 영역(셸)만 만들고 데이터 연결은 후속(§7). 관리자 로그인/세션은 M5.

---

## 1. 결정 (확정 완료 — PRD 부록 A #13~#16에 기록)

| # | 결정 | 비고 |
|---|------|------|
| D1 | 인증 엔드포인트는 `/api/v1/auth/**`로 통일 | M1 `tokenClient` baseURL=`/api/v1`, health=`/api/v1/health`와 정합. PRD §11 정정 완료(부록 A #13) |
| D2 | JWT 클레임: `sub`=member.id, 부가 `loginId`,`name` | 필터가 이 클레임으로 인증 주체 구성 |
| D3 | 로그인 응답 바디 = `{ accessToken, refreshToken, member:{id,loginId,name} }` | 프론트가 이름 표시(FR-CM-02)·토큰 저장에 사용 |
| D4 | Refresh 저장 = **클라이언트 LocalStorage** + 서버 `refresh_token` 테이블(폐기·검증용) | 확정(부록 A #14). 토큰 기반 SPA 전제와 정합 |
| D5 | Refresh 회전(rotation): 재발급 시 기존 Refresh 폐기 후 신규 발급 | 탈취 내성. `refresh_token` 행 교체(부록 A #14) |
| D6 | 사용불가 아이디 = **Flyway 시드 테이블** `reserved_login_id` | 관리데이터(§8.1). 확정(부록 A #15) |
| D7 | Flyway 다음 버전 = **V3** | M1이 V1(init)/V2(seed) 사용. M2는 `V3__auth.sql`(refresh_token + reserved_login_id) |
| D8 | 메인페이지 M2 범위 = GNB + 인증 상태 + 4영역 **셸/플레이스홀더** | 게시판 요약 데이터는 M3/M4에서 채움(부록 A #16, §7) |
| D9 | 로그인 유도 패턴(redirect-after-login)을 M2 공통 인프라로 구축 | FR-FREE-02·FR-QNA-03·FR-MAIN-05가 공유. `?redirect=` 또는 location state |

---

## 2. M1 의존 지점 (이 스펙이 올라타는 골격)

M2는 새로 만들기보다 M1 골격을 **완성**한다. 시그니처가 바뀌면 아래 표와 본 스펙을 함께 갱신한다.

| M1 산출물 (위치) | M2에서 하는 일 |
|---|---|
| `JwtTokenProvider` (common/security) | `createAccessToken`에 클레임(D2) 추가, `createRefreshToken`·`getSubject`/`parse` 추가 |
| `JwtAuthenticationFilter` | Bearer 검증 성공 시 `SecurityContextHolder`에 `Authentication` 주입(현재 추출만) |
| `SecurityConfig` 사용자 체인(`/api/**`, STATELESS) | `/api/v1/auth/**` permitAll 추가, 그 외 `authenticated` 유지 |
| `userPasswordEncoder` (BCrypt 빈) | 회원가입 해시·로그인 매칭에 사용 |
| `member` 테이블 (V1) | `MemberMapper`(insert/findByLoginId/existsByLoginId) 추가 |
| `tokenClient` (요청 인터셉터) | **응답 인터셉터** 추가: 401→refresh→재시도 (M1 주석 자리) |
| `HomePage` (placeholder) | GNB + 인증 상태 + 게시판 영역 셸로 확장 |
| `refresh_token` 테이블 (PRD §10, 아직 미생성) | V3에서 생성 |

---

## 3. 백엔드 설계

### 3.1 패키지 (M1 구조 연장)

```
com.ebrain.multiboard/
├─ auth/
│  ├─ AuthController.java        # /api/v1/auth/* (signup, check-id, login, refresh, logout)
│  ├─ AuthService.java           # 가입·로그인·재발급·로그아웃 트랜잭션
│  ├─ dto/ (SignupRequest, LoginRequest, LoginResponse, ...)  # Bean Validation 애너테이션
│  └─ RefreshToken.java + RefreshTokenMapper(.java/.xml)
├─ member/
│  ├─ Member.java                # record (V1 컬럼 매핑)
│  └─ MemberMapper(.java/.xml)   # insert / findByLoginId / existsByLoginId
├─ common/
│  ├─ security/  (JwtTokenProvider, JwtAuthenticationFilter — 완성)
│  ├─ validation/ (아이디·비밀번호 커스텀 제약 — 클라이언트와 동일 규칙)
│  └─ error/ (전역 예외 핸들러 + 표준 에러 응답 포맷)
```

### 3.2 엔드포인트 (D1)

| 메서드 | 경로 | 동작 | 권한 |
|---|---|---|---|
| POST | `/api/v1/auth/signup` | §8.1 서버검증 → BCrypt → member insert | Guest |
| GET | `/api/v1/auth/check-id?loginId=` | 형식·사용불가·중복 검사 → `{available:boolean, reason?}` | Guest |
| POST | `/api/v1/auth/login` | BCrypt 매칭 → Access+Refresh 발급, refresh_token 저장 | Guest |
| POST | `/api/v1/auth/refresh` | Refresh 유효성(존재·미만료·미폐기) → 회전 후 신규 Access(+Refresh) | Refresh 보유 |
| POST | `/api/v1/auth/logout` | 해당 Refresh 폐기 | Member |

### 3.3 검증 (서버 = 클라이언트, §8.1 / 부록 A #9)

- **아이디**: 4자 이상 12자 미만 · 영문+숫자 포함 · `-`,`_` 제외 특수문자 불가 · 사용불가 아이디(reserved) 아님 · 중복 아님.
- **비밀번호**: 4자 이상 12자 미만 · 아이디와 동일 문자열 불가 · **동일 문자 3회 이상 연속 불가(`aaa`)** · 순차 문자(`abc`/`123`)는 제한하지 않음(부록 A #9).
- **비밀번호 확인**: 비밀번호와 일치. **이름**: 2자 이상 5자 미만.
- 실패 시 필드별 메시지를 표준 에러 포맷으로 반환. 중복확인 미실행은 프론트에서만 막아도 무방(FR-AUTH-04).

### 3.4 JWT (부록 A #2)

- Access 유효 3600s, Refresh 1209600s (M1 `application.yml`에 이미 존재).
- 필터: `Authorization: Bearer` → `validate` → 성공 시 member principal로 `SecurityContext` 채움. 실패/무토큰은 통과시키되 보호 경로는 체인이 401.
- 로그인/재발급 시 `refresh_token`에 (member_id, token, expires_at) 저장, 회전 시 교체(D5).

---

## 4. Flyway — V3 (D7)

`backend/src/main/resources/db/migration/V3__auth.sql`

- `refresh_token` (PRD §10): id, member_id(FK→member), token, expires_at, created_at + member_id 인덱스.
- `reserved_login_id` (D6): id, login_id(UQ) + 시드(예: admin, administrator, root, system 등 운영 정책값).

> 테스트는 H2(MODE=MySQL)라 Flyway 미적용(M1 D7). 두 테이블의 H2 호환 DDL을 `schema-h2.sql`에 추가해 매퍼 단위 테스트가 읽게 한다.

---

## 5. 프론트 설계 (단일 React, 사용자 영역)

### 5.1 화면 (기획서 p.4~6)

- **로그인** (`/login`, p.5): ID/PW → 성공 시 Access·Refresh 저장, 직전 위치(redirect)로 복귀. 회원가입 이동 링크.
- **회원가입** (`/signup`, p.6): 아이디(+중복확인 버튼)/비밀번호/비밀번호 확인/이름. **클라이언트 검증 = §8.1**(서버와 동일 로직 공유 모듈). 중복확인 미실행 시 제출 차단.
- **메인페이지** (`/`, p.4): GNB(전체 메뉴 + 인증 상태) + 공지/자유/갤러리/문의 4영역 셸 + "나의 문의내역" 링크. 데이터는 §7.

### 5.2 인증 상태 & HTTP

- **auth 스토어**(Context 또는 경량 store): `{member, isAuthenticated}` + login/logout 액션. 새로고침 시 LocalStorage Access로 복원.
- **`tokenClient` 응답 인터셉터**: 401 → `/auth/refresh` 1회 시도 → 성공 시 원요청 재시도, 실패 시 토큰 정리 + 로그인 이동(동시 401 큐잉으로 중복 refresh 방지).
- **로그인 유도(D9)**: 보호 동작 진입 시 미로그인이면 `/login?redirect=<원경로>`로 보내고, 로그인 후 복귀. FR-FREE-02·FR-QNA-03·FR-MAIN-05가 재사용.

### 5.3 검증 규칙 공유

`shared/validation`(프론트) ↔ 백엔드 커스텀 제약이 **동일 규칙**을 구현(§8.1). 한쪽만 바꾸지 않도록 규칙을 한 표로 고정(§3.3).

---

## 6. 메인페이지 범위와 교차 마일스톤 의존 (중요)

FR-MAIN-01~04(공지 5·자유 5·갤러리 3·문의 5 최신글 요약)는 **각 게시판 테이블/목록 API에 의존**하는데, 그 테이블은 M3(공지/자유)·M4(갤러리/문의)에서 생긴다. 따라서:

- **M2 산출물**: 메인페이지 레이아웃 + GNB + 인증 상태(FR-CM-01·02·03) + "나의 문의내역" 로그인 체크 라우팅(FR-MAIN-05의 인증 흐름). 4영역은 빈 셸/스켈레톤.
- **M3/M4 산출물**: 각 영역에 실제 최신글·New·아이콘 데이터 연결.

> 이 분리를 명시하지 않으면 M2에서 메인페이지를 "완성"으로 착각해 게시판 미구현 상태의 mock을 만들게 된다. mock 대신 **빈 셸 + 후속 연결 지점**으로 둔다.

---

## 7. 테스트 전략 (TDD)

- 백엔드:
  - 검증 단위 테스트(§3.3 경계값: 아이디 3/4/11/12자, `aaa` 연속, 아이디=비번 등).
  - `AuthService`: 가입(BCrypt 저장)·로그인(매칭/실패)·refresh 회전·logout 폐기.
  - 매퍼(`MemberMapper`,`RefreshTokenMapper`) H2 단위 테스트(schema-h2.sql 확장).
  - 필터 통합: 유효 Bearer → 보호 경로 200, 무효 → 401.
- 프론트(Vitest):
  - 회원가입 검증 규칙(서버와 동일 케이스).
  - `tokenClient` 401→refresh→retry 인터셉터.
  - GNB 인증 상태 분기 렌더링(FR-CM-02).

---

## 8. 후속 연결

- M3/M4: 메인페이지 4영역 데이터 연결, 게시판 쓰기에서 로그인 유도 패턴(D9) 재사용.
- M5: 관리자 로그인(세션)·SHA2 매칭 — M2의 사용자 JWT와 **별 체인**으로 이미 분리됨(M1 D4).

---

## 9. 결정 확정 결과 (모두 해소됨)

| 항목 | 확정 | 기록 |
|------|------|------|
| 인증 경로 | `/api/v1/auth/**`로 통일, PRD §11 정정 | 부록 A #13 |
| Refresh 저장 | **LocalStorage** + 서버 `refresh_token` 테이블, 재발급 시 회전 | 부록 A #14 |
| 사용불가 아이디 | Flyway 시드 테이블 `reserved_login_id` | 부록 A #15 |
| 메인페이지 범위 | M2는 셸까지, 요약 데이터는 M3/M4 | 부록 A #16 |
| 로그인 응답·회전 | 응답 바디에 Access·Refresh·member 포함(D3), 재발급 시 Refresh도 회전(D5) | — |

> 초기 `reserved_login_id` 시드 목록은 운영 정책값(예: admin, administrator, root, system, master, manager)을 구현 계획 V3 시드에 둔다.
