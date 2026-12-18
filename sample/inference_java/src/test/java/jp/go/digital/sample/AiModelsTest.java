/*
 * MIT License
 *
 * Copyright (c) 2025 デジタル庁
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
package jp.go.digital.sample;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.FileNotFoundException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * AiModelsのリソース読込失敗時の挙動と，読込済みモデルのクローズを検証する（モデルファイル不要）。
 */
@Tag("nodata")
class AiModelsTest {

    @TempDir
    Path tempDir;

    private Path write(String name, List<String> lines) throws Exception {
        Path p = tempDir.resolve(name);
        Files.write(p, lines, StandardCharsets.UTF_8);
        return p;
    }

    private AiModels construct(String vocabSrc, String vocabTgt, String params, String model) throws Exception {
        return new AiModels(vocabSrc, vocabTgt, model, params, model, model, model, model, model);
    }

    @Test
    void missingSourceVocabFails() {
        String missing = tempDir.resolve("missing.txt").toString();
        assertThrows(FileNotFoundException.class, () -> construct(missing, missing, missing, missing));
    }

    @Test
    void missingTargetVocabFails() throws Exception {
        String src = write("vocab_src.txt", StubModels.SRC_VOCAB).toString();
        String missing = tempDir.resolve("missing.txt").toString();
        assertThrows(FileNotFoundException.class, () -> construct(src, missing, missing, missing));
    }

    @Test
    void missingParamsFileFails() throws Exception {
        String src = write("vocab_src.txt", StubModels.SRC_VOCAB).toString();
        String tgt = write("vocab_tgt.txt", StubModels.TGT_VOCAB).toString();
        String missing = tempDir.resolve("missing.json").toString();
        Exception e = assertThrows(Exception.class, () -> construct(src, tgt, missing, missing));
        assertEquals(FileNotFoundException.class, e.getClass(), e::toString);
    }

    @Test
    void malformedParamsFileFails() throws Exception {
        String src = write("vocab_src.txt", StubModels.SRC_VOCAB).toString();
        String tgt = write("vocab_tgt.txt", StubModels.TGT_VOCAB).toString();
        String params = write("params.json", List.of("{not json")).toString();
        String missing = tempDir.resolve("missing.pt").toString();
        assertThrows(com.fasterxml.jackson.core.JsonProcessingException.class,
                () -> construct(src, tgt, params, missing));
    }

    @Test
    void missingModelFileFailsAfterVocabAndParamsAreLoaded() throws Exception {
        String src = write("vocab_src.txt", StubModels.SRC_VOCAB).toString();
        String tgt = write("vocab_tgt.txt", StubModels.TGT_VOCAB).toString();
        String params = write("params.json", List.of("{\"emb_size\": 8, \"nhead\": \"2\"}")).toString();
        String missing = tempDir.resolve("missing_model.pt").toString();
        Exception e = assertThrows(Exception.class, () -> construct(src, tgt, params, missing));
        assertNotNull(e);
        assertEquals(true, e instanceof ai.djl.ModelException || e instanceof java.io.IOException, e::toString);
    }

    @Test
    void gettersExposeComponentsAndCloseClosesAllSixModels() throws Exception {
        StubModels.Recorder rec = new StubModels.Recorder();
        AiModels models = StubModels.create(tempDir, StubModels.emptyTable(), rec);

        assertEquals(6, models.getVocab_tgt().getWord2Index().size());
        assertEquals(Long.valueOf(2), models.getVocab_src().getWord2Index().get(AiModels.BOS));
        assertNotNull(models.getParams());
        assertNotNull(models.getEncoder());
        assertNotNull(models.getDecoder());
        assertNotNull(models.getGenerator());
        assertNotNull(models.getPositional_encoding());
        assertNotNull(models.getSrc_tok_emb());
        assertNotNull(models.getTgt_tok_emb());

        models.close();
        assertEquals(6, rec.closed.get());
    }
}
