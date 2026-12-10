package com.snapwit.server.ai;

import java.util.List;

public interface ImageSource {
    /** AI가 본문에 넣을지 판단하는 후보 사진. n은 본문 표시 [[img:n|캡션]]의 번호(1부터). */
    record Candidate(int n, String url, String author, String license, String sourceUrl, String description) {}

    /** 주제에 어울릴 만한 라이선스 확인된 사진 후보(최대 4장). 없거나 실패하면 빈 목록. */
    List<Candidate> find(String topic);
}
