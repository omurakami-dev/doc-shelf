package com.example.docshelf.document;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;

/**
 * 書類をDBに保存・検索する担当(リポジトリ)。
 * 中身を書かなくても、Spring Data JPA がメソッド名から自動でSQLを作ってくれます。
 */
public interface DocumentRepository extends JpaRepository<Document, Long>, JpaSpecificationExecutor<Document> {

    /** 同じ書類名がすでにあるか。 */
    boolean existsByName(String name);

    /** 書類を、版の一覧も一緒に読み込みます(詳細画面・ダウンロード用)。 */
    @EntityGraph(attributePaths = "versions")
    Optional<Document> findWithVersionsById(Long id);

    /**
     * 書類を「ロック」して読み込みます(新しい版の追加用)。
     * 同じ書類に同時に版を追加しようとした場合、後の人は先の人の処理が終わるまで待つので、版数が重なりません。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Document> findForUpdateById(Long id);
}
