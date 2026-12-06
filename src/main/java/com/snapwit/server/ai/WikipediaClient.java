package com.snapwit.server.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** 한국어 위키백과에서 글 본문(텍스트)을 가져온다. 카드 출처로는 버전 고정 주소(oldid)를 쓴다. */
@Component
public class WikipediaClient implements ArticleSource {
    static final int MAX_CHARS = 12000;

    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

    public WikipediaClient(ObjectMapper mapper) { this.mapper = mapper; }

    @Override
    public Optional<Article> find(String topic) {
        try {
            String q = URLEncoder.encode(topic, StandardCharsets.UTF_8);
            String api = "https://ko.wikipedia.org/w/api.php?action=query&format=json&redirects=1&prop=extracts%7Crevisions"
                + "&explaintext=1&rvprop=ids&titles=" + q;
            var req = HttpRequest.newBuilder(URI.create(api)).timeout(Duration.ofSeconds(15))
                .header("User-Agent", "SnapWitServer/1.0 (card generation)").GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) return Optional.empty();
            JsonNode pages = mapper.readTree(res.body()).at("/query/pages");
            if (!pages.fields().hasNext()) return Optional.empty();
            JsonNode page = pages.fields().next().getValue();
            String text = page.path("extract").asText("");
            if (page.has("missing") || text.isBlank()) return Optional.empty();
            String title = page.path("title").asText(topic);
            long revId = page.at("/revisions/0/revid").asLong(0);
            String url = "https://ko.wikipedia.org/w/index.php?title="
                + URLEncoder.encode(title.replace(' ', '_'), StandardCharsets.UTF_8) + (revId > 0 ? "&oldid=" + revId : "");
            return Optional.of(new Article(title, url, "ko.wikipedia.org",
                text.length() > MAX_CHARS ? text.substring(0, MAX_CHARS) : text));
        } catch (Exception e) {
            return Optional.empty();
        }
    }
}
