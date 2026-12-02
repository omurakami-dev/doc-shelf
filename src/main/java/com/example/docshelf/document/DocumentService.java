package com.example.docshelf.document;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.validation.Errors;
import org.springframework.web.multipart.MultipartFile;

/**
 * 書類に関する業務ルールの担当(サービス)。
 */
@Service
public class DocumentService {

    /** 添付できる拡張子。 */
    public static final Set<String> ALLOWED_EXTENSIONS = Set.of("pdf", "docx", "xlsx", "txt");

    /** 1ファイルの上限:10MB = 10 × 1024 × 1024 = 10,485,760 バイト(ちょうどはOK)。 */
    public static final long MAX_FILE_SIZE = 10L * 1024 * 1024;

    static final String MSG_FILE_REQUIRED = "添付ファイルを選択してください";
    static final String MSG_FILE_EXTENSION = "添付できるのは pdf・docx・xlsx・txt のファイルのみです";
    static final String MSG_FILE_TOO_LARGE = "添付ファイルは10MB以下にしてください";
    static final String MSG_NAME_DUPLICATED = "同じ書類名がすでに登録されています";

    private final DocumentRepository repository;
    private final FileStorage fileStorage;

    public DocumentService(DocumentRepository repository, FileStorage fileStorage) {
        this.repository = repository;
        this.fileStorage = fileStorage;
    }

    /** ダウンロード用に、版の情報と保存ファイルの場所をまとめたもの。 */
    public record VersionFile(String originalFileName, String contentType, long fileSize, Path path) {
    }

    // ===== 書類登録 =====

    /**
     * 書類登録の入力チェックのうち、印(アノテーション)だけでは書けないもの
     * (書類名の重複・添付ファイル)をチェックし、問題があれば errors に追加します。
     */
    @Transactional(readOnly = true)
    public void validate(DocumentForm form, Errors errors) {
        if (!errors.hasFieldErrors("name") && repository.existsByName(form.getName().strip())) {
            errors.rejectValue("name", "duplicated", MSG_NAME_DUPLICATED);
        }
        validateFile(form.getFile(), errors);
    }

    /**
     * 書類を登録し、添付ファイルを第1版として記録します。
     * validate でチェック済みのフォームを渡してください。
     */
    @Transactional
    public Document register(DocumentForm form) {
        return saveWithFile(form.getFile(), (stored) -> {
            LocalDateTime now = LocalDateTime.now();
            String description = StringUtils.hasText(form.getDescription()) ? form.getDescription().strip() : null;
            Document document = new Document(form.getName().strip(), form.getCategory(), description, now);
            document.addVersion(stored.originalFileName(), stored.storedName(), form.getFile().getContentType(),
                    form.getFile().getSize(), "新規登録", now);
            return document;
        });
    }

    // ===== 書類詳細・新しい版 =====

    /** 書類を版の一覧と一緒に取得します。見つからなければ DocumentNotFoundException。 */
    @Transactional(readOnly = true)
    public Document getDocument(long id) {
        return repository.findWithVersionsById(id)
                .orElseThrow(() -> new DocumentNotFoundException("書類が見つかりません: id=" + id));
    }

    /** 新しい版の入力チェックのうち、添付ファイルの部分(書類登録と同じ条件)。 */
    public void validateNewVersion(NewVersionForm form, Errors errors) {
        validateFile(form.getFile(), errors);
    }

    /**
     * 新しい版を追加し、追加した版数を返します。古い版はそのまま残ります。
     * validateNewVersion でチェック済みのフォームを渡してください。
     */
    @Transactional
    public int addNewVersion(long id, NewVersionForm form) {
        // ロックして読む:同じ書類への同時追加で版数が重ならないようにする
        Document document = repository.findForUpdateById(id)
                .orElseThrow(() -> new DocumentNotFoundException("書類が見つかりません: id=" + id));
        Document saved = saveWithFile(form.getFile(), (stored) -> {
            document.addVersion(stored.originalFileName(), stored.storedName(), form.getFile().getContentType(),
                    form.getFile().getSize(), form.getChangeReason().strip(), LocalDateTime.now());
            return document;
        });
        return saved.getLatestVersionNumber();
    }

    /** ダウンロードする版のファイルを取得します。書類・版・ファイルのどれかが無ければ DocumentNotFoundException。 */
    @Transactional(readOnly = true)
    public VersionFile getVersionFile(long id, int versionNumber) {
        DocumentVersion version = getDocument(id).findVersion(versionNumber)
                .orElseThrow(() -> new DocumentNotFoundException(
                        "版が見つかりません: id=" + id + ", version=" + versionNumber));
        Path path = fileStorage.resolve(version.getStoredFileName());
        if (!Files.isRegularFile(path)) {
            throw new DocumentNotFoundException("添付ファイルが見つかりません: " + version.getStoredFileName());
        }
        return new VersionFile(version.getOriginalFileName(), version.getContentType(), version.getFileSize(), path);
    }

    // ===== 一覧 =====

    /** キーワード(書類名の部分一致)と分類で検索。更新日の新しい順。 */
    @Transactional(readOnly = true)
    public List<Document> search(String keyword, Category category) {
        return repository.findAll(DocumentSpecifications.searchBy(keyword, category),
                Sort.by(Sort.Direction.DESC, "updatedAt").and(Sort.by("id").descending()));
    }

    // ===== 共通の部品 =====

    /** 添付ファイルのチェック(書類登録・新しい版で共通)。 */
    private void validateFile(MultipartFile file, Errors errors) {
        if (file == null || file.isEmpty() || !StringUtils.hasText(file.getOriginalFilename())) {
            errors.rejectValue("file", "required", MSG_FILE_REQUIRED);
            return;
        }
        String extension = extensionOf(file.getOriginalFilename());
        if (extension == null || !ALLOWED_EXTENSIONS.contains(extension)) {
            errors.rejectValue("file", "extension", MSG_FILE_EXTENSION);
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            errors.rejectValue("file", "tooLarge", MSG_FILE_TOO_LARGE);
        }
    }

    private record StoredFile(String originalFileName, String storedName) {
    }

    /**
     * ファイルを保存してから、書類をDBに保存します。
     * DBへの保存に失敗したら、保存したファイルを消して後片付けします。
     */
    private Document saveWithFile(MultipartFile file, Function<StoredFile, Document> buildDocument) {
        String originalFileName = fileNameOf(file.getOriginalFilename());
        String storedName = fileStorage.save(file, extensionOf(originalFileName));
        try {
            Document document = buildDocument.apply(new StoredFile(originalFileName, storedName));
            // saveAndFlush = 今すぐDBに書き込む(重複などのエラーをここで確実に検出するため)
            return repository.saveAndFlush(document);
        } catch (RuntimeException e) {
            fileStorage.delete(storedName);
            throw e;
        }
    }

    /** パスの部分(C:\\...\\ など)を除いたファイル名だけを取り出します。 */
    private static String fileNameOf(String originalFilename) {
        return StringUtils.getFilename(StringUtils.cleanPath(originalFilename));
    }

    /** 拡張子を小文字で返します(拡張子が無ければ null)。 */
    private static String extensionOf(String filename) {
        String ext = StringUtils.getFilenameExtension(fileNameOf(filename));
        return ext == null ? null : ext.toLowerCase(Locale.ROOT);
    }
}
