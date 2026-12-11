package com.snapwit.server.card;

import java.util.UUID;

/** 본문 이미지가 깨진 것으로 확인됐을 때 호출된다. 대체 사진을 찾는 쪽이 구현한다. */
public interface BrokenImageListener {
    void onBodyImageBroken(UUID cardId, int n);

    /** 대표 사진이 깨진 것으로 확인됐을 때. */
    void onCoverImageBroken(UUID cardId);
}
