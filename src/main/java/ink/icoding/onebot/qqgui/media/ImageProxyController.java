package ink.icoding.onebot.qqgui.media;

import ink.icoding.onebot.qqgui.api.ApiException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

@RestController
public class ImageProxyController {
    private static final int MAX_REDIRECTS = 4;
    private static final int MAX_IMAGE_BYTES = 20 * 1024 * 1024;
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    @GetMapping(value = "/api/showImage")
    public ResponseEntity<byte[]> show(@RequestParam String src) {
        URI uri = imageUri(src);
        try {
            for (int redirects = 0; redirects <= MAX_REDIRECTS; redirects++) {
                HttpRequest request = HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofSeconds(20))
                        .header(HttpHeaders.ACCEPT, "image/avif,image/webp,image/apng,image/svg+xml,image/*;q=0.8,*/*;q=0.1")
                        .header(HttpHeaders.USER_AGENT, "OneBot-Studio-Image-Proxy/1.0")
                        .GET().build();
                HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
                if (response.statusCode() >= 300 && response.statusCode() < 400) {
                    response.body().close();
                    String location = response.headers().firstValue(HttpHeaders.LOCATION).orElse(null);
                    if (location == null || redirects == MAX_REDIRECTS) {
                        throw new ApiException(HttpStatus.BAD_GATEWAY, "IMAGE_REDIRECT_FAILED", "图片地址重定向失败");
                    }
                    uri = imageUri(uri.resolve(location).toString());
                    continue;
                }
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    response.body().close();
                    throw new ApiException(HttpStatus.BAD_GATEWAY, "IMAGE_FETCH_FAILED", "图片源返回 HTTP " + response.statusCode());
                }
                String contentType = response.headers().firstValue(HttpHeaders.CONTENT_TYPE)
                        .orElse(MediaType.APPLICATION_OCTET_STREAM_VALUE).split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
                if (!contentType.startsWith("image/")) {
                    response.body().close();
                    throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "NOT_AN_IMAGE", "远程资源不是图片");
                }
                byte[] body = readLimited(response.body());
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.parseMediaType(contentType));
                headers.setContentLength(body.length);
                headers.setCacheControl(CacheControl.maxAge(1, TimeUnit.DAYS).cachePublic());
                headers.set("X-Content-Type-Options", "nosniff");
                return new ResponseEntity<>(body, headers, HttpStatus.OK);
            }
            throw new ApiException(HttpStatus.BAD_GATEWAY, "IMAGE_FETCH_FAILED", "图片获取失败");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.BAD_GATEWAY, "IMAGE_FETCH_INTERRUPTED", "图片获取被中断");
        } catch (IOException exception) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "IMAGE_FETCH_FAILED", "无法读取远程图片");
        }
    }

    private URI imageUri(String value) {
        try {
            URI uri = URI.create(value == null ? "" : value.trim());
            if (!("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null || uri.getUserInfo() != null) throw new IllegalArgumentException();
            assertPublicHost(uri.getHost());
            return uri;
        } catch (IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IMAGE_URL", "图片地址必须是有效的 http:// 或 https:// URL");
        }
    }

    private void assertPublicHost(String host) {
        try {
            for (InetAddress address : InetAddress.getAllByName(host)) {
                if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                        || address.isSiteLocalAddress() || address.isMulticastAddress()) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "PRIVATE_IMAGE_HOST", "图片代理不允许访问本机或内网地址");
                }
//                byte[] bytes = address.getAddress();
//                if (bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc) {
//                    throw new ApiException(HttpStatus.BAD_REQUEST, "PRIVATE_IMAGE_HOST", "图片代理不允许访问本机或内网地址");
//                }
            }
        } catch (UnknownHostException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "IMAGE_HOST_NOT_FOUND", "无法解析图片源主机");
        }
    }

    private byte[] readLimited(InputStream input) throws IOException {
        try (input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[16 * 1024];
            int total = 0;
            int count;
            while ((count = input.read(buffer)) >= 0) {
                total += count;
                if (total > MAX_IMAGE_BYTES) {
                    throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "IMAGE_TOO_LARGE", "图片不能超过 20 MiB");
                }
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        }
    }
}
