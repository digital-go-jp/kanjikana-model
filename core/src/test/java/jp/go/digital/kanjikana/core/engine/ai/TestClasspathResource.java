/*
 * MIT License
 *
 * Copyright (c) 2024 デジタル庁
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package jp.go.digital.kanjikana.core.engine.ai;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * テスト実行時にクラスパス上（テストクラスの出力先 = target/test-classes）へ一時リソースを生成する。
 * src/test/resources は .gitignore の対象になるため使用しない。実データと衝突しないよう一意なディレクトリに作る。
 */
public final class TestClasspathResource implements AutoCloseable {
    private final Path dir;
    private final String resourceDir;

    private TestClasspathResource(Path dir, String resourceDir) {
        this.dir = dir;
        this.resourceDir = resourceDir;
    }

    /**
     * anchor クラスが読み込まれたクラスパスのルートに一時ディレクトリを作る
     * @param anchor テストクラス
     * @return 一時ディレクトリ
     * @throws Exception クラスパスのルートがディレクトリでない場合など
     */
    public static TestClasspathResource create(Class<?> anchor) throws Exception {
        Path root = Path.of(anchor.getProtectionDomain().getCodeSource().getLocation().toURI());
        if (!Files.isDirectory(root)) {
            throw new IllegalStateException("classpath root is not a directory: " + root);
        }
        String name = "nodata-tmp-" + UUID.randomUUID();
        return new TestClasspathResource(Files.createDirectory(root.resolve(name)), "/" + name);
    }

    /**
     * ファイルを書き込み、getResourceAsStream で使える絶対リソースパスを返す
     * @param fileName ファイル名
     * @param content UTF-8 の内容
     * @return "/nodata-tmp-xxx/fileName" 形式のリソースパス
     * @throws IOException 書き込みエラー
     */
    public String write(String fileName, String content) throws IOException {
        Files.writeString(dir.resolve(fileName), content, StandardCharsets.UTF_8);
        return resourceDir + "/" + fileName;
    }

    @Override
    public void close() throws IOException {
        try (Stream<Path> s = Files.walk(dir)) {
            for (Path p : s.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }
}
