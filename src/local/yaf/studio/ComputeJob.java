package local.yaf.studio;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Plain arrays only cross Binder. Paths, permissions and publication stay in the host. */
final class ComputeJob {
    static final int ROWS=1024, WASM=4, ELF=5;
    final byte[] program,stdin;
    final int kind,rows;
    final int[] args;
    ComputeJob(byte[] program,int kind,int[] args,int rows,byte[] stdin)throws IOException{
        this.program=program;this.kind=kind;this.args=args;this.rows=rows;this.stdin=stdin;
        check(kind,args,rows,stdin);
        if(program.length>WasmProgram.LIMIT)throw new IOException("Program > 128 KiB");
        if(kind==WASM)WasmProgram.check(program);
    }
    static void check(int kind,int[] args,int rows,byte[] stdin)throws IOException{
        if(rows<1||rows>ROWS||args==null||stdin==null||stdin.length>X64Guest.INPUT
            ||args.length%rows!=0||args.length/rows>WasmProgram.MAX_ARGS
            ||(kind!=ELF&&stdin.length!=0)||(rows>1&&args.length==0)
            ||(kind!=WASM&&(args.length!=0||rows!=1)))throw new IOException("Invalid job parameters");
    }
    static ComputeJob prepare(Workspace w,String program,String input)throws IOException{
        File file=Workspace.safe(w.root,program).toFile();
        String text=w.read(input);
        if(program.toLowerCase(java.util.Locale.ROOT).endsWith(".wasm"))
            return table(WasmProgram.read(file),text);
        return new ComputeJob(X64Guest.read(file),ELF,new int[0],1,text.getBytes(StandardCharsets.UTF_8));
    }
    static ComputeJob table(byte[] module,String text)throws IOException{
        String[] lines=text.split("\\r?\\n",ROWS+2);
        int rows=lines.length;
        if(lines[rows-1].isEmpty())rows--;
        if(rows<1||rows>ROWS)throw new IOException("WASM: 1–1024 rows");
        int[] values=null;
        int width=0;
        for(int i=0;i<rows;i++){
            Workspace.check();
            String line=lines[i].trim();
            if(line.isEmpty()||line.length()>512)throw new IOException("Invalid row "+(i+1));
            String[] cells=line.indexOf(',')>=0?line.split(",",-1):line.split("[ \\t]+");
            if(i==0){
                width=cells.length;
                if(width>WasmProgram.MAX_ARGS)throw new IOException("WASM: 1–16 columns");
                values=new int[width*rows];
            }
            if(cells.length!=width)throw new IOException("Column count at row "+(i+1));
            for(int j=0;j<width;j++){
                String value=cells[j].trim();
                try{
                    if(!value.matches("[+-]?[0-9]+"))throw new NumberFormatException();
                    values[i*width+j]=Integer.parseInt(value);
                }catch(NumberFormatException ex){throw new IOException("Expected i32 at row "+(i+1)+", column "+(j+1));}
            }
        }
        return new ComputeJob(module,WASM,values,rows,new byte[0]);
    }

    static String verified(ComputeJob job,LocalProgram.Result result)throws IOException{
        if(result.code!=0)throw new IOException("exit "+result.code+" "+result.text);
        if(job.kind==WASM){
            String[] lines=result.text.split("\\n",-1);
            if(lines.length!=job.rows)throw new IOException("Incomplete WASM output");
            for(String line:lines){
                try{Integer.parseInt(line);}catch(NumberFormatException ex){throw new IOException("Invalid WASM output");}
            }
        }
        return result.text;
    }

    static String publish(Workspace w,String path,String value)throws IOException{
        Workspace.check();
        byte[] bytes=value.getBytes(StandardCharsets.UTF_8);
        if(bytes.length>Workspace.TEXT||value.indexOf(0)>=0)throw new IOException("Invalid result");
        java.nio.file.Path target=Workspace.safe(w.root,path);
        if(target.toFile().exists())throw new IOException("Destination exists");
        java.nio.file.Files.createDirectories(target.getParent());
        java.nio.file.Path tmp=java.nio.file.Files.createTempFile(w.history,".result-",null);
        try{
            java.nio.file.Files.write(tmp,bytes);
            if(!Arrays.equals(bytes,java.nio.file.Files.readAllBytes(tmp)))throw new IOException("Verification failed");
            Workspace.check();
            // Atomic create-if-absent. Even a concurrent writer cannot be replaced.
            java.nio.file.Files.createLink(target,tmp);
        }finally{java.nio.file.Files.deleteIfExists(tmp);}
        if(!w.read(path).equals(value))throw new IOException("Readback mismatch");
        return "Проверено чтением • "+path+" • "+bytes.length+" байт";
    }
}
