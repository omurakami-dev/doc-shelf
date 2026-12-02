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

import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/**
 * 書類一覧・書類登録のテスト。
 * MockMvc を使い、ブラウザから画面を操作したときと同じリクエストを送って結果を確かめます。
 * - DBはメモリ上の一時DB、添付ファイルの保存先は target/test-files
 * - @Transactional により、各テストの終わりにDBの変更は取り消されます
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:documenttest",
        "docshelf.storage-dir=target/test-files"
})
@AutoConfigureMockMvc
@Transactional
class DocumentControllerTests {

    private static final int TEN_MB = 10 * 1024 * 1024; // 10,485,760 バイト

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private DocumentRepository repository;

    @Autowired
    private FileStorage fileStorage;

    @Test
    void 正常な登録で第1版になる_日本語ファイル名もそのまま() throws Exception {
        mockMvc.perform(registerRequest("作業手順書", "PROCEDURE", file("手順書_テスト.pdf", 100)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/documents"));

        List<Document> all = repository.findAll();
        assertThat(all).hasSize(1);
        Document doc = all.getFirst();
        assertThat(doc.getName()).isEqualTo("作業手順書");
        assertThat(doc.getCategory()).isEqualTo(Category.PROCEDURE);
        assertThat(doc.getLatestVersionNumber()).isEqualTo(1);
        assertThat(doc.getVersions()).hasSize(1);

        DocumentVersion v1 = doc.getVersions().getFirst();
        assertThat(v1.getVersionNumber()).isEqualTo(1);
        assertThat(v1.getOriginalFileName()).isEqualTo("手順書_テスト.pdf");
        assertThat(v1.getChangeReason()).isEqualTo("新規登録");
        assertThat(v1.getFileSize()).isEqualTo(100);
        assertThat(Files.exists(fileStorage.resolve(v1.getStoredFileName()))).isTrue();
    }

    @Test
    void 書類名が空ならエラー() throws Exception {
        mockMvc.perform(registerRequest("", "PROCEDURE", file("a.pdf", 10)))
                .andExpect(status().isOk())
                .andExpect(view().name("documents/new"))
                .andExpect(model().attributeHasFieldErrors("documentForm", "name"))
                .andExpect(content().string(containsString("書類名を入力してください")));

        assertThat(repository.count()).isZero();
    }

    @Test
    void 同じ書類名ならエラー() throws Exception {
        mockMvc.perform(registerRequest("品質マニュアル", "PROCEDURE", file("a.pdf", 10)))
                .andExpect(status().is3xxRedirection());

        mockMvc.perform(registerRequest("品質マニュアル", "FORM", file("b.docx", 10)))
                .andExpect(view().name("documents/new"))
                .andExpect(model().attributeHasFieldErrors("documentForm", "name"))
                .andExpect(content().string(containsString("同じ書類名がすでに登録されています")));

        assertThat(repository.count()).isEqualTo(1);
    }

    @Test
    void 対象外の拡張子ならエラー() throws Exception {
        mockMvc.perform(registerRequest("実行ファイル", "RECORD", file("tool.exe", 10)))
                .andExpect(view().name("documents/new"))
                .andExpect(model().attributeHasFieldErrors("documentForm", "file"))
                .andExpect(content().string(containsString("添付できるのは pdf・docx・xlsx・txt のファイルのみです")));

        assertThat(repository.count()).isZero();
    }

    @Test
    void 十MBを超えるとエラー() throws Exception {
        mockMvc.perform(registerRequest("大きい書類", "RECORD", file("big.pdf", TEN_MB + 1)))
                .andExpect(view().name("documents/new"))
                .andExpect(model().attributeHasFieldErrors("documentForm", "file"))
                .andExpect(content().string(containsString("添付ファイルは10MB以下にしてください")));

        assertThat(repository.count()).isZero();
    }

    @Test
    void ちょうど10MBなら登録できる() throws Exception {
        mockMvc.perform(registerRequest("ちょうど10MBの書類", "RECORD", file("just.xlsx", TEN_MB)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/documents"));

        assertThat(repository.count()).isEqualTo(1);
        assertThat(repository.findAll().getFirst().getVersions().getFirst().getFileSize()).isEqualTo(TEN_MB);
    }

    @Test
    void キーワードと分類で絞り込める() throws Exception {
        mockMvc.perform(registerRequest("安全作業手順書", "PROCEDURE", file("a.pdf", 10)));
        mockMvc.perform(registerRequest("点検記録表", "RECORD", file("b.xlsx", 10)));
        mockMvc.perform(registerRequest("安全点検記録", "RECORD", file("c.txt", 10)));

        assertThat(searchNames("", "")).containsExactlyInAnyOrder("安全作業手順書", "点検記録表", "安全点検記録");
        assertThat(searchNames("安全", "")).containsExactlyInAnyOrder("安全作業手順書", "安全点検記録");
        assertThat(searchNames("", "RECORD")).containsExactlyInAnyOrder("点検記録表", "安全点検記録");
        assertThat(searchNames("安全", "RECORD")).containsExactly("安全点検記録");
        assertThat(searchNames("該当なし", "")).isEmpty();
    }

    @Test
    void 登録画面を開くと入力欄と分類の選択肢が表示される() throws Exception {
        mockMvc.perform(get("/documents/new"))
                .andExpect(status().isOk())
                .andExpect(view().name("documents/new"))
                .andExpect(model().attributeExists("documentForm"))
                .andExpect(content().string(containsString("書類登録")))
                .andExpect(content().string(containsString("手順書")))
                .andExpect(content().string(containsString("様式")))
                .andExpect(content().string(containsString("記録")));
    }

    @Test
    void 添付ファイルを選ばずに登録するとエラー() throws Exception {
        mockMvc.perform(multipart("/documents")
                        .param("name", "ファイルなし")
                        .param("category", "FORM"))
                .andExpect(view().name("documents/new"))
                .andExpect(model().attributeHasFieldErrors("documentForm", "file"))
                .andExpect(content().string(containsString("添付ファイルを選択してください")));

        assertThat(repository.count()).isZero();
    }

    @Test
    void 拡張子のないファイル名はエラー() throws Exception {
        mockMvc.perform(registerRequest("拡張子なし", "FORM", file("README", 10)))
                .andExpect(view().name("documents/new"))
                .andExpect(model().attributeHasFieldErrors("documentForm", "file"))
                .andExpect(content().string(containsString("添付できるのは pdf・docx・xlsx・txt のファイルのみです")));

        assertThat(repository.count()).isZero();
    }

    @Test
    void 一覧の分類に存在しない値を指定すると条件なしの一覧に戻る() throws Exception {
        mockMvc.perform(get("/documents").param("category", "XYZ"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/documents"));
    }

    // ---- ここから下はテスト用の小さな道具 ----

    private static MockMultipartFile file(String filename, int size) {
        return new MockMultipartFile("file", filename, "application/octet-stream", new byte[size]);
    }

    private static MockMultipartHttpServletRequestBuilder registerRequest(String name, String category,
                                                                          MockMultipartFile file) {
        MockMultipartHttpServletRequestBuilder request = multipart("/documents").file(file);
        request.param("name", name);
        request.param("category", category);
        request.param("description", "");
        return request;
    }

    @SuppressWarnings("unchecked")
    private List<String> searchNames(String keyword, String category) throws Exception {
        MvcResult result = mockMvc.perform(get("/documents").param("keyword", keyword).param("category", category))
                .andExpect(status().isOk())
                .andReturn();
        List<Document> documents = (List<Document>) result.getModelAndView().getModel().get("documents");
        return documents.stream().map(Document::getName).toList();
    }
}
