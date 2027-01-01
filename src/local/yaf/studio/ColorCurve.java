package local.yaf.studio;

import java.util.Arrays;

/** The VM sees only dimensions and a histogram. The host applies the validated LUT. */
final class ColorCurve {
    static int light(int p){
        return (77*((p>>>16)&255)+150*((p>>>8)&255)+29*(p&255)+128)>>>8;
    }
    static void count(int[] row,int[] histogram){
        for(int p:row)if((p>>>24)!=0)histogram[light(p)]++;
    }
    static String bind(int width,int height,int[] histogram,String script){
        if(histogram.length!=256||script.isEmpty()||script.length()>24000)
            throw new IllegalArgumentException("curve input");
        return "width="+width+"\nheight="+height+"\nhist="+Arrays.toString(histogram)+"\n"+script;
    }
    final int[] lut=new int[256];
    final boolean mono;
    ColorCurve(String value){
        String[] parts=value.trim().split("\\s+");
        if(parts.length!=769||(!parts[0].equals("rgb")&&!parts[0].equals("mono")))
            throw new IllegalArgumentException("curve length");
        mono=parts[0].equals("mono");
        for(int i=1;i<parts.length;i++){
            if(!parts[i].matches("[0-9]{1,3}"))throw new IllegalArgumentException("curve number");
            int n=Integer.parseInt(parts[i]);
            if(n>255)throw new IllegalArgumentException("curve range");
            int index=(i-1)/3;
            lut[index]=(lut[index]<<8)|n;
        }
    }
    void apply(int[] row){
        for(int i=0;i<row.length;i++){
            int p=row[i];
            row[i]=(p&0xff000000)|(mono?lut[light(p)]:
                (lut[(p>>>16)&255]&0xff0000)|(lut[(p>>>8)&255]&0xff00)|(lut[p&255]&255));
        }
    }
}
