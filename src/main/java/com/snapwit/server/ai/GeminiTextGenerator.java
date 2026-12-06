package com.snapwit.server.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.snapwit.server.common.ApiException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Gemini REST(generateContent) 호출. 응답을 JSON 모드로 받는다. */
@Component
public class GeminiTextGenerator implements TextGenerator {
    private final AiProperties props;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    public GeminiTextGenerator(AiProperties props, ObjectMapper mapper) {
        this.props = props;
        this.mapper = mapper;
    }

    @Override
    public String generateJson(String prompt) {
        if (props.geminiApiKey() == null || props.geminiApiKey().isBlank())
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "GEMINI_API_KEY가 설정되지 않았어요");
        try {
            String body = mapper.writeValueAsString(Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                "generationConfig", Map.of("responseMimeType", "application/json", "temperature", 0.4)));
            var req = HttpRequest.newBuilder(URI.create(
                    "https://generativelanguage.googleapis.com/v1beta/models/" + props.geminiModel() + ":generateContent"))
                .timeout(Duration.ofSeconds(90))
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", props.geminiApiKey())
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() == 429) throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "AI 무료 한도를 넘었어요. 잠시 뒤 다시 시도해 주세요");
            if (res.statusCode() / 100 != 2) throw new ApiException(HttpStatus.BAD_GATEWAY, "AI 호출에 실패했어요(" + res.statusCode() + ")");
            JsonNode text = mapper.readTree(res.body()).at("/candidates/0/content/parts/0/text");
            if (text.isMissingNode() || text.asText().isBlank())
                throw new ApiException(HttpStatus.BAD_GATEWAY, "AI가 빈 응답을 보냈어요");
            return text.asText();
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI 호출 중 오류가 났어요");
        }
    }
}
