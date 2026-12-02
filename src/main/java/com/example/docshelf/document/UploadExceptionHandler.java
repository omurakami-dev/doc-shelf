package com.example.docshelf.document;

import jakarta.servlet.http.HttpServletRequest;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * 全画面共通の例外処理(@ControllerAdvice)。
 * application.properties の受け取り上限(20MB)を超えたファイルが送られると、
 * コントローラーに届く前にエラーになるため、ここで元の画面に戻して日本語のエラーを表示します。
 * (10MB〜20MBのファイルは DocumentService のチェックで同じエラーになります)
 */
@ControllerAdvice
public class UploadExceptionHandler {

    /** 新しい版のアップロード先URL(/documents/{番号}/versions)。 */
    private static final Pattern NEW_VERSION_URL = Pattern.compile("^/documents/(\\d+)/versions/?$");

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public String handleMaxUploadSize(HttpServletRequest request, RedirectAttributes redirectAttributes) {
        redirectAttributes.addFlashAttribute("uploadError", DocumentService.MSG_FILE_TOO_LARGE);
        String path = request.getRequestURI().substring(request.getContextPath().length());
        Matcher m = NEW_VERSION_URL.matcher(path);
        if (m.matches()) {
            return "redirect:/documents/" + m.group(1); // 書類詳細画面に戻す
        }
        return "redirect:/documents/new"; // 書類登録画面に戻す
    }
}
