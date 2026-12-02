package com.example.docshelf;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * トップページの受付役(コントローラー)。
 * ブラウザで「/」(http://localhost:8080/)を開くと、templates/index.html を表示します。
 */
@Controller
public class HomeController {

    @GetMapping("/")
    public String index() {
        // 返した文字列 "index" は、templates/index.html を表示するという意味です
        return "index";
    }
}
