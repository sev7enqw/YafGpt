package local.yaf.studio;

import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Arrays;
import javax.imageio.ImageIO;
import java.nio.file.*;

public class CurveChecks {
    static void check(boolean b){if(!b)throw new AssertionError();}
    static ColorCurve compute(int[] histogram,String script)throws Exception{
        LocalProgram.Result result=PythonChecks.run(ColorCurve.bind(64,32,histogram,script));
        check(result.code==0);
        return new ColorCurve(result.text);
    }
    public static void main(String[] args)throws Exception{
        Path root=Paths.get(args[0]);
        for(String ext:new String[]{"jpg","png"}){
            boolean png=ext.equals("png");
            BufferedImage image=new BufferedImage(64,32,png?BufferedImage.TYPE_INT_ARGB:BufferedImage.TYPE_INT_RGB);
            for(int y=0;y<32;y++)for(int x=0;x<64;x++)
                image.setRGB(x,y,((png&&x==0?0:255)<<24)|((x*3+12)<<16)|((y*7+20)<<8)|127);
            File file=root.resolve("input."+ext).toFile();
            check(ImageIO.write(image,ext,file));
            BufferedImage decoded=ImageIO.read(file);
            int[] data=decoded.getRGB(0,0,64,32,null,0,64);
            int[] histogram=new int[256];
            ColorCurve.count(data,histogram);
            check(Arrays.stream(histogram).sum()==(png?63:64)*32);
            int[] pixels=data.clone();
            compute(histogram,"assert width==64 and height==32 and len(hist)==256\nprint('rgb')\nfor i in range(256): print(255-i,i,42)").apply(pixels);
            BufferedImage result=new BufferedImage(64,32,BufferedImage.TYPE_INT_ARGB);
            result.setRGB(0,0,64,32,pixels,0,64);
            File out=root.resolve("output-"+ext+".png").toFile();
            check(ImageIO.write(result,"png",out));
            int[] read=ImageIO.read(out).getRGB(0,0,64,32,null,0,64);
            for(int i=0;i<read.length;i++)check(read[i]==((data[i]&0xff00ff00)|((~data[i])&0xff0000)|42));
            compute(histogram,Files.readString(Paths.get("examples/contrast.py"))).apply(pixels);
            compute(histogram,"print('mono')\nfor i in range(256): print(i,i,i)").apply(data);
            for(int pixel:data)check((pixel&0xffffff)==(pixel&255)*65793);
        }
        for(String bad:new String[]{"","mono 0 0 0","rgb "+"0 ".repeat(767)+"256","rgb "+"0 ".repeat(769),"rgb "+"0 ".repeat(767)+"-1"}){
            try{new ColorCurve(bad);throw new AssertionError();}catch(IllegalArgumentException expected){}
        }
        System.out.println("PASS JPEG/PNG -> histogram -> MicroPython JNI -> RGB/mono -> PNG, alpha, contrast, bad tables");
    }
}
