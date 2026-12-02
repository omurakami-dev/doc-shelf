package com.example.docshelf.document;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;

/**
 * 書類の「版」(DBの document_versions 表に対応)。
 * 版ごとに、添付ファイル・登録日時・変更理由を残します。
 */
@Entity
@Table(name = "document_versions",
        uniqueConstraints = @UniqueConstraint(columnNames = {"document_id", "version_number"}))
public class DocumentVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** どの書類の版か。 */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "document_id", nullable = false)
    private Document document;

    /** 版の番号(1 = 第1版)。 */
    @Column(name = "version_number", nullable = false)
    private int versionNumber;

    /** 利用者がアップロードしたときの元のファイル名(日本語もそのまま保存)。 */
    @Column(nullable = false, length = 255)
    private String originalFileName;

    /** data/files フォルダ内での保存名(重複しないランダムな名前)。 */
    @Column(nullable = false, unique = true, length = 100)
    private String storedFileName;

    @Column(length = 200)
    private String contentType;

    /** ファイルサイズ(バイト)。 */
    @Column(nullable = false)
    private long fileSize;

    @Column(nullable = false, length = 1000)
    private String changeReason;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    protected DocumentVersion() {
    }

    DocumentVersion(Document document, int versionNumber, String originalFileName, String storedFileName,
                    String contentType, long fileSize, String changeReason, LocalDateTime createdAt) {
        this.document = document;
        this.versionNumber = versionNumber;
        this.originalFileName = originalFileName;
        this.storedFileName = storedFileName;
        this.contentType = contentType;
        this.fileSize = fileSize;
        this.changeReason = changeReason;
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public Document getDocument() {
        return document;
    }

    public int getVersionNumber() {
        return versionNumber;
    }

    public String getOriginalFileName() {
        return originalFileName;
    }

    public String getStoredFileName() {
        return storedFileName;
    }

    public String getContentType() {
        return contentType;
    }

    public long getFileSize() {
        return fileSize;
    }

    public String getChangeReason() {
        return changeReason;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
