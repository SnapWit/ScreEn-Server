# SnapWit 서버 (Spring Boot)

Flutter 앱(SnapWit)의 백엔드. Notion의 서버 ERD / API 명세서 기준. Java 21, Spring Boot 3.4, PostgreSQL, Flyway.

## 실행
**Docker로 한 번에** (권장)
```
cp .env.example .env     # JWT_SECRET 등을 채우기
docker compose up --build
```
DB(PostgreSQL 16)와 서버가 같이 떠요. 확인: `curl localhost:8080/actuator/health`

**직접 실행**
```
# PostgreSQL을 따로 띄우고 환경변수로 연결 정보를 넣은 뒤
./gradlew bootRun
```
환경변수 목록은 `.env.example` 에 있어요. DB는 Supabase Postgres를 써도 되고 `DB_URL`, `DB_USER`, `DB_PASSWORD`만 바꾸면 돼요.

## CI
PR과 develop·main 푸시마다 GitHub Actions가 돌아요: 빌드·테스트, 도커 이미지 빌드, 진짜 PostgreSQL에 마이그레이션을 적용하고 앱이 뜨는지 확인.

## 구조
- `auth/` Google ID 토큰 검증 → 서버 JWT(HS256) 발급
- `user/` profiles, `GET/PATCH /me`
- `card/` 카테고리, 카드 피드·상세·조회수, 좋아요
- `common/` 보안 설정, 오류 응답(`{ "message": ... }`)
- `db/migration/V1__schema.sql` 전체 테이블 (21개)

## 만든 API (`/api/v1`)
| 메서드 | 경로 | 로그인 |
|---|---|---|
| POST | /auth/google { idToken } | 게스트 |
| GET | /categories | 게스트 |
| GET | /cards?categories=1,2&cursor=&limit= (숏츠 피드, 새로 올라온, 관심 분야) | 게스트 |
| GET | /cards/recommended?categories= · /cards/trending · /cards/top-liked?period=week\|month\|all · /cards/search?q= · /cards/{id}/related | 게스트 |
| GET | /cards/{id} (로그인하면 liked 포함) | 게스트 |
| POST | /cards/{id}/view | 게스트 |
| PUT/DELETE | /cards/{id}/like · GET /me/likes | 필요 |
| GET/PATCH | /me (history_paused) | 필요 |
| POST/GET/DELETE | /me/history, /me/history/{id} | 필요 |
| GET | /quiz/today | 게스트 |
| POST | /quiz/{id}/attempt { answer } · POST /quiz/reward | 필요 |
| GET/DELETE | /me/attempts?correct=, /me/attempts/{id} | 필요 |

로컬 Postgres에 샘플 데이터를 넣고 위 API를 직접 호출해 확인했어요(자동 테스트는 토큰 발급만 있음).

## 임시로 정한 것 (Notion 미정 항목)
- 퀴즈 정답 판정은 **서버**가 해요. `/quiz/today`는 정답을 내려주지 않고, 제출 응답에 정답·해설이 들어가요. (Notion은 "앱 판정, 서버는 기록만"이 기본안이었어요)
- 보상형 광고 검증(AdMob SSV)은 아직 없고 하루 1회만 받을 수 있어요. 오늘 날짜는 한국 시간 기준이에요.
- 지금 화제는 trending_topics를 먼저 쓰고, 모자라면 최근 3일 조회+좋아요 합으로 채워요.
- 조회수는 기록 일시정지와 상관없이 올라가요.

## 아직 없는 것
그룹, 관심 분야, 출처 설정·도메인 추가, 문의, 탈퇴(`DELETE /me`), 관리자 작업(카드·퀴즈 생성, 링크 점검, 지금 화제 분석), Apple 로그인, 호출 제한, 카테고리 28개·대표 포털 시드, 서버 호스팅.
