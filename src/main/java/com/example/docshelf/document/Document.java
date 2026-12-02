package com.example.docshelf.document;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * 書類(DBの documents 表に対応)。
 * ファイル本体や更新日は「版」(DocumentVersion)ごとに持ち、ここには最新の版の番号と日時を控えておきます。
 */
@Entity
@Table(name = "documents")
public class Document {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 書類名。unique = true で「同じ名前は登録できない」をDBでも保証します。 */
    @Column(nullable = false, unique = true, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Category category;

    @Column(length = 1000)
    private String description;

    /** 最新の版の番号(第1版なら 1)。 */
    @Column(nullable = false)
    private int latestVersionNumber;

    /** 最新の版を登録した日時(一覧の「更新日」)。 */
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    /** この書類の版の一覧。書類を保存すると版も一緒に保存されます。 */
    @OneToMany(mappedBy = "document", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("versionNumber ASC")
    private List<DocumentVersion> versions = new ArrayList<>();

    /** JPA(DBとの対応付けの仕組み)が使うための空のコンストラクタ。 */
    protected Document() {
    }

    public Document(String name, Category category, String description, LocalDateTime now) {
        this.name = name;
        this.category = category;
        this.description = description;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /**
     * 新しい版を追加します(初回登録なら第1版)。
     * 次の段階の「版の更新」でもこのメソッドを使います。
     */
    public DocumentVersion addVersion(String originalFileName, String storedFileName, String contentType,
                                      long fileSize, String changeReason, LocalDateTime now) {
        int nextNumber = latestVersionNumber + 1;
        DocumentVersion version = new DocumentVersion(this, nextNumber, originalFileName, storedFileName,
                contentType, fileSize, changeReason, now);
        versions.add(version);
        this.latestVersionNumber = nextNumber;
        this.updatedAt = now;
        return version;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public Category getCategory() {
        return category;
    }

    public String getDescription() {
        return description;
    }

    public int getLatestVersionNumber() {
        return latestVersionNumber;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public List<DocumentVersion> getVersions() {
        return Collections.unmodifiableList(versions);
    }

    /** 版の一覧を「新しい版が上」の順で返します(詳細画面の履歴用)。 */
    public List<DocumentVersion> getVersionsNewestFirst() {
        return versions.stream()
                .sorted(Comparator.comparingInt(DocumentVersion::getVersionNumber).reversed())
                .toList();
    }

    /** 指定した版数の版を探します。 */
    public Optional<DocumentVersion> findVersion(int versionNumber) {
        return versions.stream().filter(v -> v.getVersionNumber() == versionNumber).findFirst();
    }
}
