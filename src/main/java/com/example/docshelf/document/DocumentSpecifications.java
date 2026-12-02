package com.example.docshelf.document;

import org.springframework.data.jpa.domain.Specification;
import org.springframework.util.StringUtils;

/**
 * 一覧画面の検索条件を組み立てる部品。
 * 空の条件は「絞り込まない」扱いにします。
 */
final class DocumentSpecifications {

    private DocumentSpecifications() {
    }

    static Specification<Document> searchBy(String keyword, Category category) {
        Specification<Document> spec = Specification.unrestricted();
        if (StringUtils.hasText(keyword)) {
            spec = spec.and(nameContains(keyword.strip()));
        }
        if (category != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("category"), category));
        }
        return spec;
    }

    /** 書類名の部分一致(英字の大文字・小文字は区別しない)。 */
    private static Specification<Document> nameContains(String keyword) {
        // % や _ は検索の特殊記号なので、文字そのものとして扱うよう前に \ を付けます
        String escaped = keyword.toLowerCase()
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return (root, query, cb) -> cb.like(cb.lower(root.get("name")), "%" + escaped + "%", '\\');
    }
}
