package com.example.docshelf.document;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.ContentDisposition;

/**
 * 本物のWebサーバー(Tomcat)を起動して行うテスト(E2Eテスト=入口から出口まで本物の経路を通すテスト)。
 *
 * MockMvc のテストはサーバーを通らないため、次のことを確かめられません。ここではそれを確かめます。
 * - アップロードされたファイル名をサーバーが読み取る部分(日本語ファイル名の文字化け)
 * - サーバーの受け取り上限(20MB)を超えたときの処理
 * 送信はブラウザと同じ形式(ファイル名をUTF-8のまま送る multipart/form-data)で行います。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:e2etest",
        "docshelf.storage-dir=target/test-files"
})
class DocumentEndToEndTests {

    /** サーバーの受け取り上限(20MB)を超えるサイズ。 */
    private static final int OVER_SERVER_LIMIT = 25 * 1024 * 1024;

    @LocalServerPort
    private int port; // テスト用に起動したサーバーの番号(空いている番号が自動で選ばれます)

    @Autowired
    private DocumentRepository repository;

    /** リダイレクトをたどらない送信係(302 などの応答をそのまま確かめる用)。 */
    private final HttpClient http = HttpClient.newHttpClient();

    /** ブラウザのように Cookie を覚えてリダイレクトをたどる送信係(移動先の画面の表示を確かめる用)。 */
    private final HttpClient browserLike = HttpClient.newBuilder()
            .cookieHandler(new CookieManager())
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    @Test
    void 日本語ファイル名が本物のサーバーで登録からダウンロードまで文字化けしない() throws Exception {
        String documentName = "E2E確認用_品質記録";
        String fileName = "品質_記録票(改訂)①.pdf";
        byte[] fileContent = "%PDF-1.4 日本語の中身".getBytes(StandardCharsets.UTF_8);

        // 1. 登録
        HttpResponse<String> registered = http.send(registerRequest(documentName, fileName, fileContent),
                HttpResponse.BodyHandlers.ofString());
        assertThat(registered.statusCode()).isEqualTo(302); // 302 = 登録成功で一覧へ移動
        assertThat(registered.headers().firstValue("Location").orElseThrow()).endsWith("/documents");

        // 2. DBに元のファイル名がそのまま記録されている
        long id = findIdByName(documentName);
        DocumentVersion v1 = repository.findWithVersionsById(id).orElseThrow().findVersion(1).orElseThrow();
        assertThat(v1.getOriginalFileName()).isEqualTo(fileName);

        // 3. ダウンロードすると、同じファイル名・同じ中身で返る
        HttpResponse<byte[]> downloaded = http.send(
                HttpRequest.newBuilder(url("/documents/" + id + "/versions/1/download")).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
        assertThat(downloaded.statusCode()).isEqualTo(200);
        assertThat(downloaded.body()).isEqualTo(fileContent);
        String disposition = downloaded.headers().firstValue("Content-Disposition").orElseThrow();
        assertThat(ContentDisposition.parse(disposition).getFilename()).isEqualTo(fileName);
    }

    @Test
    void 登録でサーバーの上限20MBを超えると登録画面に戻りエラーが表示される() throws Exception {
        String documentName = "E2E確認用_巨大ファイル";

        HttpResponse<String> response = browserLike.send(
                registerRequest(documentName, "巨大.pdf", new byte[OVER_SERVER_LIMIT]),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.uri().getPath()).isEqualTo("/documents/new"); // 登録画面に戻った
        assertThat(response.body()).contains("添付ファイルは10MB以下にしてください");
        assertThat(repository.findAll()).noneMatch(d -> d.getName().equals(documentName));
    }

    @Test
    void 新しい版でサーバーの上限20MBを超えると詳細画面に戻りエラーが表示され版は増えない() throws Exception {
        String documentName = "E2E確認用_版の上限";
        http.send(registerRequest(documentName, "初版.pdf", "v1".getBytes(StandardCharsets.UTF_8)),
                HttpResponse.BodyHandlers.discarding());
        long id = findIdByName(documentName);

        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("changeReason", "大きすぎる版");
        HttpResponse<String> response = browserLike.send(
                multipartRequest("/documents/" + id + "/versions", fields, "巨大.pdf", new byte[OVER_SERVER_LIMIT]),
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.uri().getPath()).isEqualTo("/documents/" + id); // 詳細画面に戻った
        assertThat(response.body()).contains("添付ファイルは10MB以下にしてください");
        assertThat(repository.findWithVersionsById(id).orElseThrow().getLatestVersionNumber()).isEqualTo(1);
    }

    // ---- ここから下はテスト用の小さな道具 ----

    private URI url(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private long findIdByName(String name) {
        return repository.findAll().stream()
                .filter(d -> d.getName().equals(name))
                .findFirst().orElseThrow()
                .getId();
    }

    /** 書類登録の送信を作ります(分類は「記録」、説明は空)。 */
    private HttpRequest registerRequest(String name, String fileName, byte[] content) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("name", name);
        fields.put("category", "RECORD");
        fields.put("description", "");
        return multipartRequest("/documents", fields, fileName, content);
    }

    /** ブラウザが送るのと同じ形の multipart/form-data の送信を作ります(ファイル名はUTF-8の文字のまま)。 */
    private HttpRequest multipartRequest(String path, Map<String, String> fields, String fileName, byte[] content) {
        String boundary = "----DocShelfBoundary" + System.nanoTime(); // 項目どうしの区切りの印
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        StringBuilder head = new StringBuilder();
        fields.forEach((key, value) -> head.append("--").append(boundary).append("\r\n")
                .append("Content-Disposition: form-data; name=\"").append(key).append("\"\r\n\r\n")
                .append(value).append("\r\n"));
        head.append("--").append(boundary).append("\r\n")
                .append("Content-Disposition: form-data; name=\"file\"; filename=\"").append(fileName).append("\"\r\n")
                .append("Content-Type: application/pdf\r\n\r\n");
        out.writeBytes(head.toString().getBytes(StandardCharsets.UTF_8));
        out.writeBytes(content);
        out.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        return HttpRequest.newBuilder(url(path))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray()))
                .build();
    }
}
