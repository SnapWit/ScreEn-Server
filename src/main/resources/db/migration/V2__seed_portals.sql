-- 대표 포털 6개 (Notion "출처 설정" 결정). 앱의 출처 목록에 처음부터 보여요.
-- 도메인은 대표 주소 기준이에요. 카드 생성은 위키백과(ko.wikipedia.org)를 먼저 써요.
INSERT INTO sources (name, domain, tier, status) VALUES
  ('위키백과',         'ko.wikipedia.org',     'required_candidate', 'allowed'),
  ('한국민족문화대백과', 'encykorea.aks.ac.kr',  'required_candidate', 'allowed'),
  ('국립중앙박물관',    'museum.go.kr',         'required_candidate', 'allowed'),
  ('NASA',            'nasa.gov',             'required_candidate', 'allowed'),
  ('네이버 지식백과',   'terms.naver.com',      'required_candidate', 'allowed'),
  ('나무위키',         'namu.wiki',            'required_candidate', 'allowed')
ON CONFLICT (domain) DO UPDATE
  SET name = EXCLUDED.name, tier = EXCLUDED.tier, status = 'allowed';
