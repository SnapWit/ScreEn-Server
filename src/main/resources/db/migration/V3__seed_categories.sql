-- 관심 분야 28개: 앱(SnapWit Flutter)의 allFields 순서 그대로. id는 이 순서대로 1~28이 돼요.
INSERT INTO categories (name) VALUES
  ('철학'), ('종교'), ('사회'), ('정치'), ('법'), ('경제'), ('교육'), ('민속'), ('언어'), ('수학'), ('물리'), ('화학'),
  ('천문·우주'), ('지구·환경'), ('생물'), ('동물'), ('식물'), ('의학·인체'), ('기술'), ('공학'), ('건축'), ('음식'),
  ('예술'), ('음악'), ('스포츠'), ('역사'), ('지리'), ('문학')
ON CONFLICT (name) DO NOTHING;

-- 앱의 대표 포털 목록은 위키백과 도메인을 wikipedia.org 로 쓴다. 서버도 맞춘다.
UPDATE sources SET domain = 'wikipedia.org'
 WHERE domain = 'ko.wikipedia.org'
   AND NOT EXISTS (SELECT 1 FROM sources WHERE domain = 'wikipedia.org');
