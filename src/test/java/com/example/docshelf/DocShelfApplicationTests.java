package com.example.docshelf;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * アプリが起動できることを確かめるテスト。
 * テスト中だけ、データベースを「メモリ上の一時DB」に切り替えて、data フォルダを汚さないようにしています。
 */
@SpringBootTest(properties = {
		"spring.datasource.url=jdbc:h2:mem:testdb",
		"docshelf.storage-dir=target/test-files"
})
class DocShelfApplicationTests {

	@Test
	void contextLoads() {
		// 中身は空でOK。アプリの組み立て(起動)に失敗すると、このテストは失敗します。
	}

}
