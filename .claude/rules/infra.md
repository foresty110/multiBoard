---
paths:
  - "**/Dockerfile"
  - "**/docker-compose*.yml"
  - "**/.dockerignore"
  - "**/.github/workflows/*.yml"
  - "**/*[Mm]apper*.xml"
  - "**/*[Mm]apper*.java"
  - "**/db/migration/*.sql"
  - "**/application*.yml"
  - "**/application*.properties"
---

# 인프라 / 배포 / 영속성 — 작업 규칙

> 출처: `PRD.md` §9.1·§9.4·§12, 부록 A #11·#12. 결정 사항이며 임의로 바꾸지 않는다(변경 필요 시 PRD부터 갱신).

## 영속성 (MyBatis + Flyway)

- **MyBatis 확정, JPA 미사용.** `@Mapper` 인터페이스 + `resources/mapper/*.xml` 매퍼. JPA/Hibernate 의존성·어노테이션을 도입하지 않는다.
- **스키마는 Flyway가 단일 권위.** MyBatis는 자동 DDL이 없으므로, 테이블 추가·변경은 반드시 `resources/db/migration/V{n}__{desc}.sql` 마이그레이션으로 한다. 적용된 마이그레이션은 수정하지 말고 새 버전을 추가한다.
- **시드 데이터**: 카테고리(관리데이터)·관리자 계정은 마이그레이션/시드로 넣는다. 관리자 비번 = **SHA2**, 사용자 비번 = **BCrypt**(PRD §9.1).
- 목록은 DB 레벨 페이징(LIMIT/OFFSET), 검색·정렬 인덱스 활용(PRD §7).

## 컨테이너 (Docker / Compose)

- **멀티스테이지 빌드**: 백엔드 = `gradle:jdk21` 빌드 → `eclipse-temurin:21-jre` 실행. 프론트 = `node` 빌드 → `nginx:alpine` 정적 서빙 + `/api` 리버스 프록시.
- **compose 서비스**: `mysql` / `backend` / `frontend(nginx)`.
- **영속 볼륨 필수**: `mysql-data`(DB), `uploads`(첨부·갤러리 이미지). 파일은 디스크 저장이므로 볼륨이 없으면 재시작 시 유실된다.
- **시크릿은 커밋 금지**: DB 자격증명·JWT 서명키는 VM의 `.env`로 주입. 레포에는 `.env.example`만.

## CI/CD (GitHub Actions) — `.github/workflows/`

1. **CI** (PR + main): 백엔드 `./gradlew build`(매퍼 테스트는 MySQL 서비스 컨테이너 또는 Testcontainers), 프론트 `npm ci && npm run build` + lint/test.
2. **이미지 빌드** (main): `docker buildx`로 **arm64** 이미지 빌드 → **ghcr.io** 푸시.
3. **배포** (main): VM SSH(`appleboy/ssh-action`) → `docker compose pull && docker compose up -d` → Flyway 적용 → 미사용 이미지 prune.

## 배포 타깃 — Oracle Cloud Always Free

- Ampere A1 = **ARM(arm64)** VM. ⚠️ 이미지를 반드시 arm64로 빌드한다. GitHub Actions 러너는 x86이므로 `buildx`(QEMU) 또는 `platforms: linux/arm64` 지정.
- **단일 VM 전제**: 관리자 세션(메모리)·디스크 파일 저장은 단일 인스턴스에서만 정상 동작. 다중 인스턴스 확장은 현 범위 밖(공유 세션 저장소·오브젝트 스토리지 필요).
- 상시 가동이 목적 — 로컬 PC 상태와 무관하게 24/7 동작해야 한다.
