-- 서버가 글을 읽지 않는 곳은 출처 목록(allowed)에서 뺀다. 읽는 코드가 붙고 이용 조건이 확인되면 allowed로 되돌린다.
-- 나무위키(CC BY-NC-SA), 네이버 지식백과: 본문 사용이 어려워 blocked.
-- 한국민족문화대백과, 국립중앙박물관, NASA: 조건 확인 전이라 pending.
DELETE FROM user_source_prefs
 WHERE source_id IN (SELECT id FROM sources
   WHERE domain IN ('namu.wiki', 'terms.naver.com', 'encykorea.aks.ac.kr', 'museum.go.kr', 'nasa.gov'));
UPDATE sources SET status = 'blocked' WHERE domain IN ('namu.wiki', 'terms.naver.com');
UPDATE sources SET status = 'pending' WHERE domain IN ('encykorea.aks.ac.kr', 'museum.go.kr', 'nasa.gov');
