package local.yaf.studio;

import java.io.*;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import javax.imageio.*;
import javax.imageio.stream.*;
import org.json.*;

public final class YafApk {
    static final String HELP="YafApk 0.24.1 • Java 17+\n"+
        "java -jar YafApk.jar COMMAND ...\n"+
        "  tree APK [query] [offset]\n  list APK [query] [offset]\n"+
        "  extract APK entry output\n  customize APK entry replacement output.apk\n"+
        "  plan APK changes.json recipe.json\n  patch APK recipe.json output.apk\n"+
        "  diff APK other.apk [offset]\n"+
        "Пути относительно текущей папки. Используйте / внутри путей. Результат APK без подписи.";
    static void image(String type,byte[] data)throws IOException{
        try(ImageInputStream stream=new MemoryCacheImageInputStream(new ByteArrayInputStream(data))){
            Iterator<ImageReader> readers=ImageIO.getImageReaders(stream);
            if(!readers.hasNext())throw new IOException("Нет декодера изображения в этой Java. Для WebP используйте Android.");
            ImageReader reader=readers.next();
            try{
                reader.setInput(stream);
                String actual=reader.getFormatName();
                if(!actual.equalsIgnoreCase(type.equals("jpg")?"jpeg":type))throw new IOException("Неверный формат изображения");
                int width=reader.getWidth(0),height=reader.getHeight(0);
                if(width<=0||height<=0||(long)width*height>24000000)throw new IOException("Размер изображения");
                ImageReadParam params=reader.getDefaultReadParam();
                int step=Math.max(1,Math.max(width,height)/512);
                params.setSourceSubsampling(step,step,0,0);
                reader.read(0,params).flush();
            }finally{reader.dispose();}
        }
    }
    static String run(String[] a)throws Exception{
        if(a.length==0||a[0].equals("help")||a[0].equals("--help"))return HELP;
        if(a.length<2)throw new IOException(HELP);
        Workspace w=new Workspace(Paths.get("."));
        JSONObject args=new JSONObject();
        String op=a[0];
        switch(op){
            case "tree":case "list":
                if(a.length>4)throw new IOException(HELP);
                args.put("query",a.length>=3?a[2]:"").put("offset",a.length==4?a[3]:"0");break;
            case "diff":
                if(a.length<3||a.length>4)throw new IOException(HELP);
                args.put("other",a[2]).put("offset",a.length==4?a[3]:"0");break;
            case "extract":case "customize":
                if(a.length!=(op.equals("extract")?4:5))throw new IOException(HELP);
                args.put("entry",a[2]).put("destination",a[a.length-1]);
                if(a.length==5)args.put("source",a[3]);break;
            case "plan":case "patch":
                if(a.length!=4)throw new IOException(HELP);
                String input=Workspace.text(Workspace.safe(w.root,a[2]));
                if(input.startsWith("\ufeff"))input=input.substring(1);
                args.put(op.equals("plan")?"changes":"recipe",input).put("destination",a[3]);break;
            default:throw new IOException(HELP);
        }
        String report=ApkResources.run(w,"apk_"+op,a[1],args,YafApk::image);
        if(op.equals("plan")){
            if(!a[3].endsWith(".json"))throw new IOException("Для плана нужен новый файл .json");
            Path target=Workspace.safe(w.root,a[3]);
            java.nio.file.Files.writeString(target,report,StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);
        }
        return report;
    }
    public static void main(String[] args){
        try{System.out.println(run(args));}
        catch(Exception ex){System.err.println("YafApk • "+ex.getMessage());System.exit(1);}
    }
}
