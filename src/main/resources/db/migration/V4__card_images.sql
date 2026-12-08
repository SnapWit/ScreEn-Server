-- 카드 대표 이미지. 파일은 서버가 들고 있지 않고 주소(URL)만 저장한다.
ALTER TABLE cards
  ADD COLUMN image_url        text,
  ADD COLUMN image_author     text,
  ADD COLUMN image_license    text,
  ADD COLUMN image_source_url text,
  ADD COLUMN image_broken     boolean     NOT NULL DEFAULT false,
  ADD COLUMN image_checked_at timestamptz;

-- 앱이 "이미지가 안 떠요" 하고 알린 기록. 같은 신고자는 카드마다 1건만 센다.
CREATE TABLE image_reports (
  id         bigserial   PRIMARY KEY,
  card_id    uuid        NOT NULL REFERENCES cards(id) ON DELETE CASCADE,
  reporter   text        NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (card_id, reporter)
);
