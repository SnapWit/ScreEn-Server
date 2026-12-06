-- SnapWit 스키마. Notion "서버 ERD / 서버 테이블" 기준.
-- 카테고리 28개 실제 목록은 Notion에서 미정 → V2에서 채움.

CREATE TABLE categories (
  id   int GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  name text NOT NULL UNIQUE
);

CREATE TABLE cards (
  id          uuid PRIMARY KEY,
  category_id int REFERENCES categories(id),
  title       text NOT NULL,
  summary_1   text NOT NULL,
  summary_2   text NOT NULL,
  summary_3   text NOT NULL,
  short_body  text NOT NULL,
  point       text NOT NULL,
  body        text NOT NULL,
  view_count  int NOT NULL DEFAULT 0,
  like_count  int NOT NULL DEFAULT 0,
  created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX cards_created_idx ON cards (created_at DESC);
CREATE INDEX cards_category_created_idx ON cards (category_id, created_at DESC);

CREATE TABLE tags (
  id   int GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  name text NOT NULL UNIQUE
);
CREATE TABLE card_tags (
  card_id uuid NOT NULL REFERENCES cards(id) ON DELETE CASCADE,
  tag_id  int  NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
  PRIMARY KEY (card_id, tag_id)
);

CREATE TABLE card_daily_stats (
  card_id uuid NOT NULL REFERENCES cards(id) ON DELETE CASCADE,
  day     date NOT NULL,
  views   int NOT NULL DEFAULT 0,
  likes   int NOT NULL DEFAULT 0,
  PRIMARY KEY (card_id, day)
);

CREATE TABLE trending_topics (
  id          uuid PRIMARY KEY,
  topic       text NOT NULL,
  reason      text,
  card_id     uuid REFERENCES cards(id) ON DELETE SET NULL,
  rank        int NOT NULL,
  detected_at timestamptz NOT NULL DEFAULT now(),
  expires_at  timestamptz NOT NULL
);

CREATE TABLE sources (
  id     int GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
  name   text NOT NULL,
  domain text NOT NULL UNIQUE,
  tier   text NOT NULL DEFAULT 'normal' CHECK (tier IN ('required_candidate','normal')),
  status text NOT NULL DEFAULT 'pending' CHECK (status IN ('allowed','pending','blocked'))
);

CREATE TABLE card_sources (
  card_id         uuid NOT NULL REFERENCES cards(id) ON DELETE CASCADE,
  source_id       int  NOT NULL REFERENCES sources(id),
  url             text NOT NULL,
  title           text,
  accessed_at     timestamptz NOT NULL DEFAULT now(),
  link_status     text NOT NULL DEFAULT 'unknown' CHECK (link_status IN ('ok','moved','broken','unknown')),
  last_checked_at timestamptz,
  fail_count      int NOT NULL DEFAULT 0,
  archive_url     text,
  PRIMARY KEY (card_id, source_id)
);

CREATE TABLE quizzes (
  id          uuid PRIMARY KEY,
  card_id     uuid REFERENCES cards(id) ON DELETE SET NULL,
  type        text NOT NULL CHECK (type IN ('ox','short')),
  question    text NOT NULL,
  short_title text NOT NULL,
  answer_ox   boolean,
  answers     text[],
  hint        text,
  explanation text NOT NULL,
  CONSTRAINT quiz_type_fields CHECK (
    (type = 'ox'    AND answer_ox IS NOT NULL AND answers IS NULL) OR
    (type = 'short' AND answer_ox IS NULL AND answers IS NOT NULL AND array_length(answers,1) >= 1))
);

-- 사용자 (Supabase 때의 profiles + auth.users를 합침)
CREATE TABLE profiles (
  id             uuid PRIMARY KEY,
  google_sub     text UNIQUE,
  apple_sub      text UNIQUE,
  email          text,
  display_name   text,
  history_paused boolean NOT NULL DEFAULT false,
  created_at     timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE user_interests (
  user_id     uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
  category_id int  NOT NULL REFERENCES categories(id) ON DELETE CASCADE,
  PRIMARY KEY (user_id, category_id)
);

CREATE TABLE likes (
  user_id    uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
  card_id    uuid NOT NULL REFERENCES cards(id) ON DELETE CASCADE,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (user_id, card_id)
);
CREATE INDEX likes_created_idx ON likes (created_at);

CREATE TABLE card_groups (
  id         uuid PRIMARY KEY,
  user_id    uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
  name       text NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE group_cards (
  group_id   uuid NOT NULL REFERENCES card_groups(id) ON DELETE CASCADE,
  card_id    uuid NOT NULL REFERENCES cards(id) ON DELETE CASCADE,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (group_id, card_id)
);

CREATE TABLE view_history (
  id        uuid PRIMARY KEY,
  user_id   uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
  card_id   uuid NOT NULL REFERENCES cards(id) ON DELETE CASCADE,
  viewed_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX view_history_user_idx ON view_history (user_id, viewed_at DESC);

CREATE TABLE quiz_attempts (
  id         uuid PRIMARY KEY,
  user_id    uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
  quiz_id    uuid NOT NULL REFERENCES quizzes(id) ON DELETE CASCADE,
  my_answer  text NOT NULL,
  is_correct boolean NOT NULL,
  solved_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX quiz_attempts_user_idx ON quiz_attempts (user_id, solved_at DESC);

CREATE TABLE quiz_daily (
  user_id        uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
  day            date NOT NULL,
  solved_count   int NOT NULL DEFAULT 0,
  reward_claimed boolean NOT NULL DEFAULT false,
  PRIMARY KEY (user_id, day)
);

CREATE TABLE user_source_prefs (
  user_id   uuid NOT NULL REFERENCES profiles(id) ON DELETE CASCADE,
  source_id int  NOT NULL REFERENCES sources(id) ON DELETE CASCADE,
  level     text NOT NULL CHECK (level IN ('required','preferred')),
  PRIMARY KEY (user_id, source_id)
);

-- 문의는 탈퇴해도 익명으로 남김 (user_id null, reply_email 삭제는 서비스에서)
CREATE TABLE inquiries (
  id          uuid PRIMARY KEY,
  user_id     uuid REFERENCES profiles(id) ON DELETE SET NULL,
  type        text NOT NULL CHECK (type IN ('오류 신고','제안','기타')),
  reason      text,
  card_id     uuid REFERENCES cards(id) ON DELETE SET NULL,
  body        text NOT NULL,
  reply_email text,
  status      text NOT NULL DEFAULT '접수' CHECK (status IN ('접수','답변','해결')),
  created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX inquiries_user_idx ON inquiries (user_id, created_at DESC);

CREATE TABLE inquiry_replies (
  id         uuid PRIMARY KEY,
  inquiry_id uuid NOT NULL REFERENCES inquiries(id) ON DELETE CASCADE,
  body       text NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);
