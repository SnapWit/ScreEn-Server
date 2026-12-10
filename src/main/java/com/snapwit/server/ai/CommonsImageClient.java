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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/** 위키미디어 커먼즈에서 주제 사진 후보를 찾는다. 라이선스가 확인된 것(퍼블릭 도메인, CC0, CC BY, CC BY-SA)만 쓴다. */
@Component
public class CommonsImageClient implements ImageSource {
    static final int MAX = 4;
    static final int MIN_WIDTH = 600;

    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();

    public CommonsImageClient(ObjectMapper mapper) { this.mapper = mapper; }

    @Override
    public List<Candidate> find(String topic) {
        try {
            String q = URLEncoder.encode(topic + " filetype:bitmap", StandardCharsets.UTF_8);
            String api = "https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrnamespace=6"
                + "&gsrlimit=15&gsrsearch=" + q + "&prop=imageinfo&iiprop=url%7Cextmetadata%7Cmime%7Csize&iiurlwidth=1280";
            var req = HttpRequest.newBuilder(URI.create(api)).timeout(Duration.ofSeconds(15))
                .header("User-Agent", "SnapWitServer/1.0 (card generation)").GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) return List.of();
            return parse(mapper.readTree(res.body()));
        } catch (Exception e) {
            return List.of();
        }
    }

    List<Candidate> parse(JsonNode root) {
        List<JsonNode> pages = new ArrayList<>();
        root.at("/query/pages").forEach(pages::add);
        pages.sort((a, b) -> Integer.compare(a.path("index").asInt(99), b.path("index").asInt(99)));
        List<Candidate> out = new ArrayList<>();
        for (JsonNode p : pages) {
            JsonNode info = p.at("/imageinfo/0");
            String mime = info.path("mime").asText("");
            String thumb = info.path("thumburl").asText(info.path("url").asText(""));
            if (!(mime.equals("image/jpeg") || mime.equals("image/png"))) continue;
            if (info.path("width").asInt(0) < MIN_WIDTH) continue;
            if (!thumb.startsWith("https://upload.wikimedia.org/")) continue;
            JsonNode m = info.path("extmetadata");
            String license = m.at("/LicenseShortName/value").asText("").trim();
            if (!allowed(license)) continue;
            String author = plain(m.at("/Artist/value").asText(""));
            if (author.isBlank()) continue;
            String desc = plain(m.at("/ImageDescription/value").asText(p.path("title").asText("")));
            if (desc.length() > 160) desc = desc.substring(0, 160);
            out.add(new Candidate(out.size() + 1, thumb, author, license,
                info.path("descriptionurl").asText(""), desc));
            if (out.size() == MAX) break;
        }
        return out;
    }

    static boolean allowed(String license) {
        String l = license.toLowerCase(Locale.ROOT);
        if (l.isBlank() || l.contains("-nc") || l.contains("-nd") || l.contains("fair")) return false;
        return l.startsWith("cc by") || l.equals("cc0") || l.startsWith("public domain") || l.equals("pd") || l.startsWith("pd-");
    }

    static String plain(String html) {
        return html.replaceAll("<[^>]*>", "").replace("&amp;", "&").replace("&quot;", "\"").replace("&#039;", "'")
            .replaceAll("\\s+", " ").trim();
    }
}
