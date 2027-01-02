package local.yaf.studio;

import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.security.*;
import java.security.cert.X509Certificate;
import static local.yaf.studio.ApkTheme.*;

/** Repack from a private snapshot. Only the two resource categories selected in ApkTheme can change. */
final class ApkBuilder {
    static boolean signature(String name){
        return name.toUpperCase(Locale.ROOT).matches("META-INF/(MANIFEST[.]MF|[^/]+[.](RSA|DSA|EC|SF)|SIG-[^/]+)");
    }
    static String copy(InputStream src,OutputStream out,long length,long limit)throws Exception{
        try(InputStream in=src){
            MessageDigest hash=MessageDigest.getInstance("SHA-256");
            byte[] buf=new byte[65536];long size=0;int n;
            while((n=in.read(buf))!=-1){
                check();require(n>0&&(size+=n)<=limit,"Превышен лимит копирования APK.");
                hash.update(buf,0,n);
                if(out!=null)out.write(buf,0,n);
            }
            require(size==length,"Размер файла изменился.");
            return String.format(Locale.ROOT,"%064x",new java.math.BigInteger(1,hash.digest()));
        }
    }
    static final class Counter extends FilterOutputStream {
        long offset;
        Counter(OutputStream stream){super(stream);}
        public void write(int b)throws IOException{out.write(b);offset++;}
        public void write(byte[] b,int off,int n)throws IOException{out.write(b,off,n);offset+=n;}
    }
    static void align(ZipEntry item,long start,int alignment)throws Exception{
        long offset=start+30+item.getName().getBytes("UTF-8").length;
        int pad=(int)((alignment-offset%alignment)%alignment);
        if(pad==0)return;
        if(pad<4)pad+=alignment;
        byte[] extra=new byte[pad];
        extra[0]=(byte)0xfe;extra[1]=(byte)0xca;
        extra[2]=(byte)(pad-4);extra[3]=(byte)((pad-4)>>8);
        item.setExtra(extra);
    }
    static Map<String,String> repack(ZipFile zip,ApkTheme theme,File unsigned)throws Exception{
        Map<String,String> expected=new HashMap<>();
        try(Counter count=new Counter(new BufferedOutputStream(new FileOutputStream(unsigned)));
            ZipOutputStream dest=new ZipOutputStream(count)){
            Enumeration<? extends ZipEntry> list=zip.entries();
            while(list.hasMoreElements()){
                check();
                ZipEntry old=list.nextElement();String name=old.getName();
                if(old.isDirectory()||signature(name))continue;
                ZipEntry item=new ZipEntry(name);
                item.setTime(978307200000L);
                byte[] replacement=theme.replacements.get(name);
                long size=replacement==null?old.getSize():replacement.length;
                boolean nativeLib=name.startsWith("lib/")&&name.endsWith(".so");
                if(old.getMethod()==ZipEntry.STORED||name.equals(TABLE)||nativeLib){
                    long checksum=old.getCrc();
                    if(replacement!=null){CRC32 c=new CRC32();c.update(replacement);checksum=c.getValue();}
                    item.setMethod(ZipEntry.STORED);item.setSize(size);item.setCompressedSize(size);item.setCrc(checksum);
                    align(item,count.offset,nativeLib?16384:4);
                }
                dest.putNextEntry(item);
                InputStream in=replacement==null?zip.getInputStream(old):new ByteArrayInputStream(replacement);
                expected.put(name,copy(in,dest,size,128L*MIB));
                dest.closeEntry();
                require(count.offset<=MAX,"Итоговый APK превышает 64 МиБ.");
            }
        }
        return expected;
    }
    static void sign(File before,File after,PrivateKey key,X509Certificate cert)throws Exception{
        check();
        ApkSigner.SignerConfig signer=new ApkSigner.SignerConfig.Builder("YafStudio",key,Collections.singletonList(cert)).build();
        new ApkSigner.Builder(Collections.singletonList(signer)).setInputApk(before).setOutputApk(after)
            .setMinSdkVersion(29).setV1SigningEnabled(false).setV2SigningEnabled(true)
            .setV3SigningEnabled(false).setV4SigningEnabled(false).build().sign();
        check();
        ApkVerifier.Result verified=new ApkVerifier.Builder(after).setMinCheckedPlatformVersion(29).build().verify();
        require(verified.isVerified()&&verified.isVerifiedUsingV2Scheme()&&verified.getSignerCertificates().size()==1&&
            MessageDigest.isEqual(cert.getEncoded(),verified.getSignerCertificates().get(0).getEncoded()),"Не подтверждена подпись APK.");
    }
    static void verify(File file,ApkTheme theme,Map<String,String> expected)throws Exception{
        require(file.length()<=MAX,"Результат больше 64 МиБ.");
        try(ZipFile zip=new ZipFile(file)){
            ApkTheme after=new ApkTheme(zip);
            require(after.pkg.equals(theme.resultPackage)&&after.table.pickOne().getName().equals(theme.table.pickOne().getName())&&after.expectedColors.equals(theme.expectedColors)&&after.fonts.equals(theme.fonts),
                "Повторное чтение ресурсов не совпало с заданием.");
            Set<String> seen=new HashSet<>();
            Enumeration<? extends ZipEntry> files=zip.entries();
            while(files.hasMoreElements()){
                ZipEntry z=files.nextElement();
                if(z.isDirectory())continue;
                String name=z.getName();
                require(seen.add(name)&&copy(zip.getInputStream(z),null,z.getSize(),128L*MIB).equals(expected.get(name)),
                    "Проверка содержимого APK не пройдена.");
            }
            require(seen.equals(expected.keySet()),"Изменён состав APK.");
        }
    }
    static void build(ZipFile source,ApkTheme theme,File unsigned,File signed,PrivateKey key,X509Certificate cert)throws Exception{
        boolean ok=false;
        try{
            Map<String,String> expected=repack(source,theme,unsigned);
            sign(unsigned,signed,key,cert);
            verify(signed,theme,expected);
            ok=true;
        }finally{unsigned.delete();if(!ok)signed.delete();}
    }
}
