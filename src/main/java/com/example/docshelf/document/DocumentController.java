package com.example.docshelf.document;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * 書類一覧・書類登録・書類詳細の画面の受付役(コントローラー)。
 */
@Controller
@RequestMapping("/documents")
public class DocumentController {

    private final DocumentService documentService;

    public DocumentController(DocumentService documentService) {
        this.documentService = documentService;
    }

    /** どの画面でも分類の選択肢を使えるようにします。 */
    @ModelAttribute("categories")
    public Category[] categories() {
        return Category.values();
    }

    // ===== 書類一覧 =====

    /** 書類一覧(/documents)。keyword と category で絞り込みます。 */
    @GetMapping
    public String list(@RequestParam(required = false) String keyword,
                       @RequestParam(required = false) Category category,
                       Model model) {
        model.addAttribute("documents", documentService.search(keyword, category));
        model.addAttribute("keyword", keyword);
        model.addAttribute("selectedCategory", category);
        return "documents/list";
    }

    // ===== 書類登録 =====

    /** 書類登録画面(/documents/new)。 */
    @GetMapping("/new")
    public String newForm(Model model) {
        if (!model.containsAttribute("documentForm")) {
            model.addAttribute("documentForm", new DocumentForm());
        }
        return "documents/new";
    }

    /** 登録ボタンが押されたとき。問題があれば画面に戻し、なければ登録して一覧へ移動します。 */
    @PostMapping
    public String register(@Valid @ModelAttribute DocumentForm documentForm,
                           BindingResult bindingResult,
                           RedirectAttributes redirectAttributes) {
        documentService.validate(documentForm, bindingResult);
        if (bindingResult.hasErrors()) {
            return "documents/new";
        }
        try {
            Document saved = documentService.register(documentForm);
            redirectAttributes.addFlashAttribute("message", "書類「" + saved.getName() + "」を第1版として登録しました");
        } catch (DataIntegrityViolationException e) {
            // ほぼ同時に同じ書類名が登録された場合など、DB側の重複禁止で止まったとき
            bindingResult.rejectValue("name", "duplicated", DocumentService.MSG_NAME_DUPLICATED);
            return "documents/new";
        }
        return "redirect:/documents";
    }

    // ===== 書類詳細 =====

    /** 書類詳細画面(/documents/{id})。 */
    @GetMapping("/{id}")
    public String detail(@PathVariable long id, Model model) {
        model.addAttribute("document", documentService.getDocument(id));
        if (!model.containsAttribute("newVersionForm")) {
            model.addAttribute("newVersionForm", new NewVersionForm());
        }
        return "documents/detail";
    }

    /** 新しい版のアップロード。問題があれば詳細画面にエラーを表示し、版は増やしません。 */
    @PostMapping("/{id}/versions")
    public String addVersion(@PathVariable long id,
                             @Valid @ModelAttribute NewVersionForm newVersionForm,
                             BindingResult bindingResult,
                             Model model,
                             RedirectAttributes redirectAttributes) {
        Document document = documentService.getDocument(id); // 無ければ「見つかりません」画面へ
        documentService.validateNewVersion(newVersionForm, bindingResult);
        if (bindingResult.hasErrors()) {
            model.addAttribute("document", document);
            return "documents/detail";
        }
        int newVersion = documentService.addNewVersion(id, newVersionForm);
        redirectAttributes.addFlashAttribute("message", "第" + newVersion + "版を登録しました");
        return "redirect:/documents/" + id;
    }

    /** 指定した版のファイルをダウンロード(/documents/{id}/versions/{versionNumber}/download)。 */
    @GetMapping("/{id}/versions/{versionNumber}/download")
    public ResponseEntity<Resource> download(@PathVariable long id, @PathVariable int versionNumber) {
        DocumentService.VersionFile file = documentService.getVersionFile(id, versionNumber);

        // ファイル名の付け方:filename*=UTF-8''(日本語を%xx形式にしたもの)となり、ブラウザが元の日本語名で保存します
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(file.originalFileName(), StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentType(mediaTypeOf(file.contentType()))
                .contentLength(file.fileSize())
                .body(new FileSystemResource(file.path()));
    }

    // ===== 「見つかりません」の処理 =====

    /** 書類・版・ファイルが見つからないとき:404(存在しない)で専用画面を表示します。 */
    @ExceptionHandler(DocumentNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public String handleNotFound() {
        return "documents/not-found";
    }

    /**
     * URLの番号が数字でないとき(/documents/abc など)も「見つかりません」画面にします。
     * 一覧の分類に不正な値が来たときは、条件なしの一覧に戻します。
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public String handleTypeMismatch(MethodArgumentTypeMismatchException e,
                                     HttpServletResponse response) {
        if (Set.of("id", "versionNumber").contains(e.getName())) {
            response.setStatus(HttpStatus.NOT_FOUND.value());
            return "documents/not-found";
        }
        return "redirect:/documents";
    }

    private static MediaType mediaTypeOf(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
        try {
            return MediaType.parseMediaType(contentType);
        } catch (InvalidMediaTypeException e) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }
}
