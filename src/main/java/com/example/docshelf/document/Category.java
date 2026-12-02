package com.example.docshelf.document;

/**
 * 書類の分類。選べるのはこの3つだけです。
 * DBには PROCEDURE などの英語名で保存し、画面には label(日本語)を表示します。
 */
public enum Category {
    PROCEDURE("手順書"),
    FORM("様式"),
    RECORD("記録");

    private final String label;

    Category(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
