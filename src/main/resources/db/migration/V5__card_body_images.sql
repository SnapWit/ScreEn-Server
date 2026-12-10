-- 본문 중간에 들어가는 이미지. 본문에는 [[img:N|캡션]] 줄만 쓰고 주소와 출처는 여기에 둔다.
CREATE TABLE card_images (
  card_id    uuid        NOT NULL REFERENCES cards(id) ON DELETE CASCADE,
  n          int         NOT NULL CHECK (n BETWEEN 1 AND 4),
  url        text        NOT NULL,
  author     text        NOT NULL,
  license    text        NOT NULL,
  source_url text,
  broken     boolean     NOT NULL DEFAULT false,
  checked_at timestamptz,
  PRIMARY KEY (card_id, n)
);

CREATE TABLE card_image_reports (
  card_id    uuid        NOT NULL,
  n          int         NOT NULL,
  reporter   text        NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (card_id, n, reporter),
  FOREIGN KEY (card_id, n) REFERENCES card_images(card_id, n) ON DELETE CASCADE
);
