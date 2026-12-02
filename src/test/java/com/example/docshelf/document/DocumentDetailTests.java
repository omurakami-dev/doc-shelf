package com.example.docshelf.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/**
 * 書類詳細(版の履歴・新しい版のアップロード・ダウンロード・見つからない場合)のテスト。
 * - DBはメモリ上の一時DB、添付ファイルの保存先は target/test-files
 * - @Transactional により、各テストの終わりにDBの変更は取り消されます
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:detailtest",
        "docshelf.storage-dir=target/test-files"
})
@AutoConfigureMockMvc
@Transactional
class DocumentDetailTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DocumentRepository repository;

    @Autowired
    private FileStorage fileStorage;

    @Test
    void 新しい版を上げると版数が1つ増え_古い版も残る() throws Exception {
        long id = registerDocument("作業手順書", file("手順書_v1.pdf", "v1の内容"));

        mockMvc.perform(uploadVersion(id, file("手順書_v2.pdf", "v2の内容"), "手順3を見直し"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/documents/" + id));

        Document doc = repository.findWithVersionsById(id).orElseThrow();
        assertThat(doc.getLatestVersionNumber()).isEqualTo(2);
        assertThat(doc.getVersions()).hasSize(2);

        DocumentVersion v1 = doc.findVersion(1).orElseThrow();
        assertThat(v1.getOriginalFileName()).isEqualTo("手順書_v1.pdf");
        assertThat(v1.getChangeReason()).isEqualTo("新規登録");
        assertThat(Files.exists(fileStorage.resolve(v1.getStoredFileName()))).isTrue();

        DocumentVersion v2 = doc.findVersion(2).orElseThrow();
        assertThat(v2.getOriginalFileName()).isEqualTo("手順書_v2.pdf");
        assertThat(v2.getChangeReason()).isEqualTo("手順3を見直し");

        // 詳細画面では新しい版が上
        assertThat(doc.getVersionsNewestFirst()).extracting(DocumentVersion::getVersionNumber).containsExactly(2, 1);
    }

    @Test
    void 変更理由が空ならエラーで版は増えない() throws Exception {
        long id = registerDocument("点検記録", file("点検.xlsx", "v1"));

        mockMvc.perform(uploadVersion(id, file("点検_v2.xlsx", "v2"), "   "))
                .andExpect(status().isOk())
                .andExpect(view().name("documents/detail"))
                .andExpect(model().attributeHasFieldErrors("newVersionForm", "changeReason"))
                .andExpect(content().string(containsString("変更理由を入力してください")));

        Document doc = repository.findWithVersionsById(id).orElseThrow();
        assertThat(doc.getLatestVersionNumber()).isEqualTo(1);
        assertThat(doc.getVersions()).hasSize(1);
    }

    @Test
    void 新しい版でも対象外の拡張子ならエラーで版は増えない() throws Exception {
        long id = registerDocument("様式A", file("様式A.docx", "v1"));

        mockMvc.perform(uploadVersion(id, file("様式A.exe", "v2"), "差し替え"))
                .andExpect(view().name("documents/detail"))
                .andExpect(model().attributeHasFieldErrors("newVersionForm", "file"))
                .andExpect(content().string(containsString("添付できるのは pdf・docx・xlsx・txt のファイルのみです")));

        assertThat(repository.findWithVersionsById(id).orElseThrow().getLatestVersionNumber()).isEqualTo(1);
    }

    @Test
    void 古い版を指定してダウンロードすると_その版のファイルが中身そのままで返る() throws Exception {
        long id = registerDocument("品質マニュアル", file("manual.txt", "v1の内容"));
        mockMvc.perform(uploadVersion(id, file("manual.txt", "v2の内容"), "全面改訂"));

        MockHttpServletResponse v1 = mockMvc.perform(get("/documents/{id}/versions/1/download", id))
                .andExpect(status().isOk())
                .andReturn().getResponse();
        assertThat(v1.getContentAsByteArray()).isEqualTo("v1の内容".getBytes(StandardCharsets.UTF_8));

        MockHttpServletResponse v2 = mockMvc.perform(get("/documents/{id}/versions/2/download", id))
                .andExpect(status().isOk())
                .andReturn().getResponse();
        assertThat(v2.getContentAsByteArray()).isEqualTo("v2の内容".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void 日本語のファイル名がダウンロードで文字化けしない() throws Exception {
        String japaneseName = "品質_記録票(改訂).xlsx";
        long id = registerDocument("記録票", file(japaneseName, "data"));

        MockHttpServletResponse response = mockMvc.perform(get("/documents/{id}/versions/1/download", id))
                .andExpect(status().isOk())
                .andReturn().getResponse();

        String header = response.getHeader(HttpHeaders.CONTENT_DISPOSITION);
        // filename*=UTF-8''... は「このファイル名はUTF-8の文字です」とブラウザに伝える国際標準の書き方
        assertThat(header).startsWith("attachment").contains("filename*=UTF-8''");
        // ブラウザと同じ方法で読み戻すと、元の日本語ファイル名に戻る
        assertThat(ContentDisposition.parse(header).getFilename()).isEqualTo(japaneseName);
    }

    @Test
    void 存在しない書類を開くと見つかりませんの画面になる() throws Exception {
        mockMvc.perform(get("/documents/999999"))
                .andExpect(status().isNotFound())
                .andExpect(view().name("documents/not-found"))
                .andExpect(content().string(containsString("書類が見つかりません")));

        // 数字でない番号も同じ画面
        mockMvc.perform(get("/documents/abc"))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString("書類が見つかりません")));

        // 存在する書類でも、存在しない版のダウンロードは同じ画面
        long id = registerDocument("版テスト", file("a.pdf", "x"));
        mockMvc.perform(get("/documents/{id}/versions/5/download", id))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString("書類が見つかりません")));
    }

    @Test
    void 詳細画面を開くと書類の情報と版の履歴が新しい順に表示される() throws Exception {
        long id = registerDocument("作業標準", file("標準_初版.pdf", "v1"), "現場で使う作業標準です");
        mockMvc.perform(uploadVersion(id, file("標準_改訂版.pdf", "v2"), "様式を更新"));

        String html = mockMvc.perform(get("/documents/{id}", id))
                .andExpect(status().isOk())
                .andExpect(view().name("documents/detail"))
                .andExpect(model().attributeExists("document", "newVersionForm"))
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains("作業標準", "手順書", "現場で使う作業標準です", "様式を更新", "新規登録");
        // 新しい版(第2版のファイル名)が、古い版(第1版のファイル名)より上に表示される
        assertThat(html.indexOf("標準_改訂版.pdf")).isLessThan(html.indexOf("標準_初版.pdf"));
    }

    @Test
    void 保存フォルダからファイルが消えていたらダウンロードは見つかりませんの画面になる() throws Exception {
        long id = registerDocument("消えたファイル", file("消える.pdf", "x"));
        DocumentVersion v1 = repository.findWithVersionsById(id).orElseThrow().findVersion(1).orElseThrow();
        Files.delete(fileStorage.resolve(v1.getStoredFileName()));

        mockMvc.perform(get("/documents/{id}/versions/1/download", id))
                .andExpect(status().isNotFound())
                .andExpect(content().string(containsString("書類が見つかりません")));
    }

    @Test
    void ファイルの種類が空や不正でも汎用の種類でダウンロードできる() throws Exception {
        // 種類(Content-Type)なしで登録
        long noType = registerDocument("種類なし", new MockMultipartFile("file", "a.txt", null,
                "abc".getBytes(StandardCharsets.UTF_8)));
        // 不正な種類で登録
        long badType = registerDocument("種類が不正", new MockMultipartFile("file", "b.txt", "不正な種類",
                "def".getBytes(StandardCharsets.UTF_8)));

        for (long id : new long[] {noType, badType}) {
            MockHttpServletResponse response = mockMvc.perform(get("/documents/{id}/versions/1/download", id))
                    .andExpect(status().isOk())
                    .andReturn().getResponse();
            assertThat(response.getContentType()).isEqualTo("application/octet-stream");
        }
    }

    // ---- ここから下はテスト用の小さな道具 ----

    private static MockMultipartFile file(String filename, String content) {
        return new MockMultipartFile("file", filename, "application/octet-stream",
                content.getBytes(StandardCharsets.UTF_8));
    }

    /** 書類を第1版で登録し、その番号(id)を返します。 */
    private long registerDocument(String name, MockMultipartFile file) throws Exception {
        return registerDocument(name, file, "");
    }

    /** 書類を説明つきで第1版として登録し、その番号(id)を返します。 */
    private long registerDocument(String name, MockMultipartFile file, String description) throws Exception {
        mockMvc.perform(multipart("/documents").file(file)
                        .param("name", name)
                        .param("category", "PROCEDURE")
                        .param("description", description))
                .andExpect(status().is3xxRedirection());
        return repository.findAll().stream()
                .filter(d -> d.getName().equals(name))
                .findFirst().orElseThrow()
                .getId();
    }

    /** 新しい版のアップロードのリクエストを作ります。 */
    private static RequestBuilder uploadVersion(long id, MockMultipartFile file, String changeReason) {
        return multipart("/documents/{id}/versions", id).file(file).param("changeReason", changeReason);
    }
}
