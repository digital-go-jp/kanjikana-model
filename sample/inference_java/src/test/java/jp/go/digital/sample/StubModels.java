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

import ai.djl.Model;
import ai.djl.engine.Engine;
import ai.djl.ndarray.NDArray;
import ai.djl.ndarray.NDList;
import ai.djl.ndarray.types.DataType;
import ai.djl.nn.Block;
import ai.djl.nn.LambdaBlock;
import ai.djl.repository.zoo.ZooModel;
import sun.reflect.ReflectionFactory;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

/**
 * 学習済みモデルを使わずに探索アルゴリズムを検証するためのスタブ。
 *
 * <p>DJLのZooModelを差し替え，デコーダ出力の最後の要素を「直前のトークンID」とし，
 * ジェネレータが遷移確率表 {@code table[直前トークン][次トークン]} の対数をロジットとして返す。
 * softmax後の確率が表の値（正規化済み）と一致するため，探索結果を手計算で検証できる。</p>
 *
 * <p>AbstSearchのコンストラクタがPyTorchエンジン（ネイティブライブラリ）を要求するため，
 * エンジンを読み込めない環境では {@link #engineAvailable()} がfalseを返し，呼び出し側でスキップする。</p>
 */
final class StubModels {

    /** 合成語彙（ターゲット側）。インデックスはWordIndexの行番号と一致する。 */
    static final List<String> TGT_VOCAB = List.of(
            AiModels.UNK, AiModels.PAD, AiModels.BOS, AiModels.EOS, "the", "cat");
    /** 合成語彙（ソース側）。 */
    static final List<String> SRC_VOCAB = List.of(
            AiModels.UNK, AiModels.PAD, AiModels.BOS, AiModels.EOS, "le", "chat");

    static final int BOS = 2;
    static final int EOS = 3;
    static final int THE = 4;
    static final int CAT = 5;

    private static final double EPS = 1e-6;

    private StubModels() {
    }

    private static volatile String engineUnavailableReason;
    private static volatile Boolean engineAvailable;

    /** PyTorchエンジンが利用可能か（ネイティブライブラリが読み込めるか）。結果はキャッシュする。 */
    static synchronized boolean engineAvailable() {
        if (engineAvailable == null) {
            try {
                Engine engine = Engine.getEngine(Engine.getDefaultEngineName());
                engineAvailable = engine != null && "PyTorch".equals(engine.getEngineName());
                if (!engineAvailable) {
                    engineUnavailableReason = "default engine is not PyTorch";
                }
            } catch (Throwable t) {
                engineAvailable = false;
                Throwable root = t;
                while (root.getCause() != null) {
                    root = root.getCause();
                }
                engineUnavailableReason = t + " / root: " + root;
            }
        }
        return engineAvailable;
    }

    /** エンジンが使えない場合のスキップ理由。 */
    static String skipReason() {
        return "PyTorchエンジンが利用できないためスキップ: " + engineUnavailableReason;
    }

    /** デコーダ呼び出しの観測記録。 */
    static final class Recorder {
        final AtomicInteger decoderCalls = new AtomicInteger();
        final List<boolean[][]> masks = new ArrayList<>();
        final AtomicInteger closed = new AtomicInteger();
    }

    /**
     * 遷移確率表から，モデルファイルを使わないAiModelsを作る。
     *
     * @param dir 語彙ファイルを書き出す一時ディレクトリ
     * @param table table[prev][next] = 確率（0は微小値に置換して正規化する）
     */
    static AiModels create(Path dir, double[][] table, Recorder rec) throws Exception {
        Path src = dir.resolve("vocab_src.txt");
        Path tgt = dir.resolve("vocab_tgt.txt");
        Files.write(src, SRC_VOCAB, StandardCharsets.UTF_8);
        Files.write(tgt, TGT_VOCAB, StandardCharsets.UTF_8);

        float[][] logits = toLogits(table);

        Function<NDList, NDList> embed = in -> new NDList(
                in.get(0).toType(DataType.FLOAT32, false).reshape(in.get(0).getShape().get(0), 1, 1));
        Function<NDList, NDList> identity = in -> new NDList(in.get(0));
        Function<NDList, NDList> decoder = in -> {
            rec.decoderCalls.incrementAndGet();
            // in = [tgt_pos(T,1,1), enc(S,1,1), tgt_mask(T,T)]
            NDArray mask = in.get(in.size() - 1);
            int t = (int) mask.getShape().get(0);
            boolean[] flat = mask.toBooleanArray();
            boolean[][] m = new boolean[t][t];
            for (int i = 0; i < t; i++) {
                System.arraycopy(flat, i * t, m[i], 0, t);
            }
            synchronized (rec.masks) {
                rec.masks.add(m);
            }
            return new NDList(in.get(0));
        };
        Function<NDList, NDList> generator = in -> {
            int prev = Math.round(in.get(0).getFloat(0, 0));
            return new NDList(in.get(0).getManager().create(logits[prev]).reshape(1, logits[prev].length));
        };

        AiModels models = allocate(AiModels.class);
        set(models, "vocab_src", new WordIndex(src.toString()));
        set(models, "vocab_tgt", new WordIndex(tgt.toString()));
        set(models, "params", java.util.Map.of());
        set(models, "src_tok_emb", zoo("src_tok_emb", new LambdaBlock(embed), rec));
        set(models, "tgt_tok_emb", zoo("tgt_tok_emb", new LambdaBlock(embed), rec));
        set(models, "positional_encoding", zoo("positional_encoding", new LambdaBlock(identity), rec));
        set(models, "encoder", zoo("encoder", new LambdaBlock(identity), rec));
        set(models, "decoder", zoo("decoder", new LambdaBlock(decoder), rec));
        set(models, "generator", zoo("generator", new LambdaBlock(generator), rec));
        return models;
    }

    private static float[][] toLogits(double[][] table) {
        float[][] out = new float[table.length][];
        for (int i = 0; i < table.length; i++) {
            double sum = 0;
            double[] row = new double[table[i].length];
            for (int j = 0; j < row.length; j++) {
                row[j] = Math.max(table[i][j], EPS);
                sum += row[j];
            }
            out[i] = new float[row.length];
            for (int j = 0; j < row.length; j++) {
                out[i][j] = (float) Math.log(row[j] / sum);
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static ZooModel<NDList, NDList> zoo(String name, Block block, Recorder rec) {
        Model model = (Model) Proxy.newProxyInstance(StubModels.class.getClassLoader(),
                new Class<?>[]{Model.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getBlock":
                            return block;
                        case "getName":
                        case "toString":
                            return "stub-" + name;
                        case "close":
                            rec.closed.incrementAndGet();
                            return null;
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        default:
                            throw new UnsupportedOperationException(method.getName());
                    }
                });
        return new ZooModel<>(model, null);
    }

    /** コンストラクタを呼ばずにインスタンスを生成する（モデル読込を回避するため）。 */
    @SuppressWarnings("unchecked")
    static <T> T allocate(Class<T> cls) throws Exception {
        Constructor<?> c = ReflectionFactory.getReflectionFactory()
                .newConstructorForSerialization(cls, Object.class.getDeclaredConstructor());
        return (T) c.newInstance();
    }

    /** finalフィールドへ値を設定する。 */
    static void set(Object target, String field, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(field);
        f.setAccessible(true);
        f.set(target, value);
    }

    /** 確率表（6x6）を作る。 */
    static double[][] emptyTable() {
        return new double[TGT_VOCAB.size()][TGT_VOCAB.size()];
    }
}
