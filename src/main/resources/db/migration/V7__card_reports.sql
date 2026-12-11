-- 카드 내용 신고(틀린 정보, 부적절함, 기타). 같은 사람이 같은 카드를 다시 신고하면 사유만 바뀐다.
CREATE TABLE card_reports (
  card_id    uuid        NOT NULL REFERENCES cards(id) ON DELETE CASCADE,
  reporter   text        NOT NULL,
  reason     text        NOT NULL CHECK (reason IN ('wrong','inappropriate','other')),
  note       text,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (card_id, reporter)
);
