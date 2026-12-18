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

import com.fasterxml.jackson.databind.ObjectMapper;
import net.sourceforge.argparse4j.ArgumentParsers;
import net.sourceforge.argparse4j.inf.ArgumentParser;
import net.sourceforge.argparse4j.inf.Namespace;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * AIを用いて漢字からカナの候補を作成するクラス
 */
public class Main {
    private static final Logger logger = LogManager.getLogger(Main.class);
    private final SearchParam search_param;
    private final AiModels models;
    private final String source_lang;
    private final String target_lang;

    enum SearchType {
        greedy("greedy"),
        beam("beam");
        private final String val;

        SearchType(String val){
            this.val =val;
        }
        public String getVal(){
            return this.val;
        }
        public static SearchType getType(String s){
            for(SearchType value : SearchType.values()){
                if(value.getVal().equals(s)){
                    return value;
                }
            }
            return null;
        }
    }
    enum Lang{
        eng("eng"),
        fra("fra");

        private final String val;

        Lang(String val){
            this.val =val;
        }
        public String getVal(){
            return this.val;
        }
        public static Lang getType(String s){
            for(Lang value : Lang.values()){
                if(value.getVal().equals(s)){
                    return value;
                }
            }
            return null;
        }
    }

    public Main(String source_lang, String target_lang, String vocab_src, String vocab_tgt, String positional_encoding, String params, String encoder, String decoder, String generator, String src_tok_emb, String tgt_tok_emb, int n_best,int beam_width,int max_len) throws Exception{
        this.source_lang = source_lang;
        this.target_lang = target_lang;
        search_param = new SearchParam(max_len,beam_width,n_best);
        models = new AiModels(vocab_src, vocab_tgt, positional_encoding, params, encoder, decoder, generator, src_tok_emb, tgt_tok_emb);
    }
    /**
     *
     * @throws Exception 一般的なエラー
     */
    public void run(String test_file, String out_file,String search_type) throws Exception {
        List<EngFra> lines = fileReader(new File(test_file));

        BufferedWriter bw = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(out_file, false), StandardCharsets.UTF_8));
        bw.write("no\tsearch\tsrc\ttgt\tpred\tprob\n");
        bw.close();

        int no=0;
        for(EngFra ef : lines){
            String source = ef.eng;
            if(Lang.getType(this.source_lang)==Lang.fra){
                source = ef.fra;
            }
            List<SearchResult> lst = run_line(source,search_type);
            int i=0;
            for(SearchResult r : lst ){
                String pred = r.getPredict();
                String prob = String.valueOf(r.getProbability());
                String src = ef.eng;
                if(Lang.getType(source_lang)==Lang.fra){
                    src = ef.fra;
                }

                String tgt = ef.fra;
                if(Lang.getType(target_lang)==Lang.eng){
                    tgt = ef.eng;
                }

                String search = SearchType.beam.getVal()+String.valueOf(i);
                if(SearchType.getType(search_type) == SearchType.greedy){
                    search = SearchType.greedy.getVal();
                }
                String l = no+"\t"+search+"\t"+src+"\t"+tgt+"\t"+pred+"\t"+prob;

                bw = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(out_file, true), StandardCharsets.UTF_8));
                bw.write(l+"\n");
                bw.close();

                i+=1;
            }
            no++;
        }

    }
    public List<SearchResult> run_line(String eng,String search_type) throws Exception{
        Search search;
        if (search_type.equals("beam")){
            search=new BeamSearch(models,search_param);
        }else{
            search = new GreedySearch(models,search_param);
        }
        List<SearchResult> res = search.run(eng);
        search.close();
        return res;
    }


    private static class EngFra{
        public String eng;
        public String fra;
    }
    private static class Jsonl{
        public EngFra translation;
    }


    private EngFra jsonParser(String line) throws Exception{
        List<String> res = new ArrayList<>();
        ObjectMapper mapper = new ObjectMapper();
        Jsonl node = mapper.readValue(line, Jsonl.class);
        return node.translation;
    }
    private List<EngFra> fileReader(File file) throws Exception{
        List<EngFra> lines = new ArrayList<>();
        BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)
        );
        String text;
        while ((text = br.readLine()) != null) {
            if (!text.isBlank()) {
                lines.add(jsonParser(text.trim()));
            }
        }
        br.close();
        return lines;
    }


    public static void main(String[] args) throws Exception{
        ArgumentParser parser = ArgumentParsers.newFor("sample").build().defaultHelp(true).description("sample");

        parser.addArgument("--test_file").setDefault("../dataset/test.jsonl");


        parser.addArgument("--model_script").setDefault("../training/model/script.pt").type(String.class);
        parser.addArgument("--model_encoder").setDefault("../training/model/encoder.pt").type(String.class);
        parser.addArgument("--model_decoder").setDefault("../training/model/decoder.pt").type(String.class);
        parser.addArgument("--model_positional_encoding").setDefault("../training/model/positional_encoding.pt").type(String.class);
        parser.addArgument("--model_generator").setDefault("../training/model/generator.pt").type(String.class);
        parser.addArgument("--model_src_tok_emb").setDefault("../training/model/src_tok_emb.pt").type(String.class);
        parser.addArgument("--model_tgt_tok_emb").setDefault("../training/model/tgt_tok_emb.pt").type(String.class);
        parser.addArgument("--model_vocab_src").setDefault("../training/model/vocab_src.txt").type(String.class);
        parser.addArgument("--model_vocab_tgt").setDefault("../training/model/vocab_tgt.txt").type(String.class);
        parser.addArgument("--model_params").setDefault("../training/model/params.json").type(String.class);

        parser.addArgument("--out_file").setDefault("output.txt");
        parser.addArgument("--n_best").setDefault(5).type(Integer.class);
        parser.addArgument("--beam_width").setDefault(5).type(Integer.class);
        parser.addArgument("--max_len").setDefault(100).type(Integer.class);
        parser.addArgument("--search_type").choices(SearchType.beam.getVal(), SearchType.greedy.getVal()).setDefault(SearchType.greedy.getVal());
        parser.addArgument("--source_lang").choices(Lang.eng.getVal(), Lang.fra.getVal()).setDefault(Lang.fra.getVal());
        parser.addArgument("--target_lang").choices(Lang.eng.getVal(),Lang.fra.getVal()).setDefault(Lang.eng.getVal());


        Namespace ns = parser.parseArgs(args);

        String test_file = ns.getString("test_file");
        String out_file = ns.getString("out_file");
        String search_type = ns.getString("search_type");
        int n_best = ns.getInt("n_best");
        int beam_width = ns.getInt("beam_width");
        int max_len = ns.getInt("max_len");
        String source_lang = ns.getString("source_lang");
        String target_lang =ns.getString("target_lang");

        String vocab_src = ns.getString("model_vocab_src");
        String vocab_tgt= ns.getString("model_vocab_tgt");
        String positional_encoding= ns.getString("model_positional_encoding");
        String params= ns.getString("model_params");
        String encoder= ns.getString("model_encoder");
        String decoder= ns.getString("model_decoder");
        String generator= ns.getString("model_generator");
        String src_tok_emb= ns.getString("model_src_tok_emb");
        String tgt_tok_emb= ns.getString("model_tgt_tok_emb");

        Main obj = new Main(source_lang, target_lang, vocab_src, vocab_tgt, positional_encoding, params, encoder, decoder, generator, src_tok_emb, tgt_tok_emb,n_best,beam_width,max_len);
        obj.run(test_file,out_file,search_type);

    }
}
