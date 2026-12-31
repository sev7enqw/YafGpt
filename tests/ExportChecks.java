package local.yaf.studio;

import java.io.*;
import java.util.Arrays;
import java.nio.file.Files;

public class ExportChecks {
    static final String name="Yaf-abcdef12.zip";
    static final byte[] data={0,42,1,2};
    static final ExportStore.Writer write=out->out.write(data);
    static final ExportStore.Guard guard=()->{};
    static void check(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        File dir=new File(args[0],"exports");
        ExportStore.Result<String> published=ExportStore.save(dir,name,write,guard,(file,hash)->{
            ExportStore.verify(guard,new FileInputStream(file),hash);
            return "external";
        });
        check("external".equals(published.published)&&published.local==null&&dir.list().length==0);
        for(int mode=0;mode<4;mode++){
            int scenario=mode;
            ExportStore.Result<String> local=ExportStore.save(dir,name,write,guard,(file,hash)->{
                if(scenario==0)return null;
                if(scenario==1)throw new IllegalArgumentException("Volume external_primary not found");
                if(scenario==2)throw new SecurityException();
                ExportStore.verify(guard,new ByteArrayInputStream(new byte[]{1,2}),hash);
                throw new AssertionError();
            });
            check(local.published==null&&Arrays.equals(data,Files.readAllBytes(local.local.toPath())));
            check(dir.list().length==1&&local.local.delete());
        }
        try{
            ExportStore.save(dir,name,out->{out.write(1);throw new IOException();},guard,(f,h)->null);
            throw new AssertionError();
        }catch(IOException expected){check(dir.list().length==0);}
        try{
            ExportStore.save(dir,name,write,guard,(f,h)->{throw new InterruptedException();});
            throw new AssertionError();
        }catch(InterruptedException expected){check(dir.list().length==0);}
        try{
            ExportStore.save(dir,name,write,guard,(f,h)->{Files.write(f.toPath(),new byte[]{9});return null;});
            throw new AssertionError();
        }catch(IOException expected){check(dir.list().length==0);}
        Files.write(new File(dir,name).toPath(),new byte[]{7});
        try{
            ExportStore.save(dir,name,write,guard,(f,h)->null);
            throw new AssertionError();
        }catch(IOException expected){check(Files.readAllBytes(new File(dir,name).toPath())[0]==7);}
        System.out.println("PASS exports: publish, missing volume, provider error, denial, bad copy, writer failure, cancellation, corruption, collision");
    }
}
