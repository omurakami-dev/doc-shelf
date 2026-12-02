package com.example.docshelf.document;

/**
 * 書類・版・添付ファイルが見つからないことを知らせる例外。
 * DocumentController がこれを受け取り、「書類が見つかりません」の画面を表示します。
 */
public class DocumentNotFoundException extends RuntimeException {

    public DocumentNotFoundException(String message) {
        super(message);
    }
}
