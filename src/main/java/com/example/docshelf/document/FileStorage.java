package com.example.docshelf.document;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * 添付ファイルを保存フォルダ(既定は data/files)に保存する担当。
 * 保存名はランダムな名前(UUID)+拡張子にし、元のファイル名はDBに記録します。
 * こうすると日本語や記号を含むファイル名でも、保存時に化けたり重なったりしません。
 */
@Component
public class FileStorage {

    private final Path baseDir;

    public FileStorage(@Value("${docshelf.storage-dir:./data/files}") String storageDir) {
        this.baseDir = Path.of(storageDir).toAbsolutePath().normalize();
    }

    /** ファイルを保存し、保存名を返します。 */
    public String save(MultipartFile file, String extension) {
        String storedName = UUID.randomUUID() + "." + extension.toLowerCase(Locale.ROOT);
        try (InputStream in = file.getInputStream()) {
            Files.createDirectories(baseDir);
            Files.copy(in, baseDir.resolve(storedName));
        } catch (IOException e) {
            throw new UncheckedIOException("添付ファイルの保存に失敗しました", e);
        }
        return storedName;
    }

    /** 保存したファイルを削除します(登録に失敗したときの後片付け用)。 */
    public void delete(String storedName) {
        try {
            Files.deleteIfExists(baseDir.resolve(storedName));
        } catch (IOException e) {
            // 後片付けに失敗しても登録処理のエラーを優先するため、ここでは握りつぶします
        }
    }

    public Path resolve(String storedName) {
        return baseDir.resolve(storedName);
    }
}
