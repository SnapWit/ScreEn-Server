package com.snapwit.server.image;

import com.snapwit.server.common.ApiException;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** 카드 이미지를 받아 줄여서 서버에 저장한다. 앱은 원본 사이트가 아니라 이 서버에서만 받는다. */
@Service
public class ImageService {
    private static final Logger log = LoggerFactory.getLogger(ImageService.class);
    private static final int MAX_WIDTH = 1080;
    private static final int MAX_BYTES = 20 * 1024 * 1024;
    private static final long MAX_PIXELS = 60_000_000L;
    private static final Duration RETRY_AFTER = Duration.ofMinutes(10);
    /** 사용 조건을 확인할 수 있는 곳의 파일 서버만 받는다. */
    private static final List<String> HOSTS = List.of("upload.wikimedia.org", "thumb.wikimedia.org", "images-assets.nasa.gov",
        "images-api.nasa.gov", "science.nasa.gov", "assets.science.nasa.gov", "www.museum.go.kr");

    private final JdbcClient jdbc;
    private final Path dir;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final Map<UUID, Instant> lastRetry = new ConcurrentHashMap<>();

    public ImageService(JdbcClient jdbc, @Value("${snapwit.images.dir}") String dir) {
        this.jdbc = jdbc;
        this.dir = Path.of(dir);
    }

    public Path file(UUID cardId) { return dir.resolve(cardId + ".jpg"); }

    static boolean allowed(URI uri) {
        return "https".equals(uri.getScheme()) && uri.getHost() != null && HOSTS.contains(uri.getHost());
    }

    public void set(UUID cardId, String url, String sourceUrl, String author, String license) {
        if (blank(url) || blank(sourceUrl) || blank(author) || blank(license))
            throw new ApiException(HttpStatus.BAD_REQUEST, "url, sourceUrl, author, license가 모두 필요해요");
        if (jdbc.sql("select count(*) from cards where id = :id").param("id", cardId).query(Integer.class).single() == 0)
            throw new ApiException(HttpStatus.NOT_FOUND, "카드를 찾을 수 없습니다");
        download(cardId, url);
        jdbc.sql("""
            update cards set image_origin_url = :o, image_source_url = :s, image_author = :a, image_license = :l,
              image_updated_at = now(), image_status = 'ok' where id = :id""")
            .param("o", url).param("s", sourceUrl).param("a", author).param("l", license).param("id", cardId).update();
    }

    /** 앱이 "이미지가 깨졌다"고 알려 오면 직접 확인한다. 파일이 멀쩡하면(폰 쪽 문제) 아무것도 안 한다. */
    public void report(UUID cardId) {
        var origin = jdbc.sql("select image_origin_url from cards where id = :id and image_updated_at is not null")
            .param("id", cardId).query(String.class).optional();
        if (origin.isEmpty() || readable(file(cardId))) return;
        Instant now = Instant.now();
        Instant last = lastRetry.get(cardId);
        if (last != null && last.plus(RETRY_AFTER).isAfter(now)) return;
        lastRetry.put(cardId, now);
        String status = "ok";
        try {
            download(cardId, origin.get());
        } catch (ApiException e) {
            log.warn("이미지를 다시 받지 못함: card={} ({})", cardId, e.getMessage());
            status = "needs_replace";
        }
        jdbc.sql("update cards set image_status = :s where id = :id").param("s", status).param("id", cardId).update();
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    private static boolean readable(Path path) {
        try {
            return Files.isRegularFile(path) && ImageIO.read(path.toFile()) != null;
        } catch (IOException e) {
            return false;
        }
    }

    private void download(UUID cardId, String url) {
        try {
            URI uri = URI.create(url);
            if (!allowed(uri)) throw new ApiException(HttpStatus.BAD_REQUEST, "허용하지 않는 이미지 주소예요");
            var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(30))
                .header("User-Agent", "SnapWitServer/1.0").build();
            // 리다이렉트는 따라가지 않는다(허용 목록 밖으로 나가지 않게).
            var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            byte[] bytes;
            try (InputStream in = response.body()) {
                if (response.statusCode() != 200)
                    throw new ApiException(HttpStatus.BAD_GATEWAY, "원본 응답 " + response.statusCode());
                bytes = in.readNBytes(MAX_BYTES + 1);
            }
            if (bytes.length > MAX_BYTES) throw new ApiException(HttpStatus.BAD_REQUEST, "이미지가 너무 커요");
            save(cardId, shrink(bytes));
        } catch (IOException | IllegalArgumentException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "이미지를 받지 못했어요");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.BAD_GATEWAY, "이미지를 받지 못했어요");
        }
    }

    static BufferedImage shrink(byte[] bytes) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) throw new ApiException(HttpStatus.BAD_REQUEST, "JPEG 또는 PNG만 돼요");
            ImageReader reader = readers.next();
            reader.setInput(in);
            if ((long) reader.getWidth(0) * reader.getHeight(0) > MAX_PIXELS)
                throw new ApiException(HttpStatus.BAD_REQUEST, "이미지가 너무 커요");
            BufferedImage source = reader.read(0);
            reader.dispose();
            int width = Math.min(source.getWidth(), MAX_WIDTH);
            int height = Math.max(1, Math.round((float) source.getHeight() * width / source.getWidth()));
            BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = target.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(source, 0, 0, width, height, Color.WHITE, null);
            g.dispose();
            return target;
        }
    }

    private void save(UUID cardId, BufferedImage image) throws IOException {
        Files.createDirectories(dir);
        Path temp = Files.createTempFile(dir, "img", ".tmp");
        try {
            ImageIO.write(image, "jpg", temp.toFile());
            Files.move(temp, file(cardId), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
