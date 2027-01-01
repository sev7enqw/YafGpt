package local.yaf.studio;
public class PipelineChecks {
    static void run(String command,String in,String want){
        if(!new TextPipeline(command).apply(in).equals(want))throw new AssertionError(command);
    }
    public static void main(String[] args){
        run("cat my file.txt | grep . | sort | uniq | head 2","c.\na.\r\nb.\nb.\nxyz","a.\nb.");
        run("python a.py | tail 2 | wc -l","1\n2\n3\n","2");
        run("wasm -6 7 -- my file.wasm | grep -42","-42","-42");
        run("ls | grep none | wc -l","file","0");
        run("cat a | wc -l","","0");
        run("run a.js","x\n","x\n");
        run("cat a | uniq","a\na\nb\na","a\nb\na");
        for(String bad:new String[]{"cd path | sort","cat a | run x","cat a | wasm 1 -- a","ls | head 0","ls | tail 1001","ls |","ls | sort | sort | sort | sort | sort | sort | sort | sort | sort"}){
            try{new TextPipeline(bad);throw new AssertionError(bad);}catch(IllegalArgumentException expected){}
        }
        System.out.println("PASS pipeline: literal search, lines, limits, empty streams, invalid stages");
    }
}
