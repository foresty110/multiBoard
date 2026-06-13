# M1 기반 구축 — 설계 문서

- 작성일: 2026-06-13
- 대상 마일스톤: **M1 기반 구축** (PRD §13)
- 근거: PRD.md(단일 진실 공급원), CLAUDE.md, 기획서.pdf
- 상태: 승인됨 → writing-plans 단계로 전환 예정

## 0. 목표와 완료 기준 (DoD)

M1은 코드 생성이 아니라 **이후 모든 마일스톤이 올라설 기반**을 만든다. 산출물: 프로젝트 셋업 · Docker/Compose · Flyway 스키마 · GitHub Actions CI 골격 · 공통 레이아웃/인증 골격.

**완료 기준 (로컬 `docker compose up` 기동까지):**

- [ ] `docker compose up` → mysql + backend + frontend 정상 기동
- [ ] `GET /api/v1/health` → `{status:"UP"}`
- [ ] Flyway V1(member/admin/category) + 시드 데이터 적용 확인
- [ ] 보호 경로 미인증 시 401, 두 SecurityFilterChain 분리 동작
- [ ] 브라우저에서 사용자 홈 / `/admin` placeholder 렌더링, axios 2개 연결 확인
- [ ] `./gradlew build test` + `npm run build` CI 통과

> 범위 밖(후속 마일스톤): arm64 buildx → ghcr.io 푸시 → Oracle Cloud VM 실제 배포. 실제 로그인/회원가입 로직(M2/M5). 게시판 4종 테이블·기능(M3/M4).

## 1. 확정된 핵심 결정 (브레인스토밍 결과)

| # | 결정 | 비고 |
|---|------|------|
| D1 | M1 DoD = 로컬 `docker compose up` 기동까지 | CI는 빌드/테스트까지만 |
| D2 | Flyway V1 = `member` + `admin` + `category` | 게시판 4종·`refresh_token`은 M2~M4에서 V2,V3…로 누적 |
| D3 | Java 17 LTS + Spring Boot 3.x | arm64 호환 |
| D4 | 인증 = 분리된 시큐리티 골격 | 두 FilterChain + JWT 뼈대 + BCrypt/SHA2 두 인코더 + axios 2개. 실제 로그인은 M2/M5 |
| D5 | 프론트 = 단일 React + 라우트 분리(접근법 A) + **Vite** | `/admin/*`는 lazy-load 코드 스플리팅 |
| D6 | 시드 = category 기본분류 + 관리자 1계정(SHA2) 포함 | 로컬 기동 즉시 인증/데이터 골격 확인 가능 |
| D7 | 테스트 DB = **H2 (MODE=MySQL)** | 매퍼 단위 테스트용. Flyway 실 검증은 docker compose 실제 MySQL |

스택 정리: **MySQL(DB) + MyBatis(영속성) + Flyway(스키마 마이그레이션)** — 셋 다 사용. MyBatis와 MySQL은 택일이 아니라 층이 다르다(앱 → MyBatis 매퍼 → JDBC → MySQL).

## 2. 디렉토리 구조 (모노레포)

```
multiBoard/
├─ backend/                  # Spring Boot 3 + Java 17 + Gradle
│  ├─ build.gradle, settings.gradle, gradlew
│  └─ src/main/
│     ├─ java/com/ebrain/multiboard/
│     │  ├─ MultiBoardApplication.java
│     │  ├─ common/config/      # SecurityConfig(두 체인), MyBatisConfig
│     │  ├─ common/security/    # JWT 유틸/필터 뼈대, 두 PasswordEncoder 빈
│     │  └─ health/             # HealthController (/api/v1/health)
│     └─ resources/
│        ├─ application.yml
│        ├─ db/migration/       # Flyway: V1__init.sql, V2__seed.sql
│        └─ mapper/             # MyBatis XML 매퍼 (M1엔 예시/빈 디렉토리)
├─ frontend/                 # 단일 React (Vite + TypeScript)
│  └─ src/
│     ├─ main.tsx, App.tsx
│     ├─ routes/                # / (user SPA), /admin/* (lazy)
│     └─ lib/http/  tokenClient.ts  sessionClient.ts   # axios 2개
├─ docker-compose.yml        # mysql / backend / frontend(nginx)
├─ .github/workflows/ci.yml  # build + test (M1 범위)
├─ .env.example
└─ (기존) PRD.md, CLAUDE.md, git-conventions.md, 기획서.pdf
```

## 3. 백엔드 골격

- **Spring Boot 3.x / Java 17 / Gradle 8.x**
- 의존성: `spring-boot-starter-web`, `spring-boot-starter-security`, `spring-boot-starter-validation`, `mybatis-spring-boot-starter`, `flyway-core` + `flyway-mysql`, `mysql-connector-j`, `jjwt`(JWT), 테스트 `spring-boot-starter-test`, H2(test).
- **SecurityConfig — FilterChain 2개 분리** (`@Order`로 우선순위):
  - `/api/admin/**` → **세션 기반** 체인. `SessionCreationPolicy.IF_REQUIRED`, 세션 30분, 쿠키.
  - 그 외 `/api/**` → **JWT Bearer** 체인. `STATELESS`, JWT 인증 필터 장착.
  - M1에선 `/api/v1/health`, `/api/admin/login`(stub) 등 최소 경로만 `permitAll`, 나머지 `authenticated`로 막아 **구조만** 검증.
- **두 PasswordEncoder 빈**: `userPasswordEncoder` = BCrypt, `adminPasswordEncoder` = SHA2. 혼용 방지 위해 명시적 `@Qualifier`.
- **JWT 유틸/필터 뼈대**: 토큰 생성·검증 유틸 + `OncePerRequestFilter` 스켈레톤. 실제 발급은 M2.
- **HealthController**: `GET /api/v1/health` → `{status:"UP"}`.

## 4. Flyway 초기 스키마

### V1__init.sql (PRD §10 ERD 기준, member + admin + category)

```sql
-- V1__init.sql  (MySQL 8, utf8mb4)

CREATE TABLE member (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  login_id    VARCHAR(50)  NOT NULL,
  password    VARCHAR(100) NOT NULL,          -- BCrypt 해시(60자)
  name        VARCHAR(50)  NOT NULL,
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uq_member_login_id (login_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE admin (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  login_id    VARCHAR(50)  NOT NULL,
  password    VARCHAR(64)  NOT NULL,          -- SHA2-256 hex(64자)
  name        VARCHAR(50)  NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uq_admin_login_id (login_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE category (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  board_type  VARCHAR(20)  NOT NULL,          -- notice / free / gallery
  name        VARCHAR(50)  NOT NULL,
  use_yn      CHAR(1)      NOT NULL DEFAULT 'Y',
  PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
```

### V2__seed.sql (시드 — 결정 D6)

- `category` 기본 분류(board_type별 notice/free/gallery) — "사전 등록 관리데이터"(CLAUDE.md, 카테고리 관리 UI는 범위 밖).
- `admin` 1계정 — 비밀번호는 MySQL `SHA2(...)`로 저장(PRD §10). 로컬 기동 검증용.

## 5. 프론트 골격 (Vite React, 접근법 A)

- **Vite + React + TypeScript**. React Router로 분리:
  - `/` 이하 → 사용자 SPA 영역
  - `/admin/*` → `React.lazy` 코드 스플리팅(관리자 번들 독립 = "MPA 성격")
- **axios 인스턴스 2개** (`lib/http/`):
  - `tokenClient` — baseURL `/api/v1`. 요청 인터셉터로 LocalStorage Access-token을 `Authorization: Bearer` 부착. 401 시 Refresh 재발급 훅 자리(M2 구현).
  - `sessionClient` — baseURL `/api`. `withCredentials: true`(세션 쿠키). `/api/admin/**`용.
- M1 화면: 사용자 빈 홈 + `/admin` 빈 대시보드 placeholder(헬스체크 호출로 백엔드 연결 확인). 공통 레이아웃 뼈대만.

## 6. Docker / Compose

- **멀티스테이지 Dockerfile 2개**:
  - `backend/Dockerfile`: `gradle:8-jdk17`(빌드) → `eclipse-temurin:17-jre`(런타임). jar 실행.
  - `frontend/Dockerfile`: `node:22`(Vite 빌드) → `nginx:alpine`(정적 서빙 + `/api` 리버스 프록시 → backend).
- **docker-compose.yml** 서비스 3개:
  - `mysql`(8.x) — named volume `mysql-data`, 헬스체크.
  - `backend` — `depends_on: mysql(healthy)`, Flyway 기동 시 마이그레이션 적용. 업로드용 named volume `uploads`(M3+ 대비 미리 마운트).
  - `frontend` — nginx, 80 노출, `depends_on: backend`.
- `.env.example`로 DB 접속·JWT secret 등 환경변수 분리(secret은 커밋 금지, `.gitignore`).

## 7. CI 골격 (`.github/workflows/ci.yml`)

- 트리거: PR + main push.
- 잡: ① backend `./gradlew build test`(JDK 17), ② frontend `npm ci && npm run build`(+ lint).
- M1 범위는 **빌드·테스트 통과까지만**. arm64 buildx → ghcr.io 푸시 → VM 배포 스텝은 주석 골격으로 자리만 남기고 후속 마일스톤에서 활성화.

## 8. 테스트 전략 (TDD)

M1은 스캐폴딩이라 테스트가 얇지만, 검증 가능한 최소 테스트를 둔다:

- 백엔드:
  - `HealthController` 통합 테스트(`GET /api/v1/health` → 200 `UP`).
  - SecurityConfig 스모크(보호 경로 401 / `permitAll` 경로 200).
  - MyBatis 매퍼 단위 테스트는 **H2(MODE=MySQL)** 위에서 H2용 테스트 스키마로 실행.
- 프론트: axios 인스턴스의 baseURL/헤더/`withCredentials` 설정 단위 테스트(Vitest).

> **H2 제약(결정 D7)**: `V1__init.sql`의 `ENGINE=InnoDB`, `CHARSET=utf8mb4` 등 MySQL 전용 구문은 H2가 파싱하지 못한다. 따라서 Flyway 마이그레이션 자체의 정확성(InnoDB/utf8mb4 포함)은 H2로 검증하지 않고, 로컬 `docker compose`의 실제 MySQL 기동(DoD)에서 확인한다.

## 9. 후속 작업 연결

M1 완료 후: M2(사용자 인증) → JWT 발급/회원가입, `refresh_token` 테이블 V3. 게시판 공통 로직(목록·검색·페이징)은 M3부터지만, M1의 공통 레이아웃·응답 포맷·예외 처리 골격을 재사용 가능하게 설계해 둔다.
