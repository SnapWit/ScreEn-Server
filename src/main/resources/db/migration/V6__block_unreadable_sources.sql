-- 서버가 글을 읽지 않고(이용 조건상 읽기 어려운) 곳은 출처 목록에서 뺀다.
-- 나무위키(CC BY-NC-SA), 네이버 지식백과. 읽는 코드가 붙고 조건이 확인되면 다시 allowed로 바꾼다.
DELETE FROM user_source_prefs
 WHERE source_id IN (SELECT id FROM sources WHERE domain IN ('namu.wiki', 'terms.naver.com'));
UPDATE sources SET status = 'blocked' WHERE domain IN ('namu.wiki', 'terms.naver.com');
