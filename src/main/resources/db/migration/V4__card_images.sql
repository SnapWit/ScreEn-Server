-- 카드 대표 이미지. 파일은 서버 디스크(IMAGE_DIR)에 두고, 여기에는 출처와 상태를 남긴다.
ALTER TABLE cards
  ADD COLUMN image_origin_url text,          -- 원본 파일 주소 (다시 받을 때 사용)
  ADD COLUMN image_source_url text,          -- 사진 설명 페이지
  ADD COLUMN image_author     text,
  ADD COLUMN image_license    text,
  ADD COLUMN image_updated_at timestamptz,   -- null 이면 이미지 없음
  ADD COLUMN image_status     text;          -- ok | needs_replace
