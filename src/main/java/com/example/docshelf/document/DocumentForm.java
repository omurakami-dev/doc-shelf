package com.example.docshelf.document;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.multipart.MultipartFile;

/**
 * 登録画面の入力値を受け取る入れ物。
 * @NotBlank などの印(アノテーション)が入力チェックのルールです。
 * 添付ファイルのチェック(拡張子・サイズ)は DocumentService で行います。
 */
public class DocumentForm {

    @NotBlank(message = "書類名を入力してください")
    @Size(max = 100, message = "書類名は100文字以内で入力してください")
    private String name;

    @NotNull(message = "分類を選択してください")
    private Category category;

    @Size(max = 1000, message = "説明は1000文字以内で入力してください")
    private String description;

    private MultipartFile file;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Category getCategory() {
        return category;
    }

    public void setCategory(Category category) {
        this.category = category;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public MultipartFile getFile() {
        return file;
    }

    public void setFile(MultipartFile file) {
        this.file = file;
    }
}
