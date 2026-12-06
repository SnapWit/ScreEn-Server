# SnapWit 서버 (Spring Boot)

Flutter 앱(SnapWit)의 백엔드. Notion의 서버 ERD / API 명세서 기준. Java 21, Spring Boot 3.4, PostgreSQL, Flyway.

## 실행
```
# PostgreSQL을 하나 띄우고 (예: docker run -e POSTGRES_PASSWORD=snapwit -e POSTGRES_USER=snapwit -e POSTGRES_DB=snapwit -p 5432:5432 postgres:16)
export GOOGLE_CLIENT_ID=<Web 클라이언트 ID>   # Flutter google_sign_in 의 serverClientId와 같은 값
export JWT_SECRET=<32자 이상 랜덤 문자열>
./gradlew bootRun
```
DB는 Supabase Postgres를 써도 돼요. `DB_URL`, `DB_USER`, `DB_PASSWORD`만 바꾸면 됩니다.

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
| GET | /cards?categories=1,2&cursor=&limit= | 게스트 |
| GET | /cards/{id} | 게스트 (로그인하면 liked 포함) |
| POST | /cards/{id}/view | 게스트 |
| PUT/DELETE | /cards/{id}/like | 필요 |
| GET | /me/likes | 필요 |
| GET/PATCH | /me | 필요 |

## 아직 없는 것 (다음 작업)
추천 카드·지금 화제·좋아요순·관련·검색, 그룹, 관심 분야, 출처 설정, 기록(90일·500개), 퀴즈(오늘의 문제·제출·보상), 문의, 탈퇴, 관리자 작업(카드·퀴즈 생성, 링크 점검, 지금 화제 분석), Apple 로그인, 카테고리 28개 시드.

Notion에서 미정인 항목(정답 판정 위치, 광고 검증, 조회수와 기록 일시정지 관계)은 구현 때 임시값으로 정하고 README에 적어요.
