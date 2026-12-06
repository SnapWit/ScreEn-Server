package com.snapwit.server.ai;

import java.util.Optional;

public interface ArticleSource {
    record Article(String title, String url, String domain, String text) {}

    /** 주제로 글을 찾아 본문을 돌려준다. 없으면 빈 값. */
    Optional<Article> find(String topic);
}
