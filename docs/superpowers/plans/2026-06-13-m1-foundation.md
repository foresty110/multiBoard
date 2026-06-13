# M1 기반 구축 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 공지/자유/갤러리/문의 멀티 게시판 앱의 기반(백엔드·프론트·인프라 골격)을 만들어 로컬 `docker compose up`으로 mysql+backend+frontend가 기동하고 `/api/v1/health`가 응답하게 한다.

**Architecture:** Spring Boot 3(Java 17) REST 백엔드 + MyBatis(영속성) + Flyway(스키마) + MySQL. 단일 React(Vite) 프론트에서 사용자 SPA(`/`)와 관리자(`/admin/*`, lazy)를 라우트로 분리. 사용자=JWT Bearer, 관리자=세션의 **두 인증 모델을 SecurityFilterChain 2개로 분리**해 처음부터 섞이지 않게 한다. Docker 멀티스테이지 + compose로 로컬 기동.

**Tech Stack:** Java 17, Spring Boot 3.3.x, Gradle 8.10, MyBatis(mybatis-spring-boot-starter 3.0.3), Flyway 10.x, jjwt 0.12.6, MySQL 8.0, H2(test), Vite 5 + React 18 + TypeScript, react-router-dom 6, axios 1.x, Vitest.

**참고 스펙:** `docs/superpowers/specs/2026-06-13-m1-foundation-design.md` / 합격 기준은 PRD §13 M1, 그리고 각 FR.

---

## 작업 규약 (모든 Task 공통)

- 브랜치: `feat/m1-foundation`(이미 생성됨). main 직접 커밋 금지.
- 커밋 메시지: Conventional Commits + 한글 본문. `<type>: <한글 요약>`, scope 없음, 제목 마침표 없음. **`Co-Authored-By` 트레일러·파일 목록·검증 결과 줄을 넣지 않는다**(`git-conventions.md`).
- 한 커밋 = 한 논리적 변경.
- 커밋·push는 사용자가 요청할 때만. (이 계획의 `git commit` 스텝은 실행자가 사용자 승인 흐름 안에서 수행)
- TDD: 동작이 있는 Task는 실패 테스트 → 구현 → 통과 순. 순수 스캐폴딩/설정 Task는 빌드·기동으로 검증.

---

## 파일 구조 (이 계획이 만드는 것)

```
multiBoard/
├─ backend/
│  ├─ build.gradle, settings.gradle, gradlew, gradle/wrapper/...
│  ├─ Dockerfile
│  └─ src/
│     ├─ main/java/com/ebrain/multiboard/
│     │  ├─ MultiBoardApplication.java
│     │  ├─ health/HealthController.java
│     │  ├─ common/config/SecurityConfig.java
│     │  ├─ common/config/PasswordEncoderConfig.java
│     │  ├─ common/security/JwtTokenProvider.java
│     │  ├─ common/security/JwtAuthenticationFilter.java
│     │  ├─ category/Category.java
│     │  └─ category/CategoryMapper.java
│     ├─ main/resources/
│     │  ├─ application.yml
│     │  ├─ db/migration/V1__init.sql
│     │  ├─ db/migration/V2__seed.sql
│     │  └─ mapper/CategoryMapper.xml
│     └─ test/
│        ├─ java/com/ebrain/multiboard/
│        │  ├─ health/HealthControllerTest.java
│        │  ├─ common/config/SecurityConfigTest.java
│        │  └─ category/CategoryMapperTest.java
│        └─ resources/
│           ├─ application.yml      # H2(MODE=MySQL), flyway off
│           └─ schema-h2.sql        # 테스트용 category 스키마+시드
├─ frontend/
│  ├─ Dockerfile, nginx.conf, package.json, vite.config.ts, tsconfig*.json
│  └─ src/
│     ├─ main.tsx, App.tsx
│     ├─ routes/HomePage.tsx
│     ├─ routes/admin/AdminApp.tsx
│     ├─ lib/http/tokenClient.ts
│     ├─ lib/http/sessionClient.ts
│     ├─ lib/http/tokenClient.test.ts
│     ├─ routes/HomePage.test.tsx
│     └─ test/setup.ts
├─ docker-compose.yml
├─ .env.example
└─ .github/workflows/ci.yml
```

---

## Phase A — 백엔드 골격

### Task 1: 백엔드 Spring Boot 프로젝트 스캐폴딩

**Files:**
- Create: `backend/build.gradle`
- Create: `backend/settings.gradle`
- Create: `backend/src/main/java/com/ebrain/multiboard/MultiBoardApplication.java`
- Create: `backend/src/main/resources/application.yml`
- Create: `backend/gradlew` 외 wrapper (명령으로 생성)

- [ ] **Step 1: `backend/settings.gradle` 작성**

```groovy
rootProject.name = 'multiboard'
```

- [ ] **Step 2: `backend/build.gradle` 작성**

```groovy
plugins {
    id 'java'
    id 'org.springframework.boot' version '3.3.5'
    id 'io.spring.dependency-management' version '1.1.6'
}

group = 'com.ebrain'
version = '0.0.1-SNAPSHOT'

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(17)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation 'org.springframework.boot:spring-boot-starter-web'
    implementation 'org.springframework.boot:spring-boot-starter-security'
    implementation 'org.springframework.boot:spring-boot-starter-validation'
    implementation 'org.mybatis.spring.boot:mybatis-spring-boot-starter:3.0.3'
    implementation 'org.flywaydb:flyway-core'
    implementation 'org.flywaydb:flyway-mysql'
    runtimeOnly 'com.mysql:mysql-connector-j'

    implementation 'io.jsonwebtoken:jjwt-api:0.12.6'
    runtimeOnly 'io.jsonwebtoken:jjwt-impl:0.12.6'
    runtimeOnly 'io.jsonwebtoken:jjwt-jackson:0.12.6'

    testImplementation 'org.springframework.boot:spring-boot-starter-test'
    testImplementation 'org.springframework.security:spring-security-test'
    testImplementation 'org.mybatis.spring.boot:mybatis-spring-boot-starter-test:3.0.3'
    testRuntimeOnly 'com.h2database:h2'
    testRuntimeOnly 'org.junit.platform:junit-platform-launcher'
}

tasks.named('test') {
    useJUnitPlatform()
}
```

> Spring Boot 3.2+ 는 컴파일 시 `-parameters`를 기본 활성화하므로 MyBatis record 생성자 매핑이 동작한다.

- [ ] **Step 3: `MultiBoardApplication.java` 작성**

`backend/src/main/java/com/ebrain/multiboard/MultiBoardApplication.java`

```java
package com.ebrain.multiboard;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("com.ebrain.multiboard")
public class MultiBoardApplication {
    public static void main(String[] args) {
        SpringApplication.run(MultiBoardApplication.class, args);
    }
}
```

- [ ] **Step 4: `application.yml`(운영/로컬) 작성**

`backend/src/main/resources/application.yml`

```yaml
spring:
  application:
    name: multiboard
  datasource:
    url: jdbc:mysql://${DB_HOST:localhost}:${DB_PORT:3306}/${DB_NAME:multiboard}?serverTimezone=Asia/Seoul&characterEncoding=UTF-8
    username: ${DB_USERNAME:multiboard}
    password: ${DB_PASSWORD:multiboard}
    driver-class-name: com.mysql.cj.jdbc.Driver
  flyway:
    enabled: true
    locations: classpath:db/migration

mybatis:
  mapper-locations: classpath:mapper/*.xml
  configuration:
    map-underscore-to-camel-case: true

app:
  jwt:
    secret: ${JWT_SECRET:change-me-in-prod-this-is-a-dev-only-secret-key-min-32-bytes}
    access-token-validity-seconds: 3600
    refresh-token-validity-seconds: 1209600

server:
  port: 8080
```

- [ ] **Step 5: Gradle wrapper 생성**

Run (backend 디렉토리에서): `cd backend && gradle wrapper --gradle-version 8.10`
Expected: `backend/gradlew`, `backend/gradle/wrapper/gradle-wrapper.jar`, `gradle-wrapper.properties` 생성.
(로컬에 `gradle`이 없으면 SDKMAN `sdk install gradle 8.10` 후 실행, 또는 Spring Initializr로 동일 구조 생성)

- [ ] **Step 6: 컴파일 확인**

Run: `cd backend && ./gradlew compileJava`
Expected: `BUILD SUCCESSFUL`. (아직 테스트 없음)

- [ ] **Step 7: 커밋**

```bash
git add backend/build.gradle backend/settings.gradle backend/gradlew backend/gradle backend/src/main
git commit -m "chore: 백엔드 Spring Boot 프로젝트 스캐폴딩"
```

---

### Task 2: 헬스체크 API (TDD)

**Files:**
- Create: `backend/src/test/resources/application.yml`
- Create: `backend/src/test/resources/schema-h2.sql`
- Test: `backend/src/test/java/com/ebrain/multiboard/health/HealthControllerTest.java`
- Create: `backend/src/main/java/com/ebrain/multiboard/health/HealthController.java`

- [ ] **Step 1: 테스트 프로파일 리소스 작성 (이후 모든 테스트 공통)**

`backend/src/test/resources/application.yml` — 테스트는 H2(MODE=MySQL)에서 돌고 Flyway는 끈다(스펙 D7).

```yaml
spring:
  datasource:
    url: jdbc:h2:mem:testdb;MODE=MySQL;DB_CLOSE_DELAY=-1
    driver-class-name: org.h2.Driver
    username: sa
    password: ''
  sql:
    init:
      mode: always
      schema-locations: classpath:schema-h2.sql
  flyway:
    enabled: false

mybatis:
  mapper-locations: classpath:mapper/*.xml
  configuration:
    map-underscore-to-camel-case: true

app:
  jwt:
    secret: test-secret-key-that-is-at-least-32-bytes-long-1234567890
    access-token-validity-seconds: 3600
    refresh-token-validity-seconds: 1209600
```

`backend/src/test/resources/schema-h2.sql` — Flyway를 끈 테스트에서 매퍼가 읽을 테이블/시드(H2 호환 DDL).

```sql
CREATE TABLE IF NOT EXISTS category (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  board_type  VARCHAR(20)  NOT NULL,
  name        VARCHAR(50)  NOT NULL,
  use_yn      CHAR(1)      NOT NULL DEFAULT 'Y',
  PRIMARY KEY (id)
);

INSERT INTO category (board_type, name, use_yn) VALUES ('notice', '일반공지', 'Y');
INSERT INTO category (board_type, name, use_yn) VALUES ('free',   '자유',     'Y');
INSERT INTO category (board_type, name, use_yn) VALUES ('gallery','사진',     'Y');
```

- [ ] **Step 2: 실패 테스트 작성**

`backend/src/test/java/com/ebrain/multiboard/health/HealthControllerTest.java`

```java
package com.ebrain.multiboard.health;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class HealthControllerTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void health_returns_up() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
```

- [ ] **Step 3: 실패 확인**

Run: `cd backend && ./gradlew test --tests '*HealthControllerTest'`
Expected: FAIL — 현재 `/api/v1/health`가 없어 404(또는 컨텍스트 로드 후 404). (SecurityConfig가 아직 없으면 모든 요청 permitAll 기본값이므로 404가 정상)

- [ ] **Step 4: 구현**

`backend/src/main/java/com/ebrain/multiboard/health/HealthController.java`

```java
package com.ebrain.multiboard.health;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class HealthController {

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP");
    }
}
```

- [ ] **Step 5: 통과 확인**

Run: `cd backend && ./gradlew test --tests '*HealthControllerTest'`
Expected: PASS.

- [ ] **Step 6: 커밋**

```bash
git add backend/src/main/java/com/ebrain/multiboard/health backend/src/test
git commit -m "feat: 헬스체크 API 추가"
```

---

### Task 3: 사용자/관리자 분리 시큐리티 골격 (TDD)

두 SecurityFilterChain(관리자=세션 `/api/admin/**`, 사용자=JWT `/api/**`), 두 PasswordEncoder, JWT 유틸/필터 뼈대.

**Files:**
- Create: `backend/src/main/java/com/ebrain/multiboard/common/security/JwtTokenProvider.java`
- Create: `backend/src/main/java/com/ebrain/multiboard/common/security/JwtAuthenticationFilter.java`
- Create: `backend/src/main/java/com/ebrain/multiboard/common/config/PasswordEncoderConfig.java`
- Create: `backend/src/main/java/com/ebrain/multiboard/common/config/SecurityConfig.java`
- Test: `backend/src/test/java/com/ebrain/multiboard/common/config/SecurityConfigTest.java`

- [ ] **Step 1: 실패 테스트 작성**

`backend/src/test/java/com/ebrain/multiboard/common/config/SecurityConfigTest.java`

```java
package com.ebrain.multiboard.common.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class SecurityConfigTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void health_is_public() throws Exception {
        mockMvc.perform(get("/api/v1/health")).andExpect(status().isOk());
    }

    @Test
    void unknown_user_api_requires_auth() throws Exception {
        mockMvc.perform(get("/api/v1/secure-ping")).andExpect(status().isUnauthorized());
    }

    @Test
    void admin_api_requires_session() throws Exception {
        mockMvc.perform(get("/api/admin/ping")).andExpect(status().isUnauthorized());
    }
}
```

- [ ] **Step 2: 실패 확인**

Run: `cd backend && ./gradlew test --tests '*SecurityConfigTest'`
Expected: FAIL — SecurityConfig 부재로 기본 보안(전부 permitAll/또는 기본 chain)이라 보호 경로가 401이 아님.

- [ ] **Step 3: JWT 유틸 뼈대 구현**

`backend/src/main/java/com/ebrain/multiboard/common/security/JwtTokenProvider.java`

```java
package com.ebrain.multiboard.common.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class JwtTokenProvider {

    private final SecretKey key;
    private final long accessValiditySeconds;

    public JwtTokenProvider(
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.access-token-validity-seconds}") long accessValiditySeconds) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessValiditySeconds = accessValiditySeconds;
    }

    // M1: 생성/검증 뼈대만. 실제 클레임·주체·예외 처리는 M2에서 확정.
    public String createAccessToken(String subject) {
        Date now = new Date();
        Date exp = new Date(now.getTime() + accessValiditySeconds * 1000);
        return Jwts.builder()
                .subject(subject)
                .issuedAt(now)
                .expiration(exp)
                .signWith(key)
                .compact();
    }

    public boolean validate(String token) {
        try {
            Jwts.parser().verifyWith(key).build().parseSignedClaims(token);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
```

- [ ] **Step 4: JWT 필터 뼈대 구현**

`backend/src/main/java/com/ebrain/multiboard/common/security/JwtAuthenticationFilter.java`

```java
package com.ebrain.multiboard.common.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider tokenProvider;

    public JwtAuthenticationFilter(JwtTokenProvider tokenProvider) {
        this.tokenProvider = tokenProvider;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        // M1: Bearer 토큰 추출 뼈대만. M2에서 검증 성공 시 SecurityContext 인증 주입.
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7);
            // M2: if (tokenProvider.validate(token)) { SecurityContextHolder ... }
        }
        filterChain.doFilter(request, response);
    }
}
```

- [ ] **Step 5: 두 PasswordEncoder 빈 구현**

`backend/src/main/java/com/ebrain/multiboard/common/config/PasswordEncoderConfig.java`

```java
package com.ebrain.multiboard.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.MessageDigestPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class PasswordEncoderConfig {

    // 사용자=BCrypt (기획서 고정)
    @Bean("userPasswordEncoder")
    public PasswordEncoder userPasswordEncoder() {
        return new BCryptPasswordEncoder();
    }

    // 관리자=SHA2 (기획서 고정). DB에는 MySQL SHA2(pw, 256) hex로 저장한다(V2 시드 참고).
    // 주의: 표준 MessageDigestPasswordEncoder 출력 포맷과 MySQL SHA2 hex는 다르므로,
    //       관리자 인증 매칭 로직은 M5에서 확정한다(여기선 빈 등록 골격만).
    @SuppressWarnings("deprecation")
    @Bean("adminPasswordEncoder")
    public PasswordEncoder adminPasswordEncoder() {
        return new MessageDigestPasswordEncoder("SHA-256");
    }
}
```

- [ ] **Step 6: SecurityConfig(두 체인) 구현**

`backend/src/main/java/com/ebrain/multiboard/common/config/SecurityConfig.java`

```java
package com.ebrain.multiboard.common.config;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import com.ebrain.multiboard.common.security.JwtAuthenticationFilter;

@Configuration
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    // 관리자 영역: 세션 기반 (/api/admin/**)
    @Bean
    @Order(1)
    SecurityFilterChain adminFilterChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher("/api/admin/**")
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/admin/login").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(eh -> eh.authenticationEntryPoint(
                        (req, res, ex) -> res.sendError(HttpServletResponse.SC_UNAUTHORIZED)));
        return http.build();
    }

    // 사용자 영역: JWT Bearer (그 외 /api/**)
    @Bean
    @Order(2)
    SecurityFilterChain userFilterChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher("/api/**")
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/health").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(eh -> eh.authenticationEntryPoint(
                        (req, res, ex) -> res.sendError(HttpServletResponse.SC_UNAUTHORIZED)))
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
```

- [ ] **Step 7: 통과 확인 (회귀 포함)**

Run: `cd backend && ./gradlew test`
Expected: PASS — SecurityConfigTest 3건 + HealthControllerTest 통과.

- [ ] **Step 8: 커밋**

```bash
git add backend/src/main/java/com/ebrain/multiboard/common backend/src/test/java/com/ebrain/multiboard/common
git commit -m "feat: 사용자/관리자 분리 시큐리티 골격 추가"
```

---

### Task 4: 카테고리 조회 매퍼로 MyBatis 배선 검증 (TDD)

M1엔 도메인 CRUD가 없지만, MyBatis가 실제로 동작함을 증명하기 위해 읽기 전용 `CategoryMapper`를 둔다(category는 시드된 관리데이터).

**Files:**
- Create: `backend/src/main/java/com/ebrain/multiboard/category/Category.java`
- Create: `backend/src/main/java/com/ebrain/multiboard/category/CategoryMapper.java`
- Create: `backend/src/main/resources/mapper/CategoryMapper.xml`
- Test: `backend/src/test/java/com/ebrain/multiboard/category/CategoryMapperTest.java`

- [ ] **Step 1: 실패 테스트 작성**

`backend/src/test/java/com/ebrain/multiboard/category/CategoryMapperTest.java`

```java
package com.ebrain.multiboard.category;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class CategoryMapperTest {

    @Autowired
    CategoryMapper categoryMapper;

    @Test
    void findAll_returns_seeded_categories() {
        List<Category> result = categoryMapper.findAll();
        assertThat(result).extracting(Category::boardType)
                .contains("notice", "free", "gallery");
    }
}
```

- [ ] **Step 2: 실패 확인**

Run: `cd backend && ./gradlew test --tests '*CategoryMapperTest'`
Expected: FAIL — `Category`/`CategoryMapper` 타입 없음(컴파일 에러).

- [ ] **Step 3: 도메인 + 매퍼 인터페이스 구현**

`backend/src/main/java/com/ebrain/multiboard/category/Category.java`

```java
package com.ebrain.multiboard.category;

public record Category(Long id, String boardType, String name, String useYn) {
}
```

`backend/src/main/java/com/ebrain/multiboard/category/CategoryMapper.java`

```java
package com.ebrain.multiboard.category;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface CategoryMapper {
    List<Category> findAll();
}
```

- [ ] **Step 4: 매퍼 XML 구현**

`backend/src/main/resources/mapper/CategoryMapper.xml`

```xml
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE mapper PUBLIC "-//mybatis.org//DTD Mapper 3.0//EN"
        "https://mybatis.org/dtd/mybatis-3-mapper.dtd">
<mapper namespace="com.ebrain.multiboard.category.CategoryMapper">

    <select id="findAll" resultType="com.ebrain.multiboard.category.Category">
        SELECT id, board_type, name, use_yn
        FROM category
        ORDER BY id
    </select>

</mapper>
```

> `map-underscore-to-camel-case: true` + `-parameters`로 `board_type→boardType`, `use_yn→useYn`가 record 생성자에 매핑된다.

- [ ] **Step 5: 통과 확인**

Run: `cd backend && ./gradlew test --tests '*CategoryMapperTest'`
Expected: PASS — schema-h2.sql의 시드 3건을 읽어 검증.

- [ ] **Step 6: 커밋**

```bash
git add backend/src/main/java/com/ebrain/multiboard/category backend/src/main/resources/mapper backend/src/test/java/com/ebrain/multiboard/category
git commit -m "feat: 카테고리 조회 매퍼로 MyBatis 배선 추가"
```

---

## Phase B — Flyway 스키마

### Task 5: Flyway 초기 스키마 + 시드

실제 MySQL용 마이그레이션. (테스트는 H2라 Flyway 검증 제외 — DoD의 docker compose 기동에서 확인)

**Files:**
- Create: `backend/src/main/resources/db/migration/V1__init.sql`
- Create: `backend/src/main/resources/db/migration/V2__seed.sql`

- [ ] **Step 1: `V1__init.sql` 작성 (member/admin/category)**

`backend/src/main/resources/db/migration/V1__init.sql`

```sql
-- M1 초기 스키마 (PRD §10 ERD: member, admin, category)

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

- [ ] **Step 2: `V2__seed.sql` 작성 (category 기본분류 + 관리자 계정)**

`backend/src/main/resources/db/migration/V2__seed.sql`

```sql
-- 카테고리 기본 분류 (사전 등록 관리데이터, 카테고리 관리 UI는 범위 밖)
INSERT INTO category (board_type, name, use_yn) VALUES
  ('notice',  '일반공지', 'Y'),
  ('free',    '자유',     'Y'),
  ('gallery', '사진',     'Y');

-- 관리자 초기 계정 (login_id=admin / 비밀번호=admin1234, SHA2-256 hex 저장)
INSERT INTO admin (login_id, password, name) VALUES
  ('admin', SHA2('admin1234', 256), '관리자');
```

- [ ] **Step 3: 마이그레이션 정합성 점검(수동)**

검증은 Task 11(docker compose 기동) 또는 로컬 MySQL이 있으면:
Run: `cd backend && DB_HOST=localhost ./gradlew bootRun` (로컬 MySQL 필요) → 로그에 Flyway가 `V1`,`V2`를 적용했는지 확인.
> 로컬 MySQL이 없으면 이 스텝은 Task 11에서 일괄 검증한다.

- [ ] **Step 4: 커밋**

```bash
git add backend/src/main/resources/db/migration
git commit -m "feat: Flyway 초기 스키마와 시드 추가"
```

---

## Phase C — 프론트엔드 골격

### Task 6: 프론트엔드 Vite React 프로젝트 스캐폴딩

**Files:**
- Create: `frontend/` (Vite react-ts 템플릿)
- Modify: `frontend/package.json` (의존성·스크립트)
- Create: `frontend/vite.config.ts`
- Create: `frontend/src/test/setup.ts`

- [ ] **Step 1: Vite 템플릿 생성**

Run (repo 루트에서): `npm create vite@latest frontend -- --template react-ts`
그다음: `cd frontend && npm install`

- [ ] **Step 2: 런타임/테스트 의존성 추가**

Run: `cd frontend && npm install react-router-dom axios`
Run: `cd frontend && npm install -D vitest jsdom @testing-library/react @testing-library/jest-dom @testing-library/user-event`

- [ ] **Step 3: `package.json` 스크립트 확인/수정**

`frontend/package.json`의 `scripts`가 다음을 포함하도록 한다(기존 build/dev는 템플릿 값 유지):

```json
{
  "scripts": {
    "dev": "vite",
    "build": "tsc -b && vite build",
    "preview": "vite preview",
    "test": "vitest"
  }
}
```

- [ ] **Step 4: `vite.config.ts` 작성 (dev 프록시 + vitest)**

`frontend/vite.config.ts`

```ts
/// <reference types="vitest" />
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    setupFiles: './src/test/setup.ts',
  },
});
```

- [ ] **Step 5: 테스트 셋업 파일 작성**

`frontend/src/test/setup.ts`

```ts
import '@testing-library/jest-dom';
```

- [ ] **Step 6: 빌드 확인**

Run: `cd frontend && npm run build`
Expected: `dist/` 생성, 에러 없음.

- [ ] **Step 7: 커밋**

```bash
git add frontend
git commit -m "chore: 프론트엔드 Vite React 프로젝트 스캐폴딩"
```

---

### Task 7: axios 토큰/세션 클라이언트 분리 (TDD)

**Files:**
- Test: `frontend/src/lib/http/tokenClient.test.ts`
- Create: `frontend/src/lib/http/tokenClient.ts`
- Create: `frontend/src/lib/http/sessionClient.ts`

- [ ] **Step 1: 실패 테스트 작성**

`frontend/src/lib/http/tokenClient.test.ts`

```ts
import { describe, it, expect, beforeEach } from 'vitest';
import { tokenClient, ACCESS_TOKEN_KEY } from './tokenClient';
import { sessionClient } from './sessionClient';

describe('http clients', () => {
  beforeEach(() => {
    localStorage.clear();
  });

  it('tokenClient는 /api/v1 baseURL을 쓴다', () => {
    expect(tokenClient.defaults.baseURL).toBe('/api/v1');
  });

  it('tokenClient는 localStorage의 토큰을 Bearer로 붙인다', async () => {
    localStorage.setItem(ACCESS_TOKEN_KEY, 'abc123');
    // 등록된 request 인터셉터(fulfilled)를 직접 실행
    const handler = (tokenClient.interceptors.request as any).handlers[0];
    const config = await handler.fulfilled({ headers: {} });
    expect(config.headers.Authorization).toBe('Bearer abc123');
  });

  it('토큰이 없으면 Authorization 헤더를 붙이지 않는다', async () => {
    const handler = (tokenClient.interceptors.request as any).handlers[0];
    const config = await handler.fulfilled({ headers: {} });
    expect(config.headers.Authorization).toBeUndefined();
  });

  it('sessionClient는 /api baseURL + withCredentials를 쓴다', () => {
    expect(sessionClient.defaults.baseURL).toBe('/api');
    expect(sessionClient.defaults.withCredentials).toBe(true);
  });
});
```

- [ ] **Step 2: 실패 확인**

Run: `cd frontend && npm run test -- --run tokenClient`
Expected: FAIL — `./tokenClient`, `./sessionClient` 모듈 없음.

- [ ] **Step 3: tokenClient 구현**

`frontend/src/lib/http/tokenClient.ts`

```ts
import axios from 'axios';

export const ACCESS_TOKEN_KEY = 'accessToken';

// 사용자 영역(SPA): JWT Bearer. baseURL = /api/v1
export const tokenClient = axios.create({
  baseURL: '/api/v1',
});

tokenClient.interceptors.request.use((config) => {
  const token = localStorage.getItem(ACCESS_TOKEN_KEY);
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

// M2: 401 응답 시 Refresh-token으로 Access 재발급하는 response 인터셉터 추가 예정.
```

- [ ] **Step 4: sessionClient 구현**

`frontend/src/lib/http/sessionClient.ts`

```ts
import axios from 'axios';

// 관리자 영역(/admin): 서버 세션. 쿠키 전송 위해 withCredentials. baseURL = /api
export const sessionClient = axios.create({
  baseURL: '/api',
  withCredentials: true,
});
```

- [ ] **Step 5: 통과 확인**

Run: `cd frontend && npm run test -- --run tokenClient`
Expected: PASS (4건).

- [ ] **Step 6: 커밋**

```bash
git add frontend/src/lib/http
git commit -m "feat: axios 토큰/세션 클라이언트 분리 추가"
```

---

### Task 8: 사용자/관리자 라우팅 골격 (TDD)

`/`=사용자 홈(헬스체크 표시), `/admin/*`=lazy 관리자 placeholder.

**Files:**
- Test: `frontend/src/routes/HomePage.test.tsx`
- Create: `frontend/src/routes/HomePage.tsx`
- Create: `frontend/src/routes/admin/AdminApp.tsx`
- Modify: `frontend/src/App.tsx`
- Modify: `frontend/src/main.tsx`

- [ ] **Step 1: 실패 테스트 작성**

`frontend/src/routes/HomePage.test.tsx`

```tsx
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import HomePage from './HomePage';

// tokenClient를 목으로 대체해 네트워크 없이 상태 렌더링 검증
vi.mock('../lib/http/tokenClient', () => ({
  ACCESS_TOKEN_KEY: 'accessToken',
  tokenClient: {
    get: vi.fn().mockResolvedValue({ data: { status: 'UP' } }),
  },
}));

describe('HomePage', () => {
  beforeEach(() => vi.clearAllMocks());

  it('제목과 백엔드 상태를 렌더링한다', async () => {
    render(<HomePage />);
    expect(screen.getByRole('heading', { name: 'multiBoard' })).toBeInTheDocument();
    expect(await screen.findByText('backend: UP')).toBeInTheDocument();
  });
});
```

- [ ] **Step 2: 실패 확인**

Run: `cd frontend && npm run test -- --run HomePage`
Expected: FAIL — `./HomePage` 없음.

- [ ] **Step 3: HomePage 구현**

`frontend/src/routes/HomePage.tsx`

```tsx
import { useEffect, useState } from 'react';
import { tokenClient } from '../lib/http/tokenClient';

export default function HomePage() {
  const [status, setStatus] = useState('checking…');

  useEffect(() => {
    tokenClient
      .get('/health')
      .then((res) => setStatus(res.data.status))
      .catch(() => setStatus('DOWN'));
  }, []);

  return (
    <main>
      <h1>multiBoard</h1>
      <p>backend: {status}</p>
    </main>
  );
}
```

- [ ] **Step 4: 관리자 placeholder 구현**

`frontend/src/routes/admin/AdminApp.tsx`

```tsx
import { Routes, Route } from 'react-router-dom';

// 관리자 영역(MPA 성격) — M1은 placeholder. 세션 기반 화면은 M5.
export default function AdminApp() {
  return (
    <Routes>
      <Route path="/" element={<h1>Admin (placeholder)</h1>} />
    </Routes>
  );
}
```

- [ ] **Step 5: App 라우팅 구성 (사용자 SPA + 관리자 lazy)**

`frontend/src/App.tsx` (템플릿 내용 전체 교체)

```tsx
import { lazy, Suspense } from 'react';
import { BrowserRouter, Routes, Route } from 'react-router-dom';
import HomePage from './routes/HomePage';

// 관리자 번들을 코드 스플리팅으로 분리(= "MPA 성격" 독립성 확보)
const AdminApp = lazy(() => import('./routes/admin/AdminApp'));

export default function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route path="/" element={<HomePage />} />
        <Route
          path="/admin/*"
          element={
            <Suspense fallback={<div>Loading…</div>}>
              <AdminApp />
            </Suspense>
          }
        />
      </Routes>
    </BrowserRouter>
  );
}
```

`frontend/src/main.tsx` (템플릿 내용 전체 교체 — 기본 CSS import는 유지해도 무방)

```tsx
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import App from './App';

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
);
```

- [ ] **Step 6: 통과 + 빌드 확인**

Run: `cd frontend && npm run test -- --run`
Expected: PASS (tokenClient 4건 + HomePage 1건).
Run: `cd frontend && npm run build`
Expected: 빌드 성공, admin chunk가 분리 생성됨.

- [ ] **Step 7: 커밋**

```bash
git add frontend/src
git commit -m "feat: 사용자/관리자 라우팅 골격 추가"
```

---

## Phase D — Docker / Compose

### Task 9: 백엔드 Dockerfile (멀티스테이지)

**Files:**
- Create: `backend/Dockerfile`
- Create/Modify: `backend/.dockerignore`

- [ ] **Step 1: `backend/Dockerfile` 작성**

```dockerfile
# build stage
FROM gradle:8.10-jdk17 AS build
WORKDIR /app
COPY . .
RUN gradle clean bootJar --no-daemon

# runtime stage
FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/build/libs/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
```

- [ ] **Step 2: `backend/.dockerignore` 작성**

```
build
.gradle
*.iml
.idea
```

- [ ] **Step 3: 이미지 빌드 확인**

Run: `docker build -t multiboard-backend ./backend`
Expected: 빌드 성공(`bootJar` 생성, 최종 이미지 생성). (이 단계에서 테스트는 H2로 도는 점 주의 — bootJar는 test를 포함하지 않음)

- [ ] **Step 4: 커밋**

```bash
git add backend/Dockerfile backend/.dockerignore
git commit -m "infra: 백엔드 멀티스테이지 Dockerfile 추가"
```

---

### Task 10: 프론트 Dockerfile + nginx

**Files:**
- Create: `frontend/Dockerfile`
- Create: `frontend/nginx.conf`
- Create: `frontend/.dockerignore`

- [ ] **Step 1: `frontend/nginx.conf` 작성**

```nginx
server {
    listen 80;
    server_name _;

    root /usr/share/nginx/html;
    index index.html;

    # SPA 라우팅: 정적 파일 없으면 index.html로 폴백
    location / {
        try_files $uri $uri/ /index.html;
    }

    # API 프록시 → backend 컨테이너 (세션 쿠키 통과)
    location /api/ {
        proxy_pass http://backend:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_cookie_path / /;
    }
}
```

- [ ] **Step 2: `frontend/Dockerfile` 작성**

```dockerfile
# build stage
FROM node:22-alpine AS build
WORKDIR /app
COPY package*.json ./
RUN npm ci
COPY . .
RUN npm run build

# runtime stage
FROM nginx:alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
```

- [ ] **Step 3: `frontend/.dockerignore` 작성**

```
node_modules
dist
.vite
```

- [ ] **Step 4: 이미지 빌드 확인**

Run: `docker build -t multiboard-frontend ./frontend`
Expected: 빌드 성공.

- [ ] **Step 5: 커밋**

```bash
git add frontend/Dockerfile frontend/nginx.conf frontend/.dockerignore
git commit -m "infra: 프론트 Dockerfile과 nginx 설정 추가"
```

---

### Task 11: docker-compose + 환경변수 + 통합 기동 검증 (DoD)

**Files:**
- Create: `docker-compose.yml`
- Create: `.env.example`
- Modify: `.gitignore` (`.env` 무시)

- [ ] **Step 1: `docker-compose.yml` 작성**

```yaml
services:
  mysql:
    image: mysql:8.0
    environment:
      MYSQL_ROOT_PASSWORD: ${MYSQL_ROOT_PASSWORD:-root}
      MYSQL_DATABASE: ${DB_NAME:-multiboard}
      MYSQL_USER: ${DB_USERNAME:-multiboard}
      MYSQL_PASSWORD: ${DB_PASSWORD:-multiboard}
    volumes:
      - mysql-data:/var/lib/mysql
    healthcheck:
      test: ["CMD", "mysqladmin", "ping", "-h", "localhost", "-p${MYSQL_ROOT_PASSWORD:-root}"]
      interval: 10s
      timeout: 5s
      retries: 10
    ports:
      - "3306:3306"

  backend:
    build: ./backend
    depends_on:
      mysql:
        condition: service_healthy
    environment:
      DB_HOST: mysql
      DB_PORT: 3306
      DB_NAME: ${DB_NAME:-multiboard}
      DB_USERNAME: ${DB_USERNAME:-multiboard}
      DB_PASSWORD: ${DB_PASSWORD:-multiboard}
      JWT_SECRET: ${JWT_SECRET:-change-me-in-prod-this-is-a-dev-only-secret-key-min-32-bytes}
    volumes:
      - uploads:/app/uploads
    ports:
      - "8080:8080"

  frontend:
    build: ./frontend
    depends_on:
      - backend
    ports:
      - "80:80"

volumes:
  mysql-data:
  uploads:
```

- [ ] **Step 2: `.env.example` 작성**

```
MYSQL_ROOT_PASSWORD=root
DB_NAME=multiboard
DB_USERNAME=multiboard
DB_PASSWORD=multiboard
JWT_SECRET=change-me-in-prod-this-is-a-dev-only-secret-key-min-32-bytes
```

- [ ] **Step 3: `.gitignore`에 `.env` 추가**

`.gitignore` 끝에 다음 줄을 추가(이미 있으면 생략):

```
.env
```

- [ ] **Step 4: 통합 기동 (M1 DoD 핵심)**

Run: `docker compose up --build -d`
이어서 헬스/마이그레이션 확인:
- Run: `curl -s localhost:8080/api/v1/health` → Expected: `{"status":"UP"}`
- Run: `docker compose logs backend | grep -i flyway` → Expected: `Successfully applied 2 migrations` 류 로그(V1,V2 적용)
- 브라우저 `http://localhost/` → Expected: "multiBoard" 제목 + "backend: UP"
- 브라우저 `http://localhost/admin` → Expected: "Admin (placeholder)"
- Run: `docker compose exec mysql mysql -u${DB_USERNAME:-multiboard} -p${DB_PASSWORD:-multiboard} ${DB_NAME:-multiboard} -e "SELECT board_type FROM category;"` → Expected: notice/free/gallery 3행

정리: `docker compose down` (데이터 유지) / `docker compose down -v` (볼륨 삭제).

- [ ] **Step 5: 커밋**

```bash
git add docker-compose.yml .env.example .gitignore
git commit -m "infra: docker-compose로 mysql/backend/frontend 구성"
```

---

## Phase E — CI 골격

### Task 12: GitHub Actions 빌드/테스트 워크플로

**Files:**
- Create: `.github/workflows/ci.yml`

- [ ] **Step 1: `.github/workflows/ci.yml` 작성**

```yaml
name: CI

on:
  push:
    branches: [main]
  pull_request:

jobs:
  backend:
    runs-on: ubuntu-latest
    defaults:
      run:
        working-directory: backend
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '17'
          cache: gradle
      - run: chmod +x ./gradlew
      - run: ./gradlew build test

  frontend:
    runs-on: ubuntu-latest
    defaults:
      run:
        working-directory: frontend
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-node@v4
        with:
          node-version: '22'
          cache: npm
          cache-dependency-path: frontend/package-lock.json
      - run: npm ci
      - run: npm run test -- --run
      - run: npm run build

  # ── 후속 마일스톤에서 활성화 ──
  # deploy:
  #   needs: [backend, frontend]
  #   runs-on: ubuntu-latest
  #   steps:
  #     - uses: docker/setup-buildx-action@v3        # arm64 buildx (QEMU)
  #     - # ghcr.io 로그인 → 멀티아키(arm64) 빌드/푸시
  #     - # Oracle Cloud VM에 SSH: docker compose pull && up -d (Flyway 자동 적용)
```

- [ ] **Step 2: 로컬에서 워크플로 명령 동등 검증**

Run: `cd backend && ./gradlew build test` → Expected: BUILD SUCCESSFUL
Run: `cd frontend && npm run test -- --run && npm run build` → Expected: 테스트 통과 + 빌드 성공

- [ ] **Step 3: 커밋**

```bash
git add .github/workflows/ci.yml
git commit -m "ci: 빌드/테스트 GitHub Actions 워크플로 추가"
```

---

## 최종 검증 체크리스트 (M1 DoD — PRD §13)

- [ ] `docker compose up --build` → mysql + backend + frontend 정상 기동
- [ ] `GET /api/v1/health` → `{"status":"UP"}`
- [ ] Flyway V1(member/admin/category) + V2 시드 적용 로그 확인
- [ ] 보호 경로 미인증 401, 두 FilterChain(`/api/admin/**` 세션 / `/api/**` JWT) 분리 동작 (SecurityConfigTest 통과)
- [ ] 브라우저 사용자 홈("backend: UP") / `/admin` placeholder 렌더링
- [ ] `./gradlew build test` + `npm run test`/`npm run build` 통과
- [ ] axios 토큰/세션 클라이언트 분리 확인 (tokenClient.test 통과)

---

## Self-Review (작성자 점검 결과)

**1. 스펙 커버리지** — 스펙 9개 섹션 대비:
- §2 디렉토리 → 전 Task 파일 경로로 반영 ✓
- §3 백엔드 골격(두 체인/두 인코더/JWT/health) → Task 2,3 ✓
- §4 Flyway V1+V2 → Task 5 ✓
- §5 프론트(Vite/라우팅/axios 2개) → Task 6,7,8 ✓
- §6 Docker/Compose → Task 9,10,11 ✓
- §7 CI 골격 → Task 12 ✓
- §8 테스트(H2 + Vitest, Flyway는 compose 검증) → Task 2(테스트 리소스),3,4,7,8 + Task 11 DoD ✓
- §0 DoD → 최종 체크리스트 ✓

**2. Placeholder 스캔** — TBD/“적절히 처리” 류 없음. 모든 코드 스텝에 실제 코드/명령/기대출력 포함. (M1 범위 밖 로직은 "M2/M5에서 구현"으로 명시적 표기 — 미완성 지시가 아니라 의도된 골격)

**3. 타입/시그니처 일관성** — `ACCESS_TOKEN_KEY`, `tokenClient`, `sessionClient`(프론트) / `Category(boardType/useYn)`, `CategoryMapper.findAll()`, `JwtTokenProvider`, `JwtAuthenticationFilter`(백엔드)가 정의 Task와 사용 Task에서 일치. 시드 비밀번호(admin1234)·DB 이름(multiboard)·포트(8080/80/3306)가 application.yml ↔ compose ↔ DoD에서 일치.

**알려진 한계(의도된 것):** 관리자 SHA2 인증 매칭은 M5 확정(빈만 등록). JWT 실제 발급/검증 주입은 M2. 게시판 4종 테이블·기능은 M3/M4. arm64 빌드/ghcr/VM 배포는 후속(워크플로에 주석 골격).
