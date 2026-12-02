package com.example.docshelf.document;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.multipart.MultipartFile;

/**
 * 詳細画面の「新しい版のアップロード」の入力値を受け取る入れ物。
 * 添付ファイルのチェック(拡張子・サイズ)は書類登録と同じく DocumentService で行います。
 */
public class NewVersionForm {

    @NotBlank(message = "変更理由を入力してください")
    @Size(max = 1000, message = "変更理由は1000文字以内で入力してください")
    private String changeReason;

    private MultipartFile file;

    public String getChangeReason() {
        return changeReason;
    }

    public void setChangeReason(String changeReason) {
        this.changeReason = changeReason;
    }

    public MultipartFile getFile() {
        return file;
    }

    public void setFile(MultipartFile file) {
        this.file = file;
    }
}
