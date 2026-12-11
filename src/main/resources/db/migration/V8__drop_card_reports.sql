-- 카드 신고는 문의(inquiries, type=오류 신고 + card_id)로 이미 받고 있어서 중복인 card_reports를 지운다.
DROP TABLE card_reports;
